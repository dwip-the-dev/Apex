package com.apex.browser.engine

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.webkit.ValueCallback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.OnLifecycleEvent
import com.apex.browser.shields.ShieldsManager
import com.apex.browser.util.AppExecutors
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import timber.log.Timber

class GeckoViewManager(
    private val runtime: GeckoRuntime,
    private val context: Context,
    private val shieldsManager: ShieldsManager,
    private val appExecutors: AppExecutors
) : LifecycleObserver {

    private val sessions = mutableMapOf<Long, GeckoSessionWrapper>()

    // Create a new session for a tab
    fun createSession(isPrivate: Boolean = false): GeckoSessionWrapper {
        val settings = GeckoSession.Settings()
            .setAllowJavascript(true)
            .setAllowFileAccessFromFileUrls(false)
            .setAllowUniversalAccessFromFileUrls(false)
            .setDesktopModeEnabled(false)
            .setPictureInPictureEnabled(true)

        // Private browsing settings
        if (isPrivate) {
            settings.setPrivateModeEnabled(true)
        }

        val session = GeckoSession().apply {
            open(runtime)
            settings.apply { this@apply }
        }

        val wrapper = GeckoSessionWrapper(session, isPrivate, shieldsManager, appExecutors)
        sessions[session.hashCode().toLong()] = wrapper
        return wrapper
    }

    // Create a session attached to a GeckoView
    fun createSessionForView(geckoView: GeckoView, isPrivate: Boolean = false): GeckoSessionWrapper {
        val wrapper = createSession(isPrivate)
        geckoView.setSession(wrapper.session)
        return wrapper
    }

    fun getSession(hash: Long): GeckoSessionWrapper? = sessions[hash]

    fun removeSession(hash: Long) {
        sessions.remove(hash)?.session?.close()
    }

    fun closeAllSessions() {
        sessions.values.forEach { it.session.close() }
        sessions.clear()
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    fun onDestroy() {
        closeAllSessions()
        runtime.close()
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_TRIM_MEMORY)
    fun onTrimMemory(level: Int) {
        when (level) {
            android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                // UI hidden, can release some resources
            }
            android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
            android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE -> {
                runtime.purgeMemory()
            }
            else -> {}
        }
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_LOW_MEMORY)
    fun onLowMemory() {
        runtime.purgeMemory()
    }
}

class GeckoSessionWrapper(
    val session: GeckoSession,
    val isPrivate: Boolean,
    private val shieldsManager: ShieldsManager,
    private val appExecutors: AppExecutors
) {

    private var navigationDelegate: NavigationDelegate? = null
    private var contentDelegate: ContentDelegate? = null
    private var promptDelegate: PromptDelegate? = null
    private var permissionDelegate: PermissionDelegate? = null
    private var downloadDelegate: DownloadDelegate? = null
    private var contextMenuDelegate: ContextMenuDelegate? = null
    private var webExtensionController: WebExtensionController? = null

    init {
        setupDelegates()
        shieldsManager.attachToSession(session, isPrivate)
    }

    private fun setupDelegates() {
        navigationDelegate = NavigationDelegate(this)
        contentDelegate = ContentDelegate(this)
        promptDelegate = PromptDelegate(this)
        permissionDelegate = PermissionDelegate(this)
        downloadDelegate = DownloadDelegate(this)
        contextMenuDelegate = ContextMenuDelegate(this)

        session.navigationDelegate = navigationDelegate
        session.contentDelegate = contentDelegate
        session.promptDelegate = promptDelegate
        session.permissionDelegate = permissionDelegate
        session.downloadDelegate = downloadDelegate
        session.contextMenuDelegate = contextMenuDelegate
    }

    fun loadUrl(url: String) {
        session.loadUrl(url)
    }

    fun stop() {
        session.stop()
    }

    fun reload() {
        session.reload()
    }

    fun goBack(): Boolean {
        return session.goBack()
    }

    fun goForward(): Boolean {
        return session.goForward()
    }

    fun canGoBack(): Boolean = session.canGoBack
    fun canGoForward(): Boolean = session.canGoForward

    fun getTitle(): String? = session.title
    fun getUrl(): String? = session.uri?.toString()

    fun captureScreenshot(callback: ValueCallback<Bitmap>) {
        session.captureScreenshot(callback)
    }

    fun findText(text: String) {
        session.findText(text)
    }

    fun clearFindHighlight() {
        session.clearFindHighlight()
    }

    fun setDesktopMode(enabled: Boolean) {
        session.settings.desktopModeEnabled = enabled
    }

    fun isDesktopModeEnabled(): Boolean = session.settings.desktopModeEnabled

    fun requestDesktopSite() {
        val current = session.settings.desktopModeEnabled
        session.settings.desktopModeEnabled = !current
        if (session.uri != null) {
            session.reload()
        }
    }

    fun evaluateJavaScript(script: String, callback: ValueCallback<Any>?) {
        session.contentController?.evaluateJavaScript(script, callback)
    }

    fun addJavaScriptInterface(obj: Any, name: String) {
        session.contentController?.addJavaScriptInterface(obj, name)
    }

    fun removeJavaScriptInterface(name: String) {
        session.contentController?.removeJavaScriptInterface(name)
    }

    // WebExtension support for content blocking
    fun installWebExtension(extension: WebExtension): Boolean {
        webExtensionController = runtime.webExtensionController
        return webExtensionController?.install(extension) == true
    }

    fun uninstallWebExtension(id: String) {
        webExtensionController?.uninstall(id)
    }

    companion object {
        private val runtime: GeckoRuntime? = null
            @Suppress("UNUSED_PARAMETER")
            get() = throw IllegalStateException("Access runtime through GeckoViewManager")
    }
}

// Navigation Delegate
class NavigationDelegate(private val wrapper: GeckoSessionWrapper) : GeckoSession.NavigationDelegate() {
    override fun onLoadRequest(session: GeckoSession, request: GeckoSession.LoadRequest) {
        // Handle load request - can be used for URL rewriting, blocking, etc.
        val url = request.uri.toString()
        Timber.d("Load request: $url")

        // Shields integration for URL filtering
        wrapper.shieldsManager.filterNavigationRequest(request)
    }

    override fun onPageStart(session: GeckoSession, url: String) {
        Timber.d("Page start: $url")
    }

    override fun onPageStop(session: GeckoSession, url: String, success: Boolean) {
        Timber.d("Page stop: $url, success: $success")
    }

    override fun onTitleChange(session: GeckoSession, title: String?) {
        // Title changed
    }

    override fun onLocationChange(session: GeckoSession, uri: Uri) {
        // Location changed
    }

    override fun onHistoryChange(session: GeckoSession) {
        // History changed (canGoBack/canGoForward)
    }
}

// Content Delegate
class ContentDelegate(private val wrapper: GeckoSessionWrapper) : GeckoSession.ContentDelegate() {
    override fun onFullscreen(session: GeckoSession, enterFullscreen: Boolean) {
        // Handle fullscreen
    }

    override fun onMediaPlaybackStateChange(session: GeckoSession, state: GeckoSession.MediaPlaybackState) {
        // Media playback state changed
    }

    override fun onLoadError(session: GeckoSession, error: GeckoSession.LoadError) {
        Timber.w("Load error: ${error.name} - ${error.message}")
    }
}

// Prompt Delegate
class PromptDelegate(private val wrapper: GeckoSessionWrapper) : GeckoSession.PromptDelegate() {
    override fun onPrompt(
        session: GeckoSession,
        prompt: GeckoSession.Prompt,
        callback: GeckoSession.PromptDelegate.Callback
    ) {
        // Handle JavaScript alerts, confirms, prompts
        when (prompt) {
            is GeckoSession.Prompt.Alert -> {
                // Show alert dialog
                callback.confirm()
            }
            is GeckoSession.Prompt.Confirm -> {
                // Show confirm dialog
                callback.confirm()
            }
            is GeckoSession.Prompt.Input -> {
                // Show input dialog
                callback.confirm()
            }
        }
    }

    override fun onAuthPrompt(
        session: GeckoSession,
        prompt: GeckoSession.AuthPrompt,
        callback: GeckoSession.PromptDelegate.Callback
    ) {
        // Handle HTTP auth
        callback.dismiss()
    }
}

// Permission Delegate
class PermissionDelegate(private val wrapper: GeckoSessionWrapper) : GeckoSession.PermissionDelegate() {
    override fun onPermissionRequest(
        session: GeckoSession,
        request: GeckoSession.PermissionRequest,
        callback: GeckoSession.PermissionDelegate.Callback
    ) {
        // Handle permission requests (camera, mic, location, etc.)
        wrapper.shieldsManager.handlePermissionRequest(request, callback)
    }
}

// Download Delegate
class DownloadDelegate(private val wrapper: GeckoSessionWrapper) : GeckoSession.DownloadDelegate() {
    override fun onDownloadRequest(
        session: GeckoSession,
        request: GeckoSession.DownloadRequest,
        callback: GeckoSession.DownloadDelegate.Callback
    ) {
        // Handle download requests
        wrapper.appExecutors.getIoExecutor().execute {
            // Delegate to DownloadManager
            // callback.allow() or callback.deny()
        }
    }
}

// Context Menu Delegate
class ContextMenuDelegate(private val wrapper: GeckoSessionWrapper) : GeckoSession.ContextMenuDelegate() {
    override fun onShowContextMenu(
        session: GeckoSession,
        menu: GeckoSession.ContextMenu,
        callback: GeckoSession.ContextMenuDelegate.Callback
    ) {
        // Handle context menu (long press on links, images, etc.)
        callback.dismiss()
    }
}