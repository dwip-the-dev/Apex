package com.apex.browser.engine

import android.content.Context
import android.util.Log
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebResponse

/** Callbacks from a [GeckoSession]. All methods have safe defaults. */
interface SessionListener {
    fun onTitle(title: String) {}
    fun onLocation(url: String) {}
    fun onProgress(progress: Int) {}
    fun onPageStart(url: String) {}
    fun onPageStop(success: Boolean) {}
    fun onCanGoBack(value: Boolean) {}
    fun onCanGoForward(value: Boolean) {}
    fun onTrackerBlocked(url: String) {}
    fun onDownload(response: WebResponse) {}
    fun onFullscreen(fullscreen: Boolean) {}
    fun onPrompt(request: PromptRequest) {
        request.dismiss()
    }

    fun onContextMenu(element: GeckoSession.ContentDelegate.ContextElement) {}
    fun onCloseRequest() {}
    fun onCrash() {}

    /** Return a session to satisfy a window.open()/target=_blank request. */
    fun onNewSession(uri: String): GeckoSession? = null

    /** System (camera/mic/location) permission request from a page. */
    fun onAndroidPermissions(
        permissions: Array<String>,
        callback: GeckoSession.PermissionDelegate.Callback
    ) {
        callback.reject()
    }
}

class BrowserEngine(context: Context) {

    val runtime: GeckoRuntime = try {
        GeckoRuntime.create(context.applicationContext)
    } catch (t: Throwable) {
        Log.e(TAG, "Unable to create GeckoRuntime", t)
        throw t
    }

    fun createSession(isPrivate: Boolean, listener: SessionListener): GeckoSession {
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .useTrackingProtection(true)
            .allowJavascript(true)
            .build()

        val session = GeckoSession(settings)

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                listener.onPageStart(url)
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                listener.onPageStop(success)
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                listener.onProgress(progress)
            }
        }

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                if (!url.isNullOrBlank()) listener.onLocation(url)
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                listener.onCanGoBack(canGoBack)
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                listener.onCanGoForward(canGoForward)
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                return GeckoResult.fromValue<GeckoSession>(listener.onNewSession(uri))
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                listener.onTitle(title.orEmpty())
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                listener.onDownload(response)
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                listener.onFullscreen(fullScreen)
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement
            ) {
                listener.onContextMenu(element)
            }

            override fun onCloseRequest(session: GeckoSession) {
                listener.onCloseRequest()
            }

            override fun onCrash(session: GeckoSession) {
                listener.onCrash()
            }
        }

        session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(session: GeckoSession, event: ContentBlocking.BlockEvent) {
                if (event.isBlocking()) {
                    listener.onTrackerBlocked(event.uri)
                }
            }
        }

        session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt
            ) = listener.onPrompt(PromptRequest.Alert(prompt))

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt
            ) = listener.onPrompt(PromptRequest.Confirm(prompt))

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt
            ) = listener.onPrompt(PromptRequest.Text(prompt))

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt
            ) = listener.onPrompt(PromptRequest.Choice(prompt))

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt
            ) = listener.onPrompt(PromptRequest.Auth(prompt))

            override fun onPopupPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.PopupPrompt
            ) = listener.onPrompt(PromptRequest.Popup(prompt))

            override fun onBeforeUnloadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt
            ) = listener.onPrompt(PromptRequest.BeforeUnload(prompt))

            override fun onRepostConfirmPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt
            ) = listener.onPrompt(PromptRequest.Repost(prompt))

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt
            ) = listener.onPrompt(PromptRequest.File(prompt))
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                listener.onAndroidPermissions(permissions ?: emptyArray(), callback)
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                permission: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int>? {
                // Keep tracking protection enabled for every site.
                if (permission.permission == GeckoSession.PermissionDelegate.PERMISSION_TRACKING) {
                    return GeckoResult.fromValue(
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                    )
                }
                return null
            }
        }

        session.open(runtime)
        return session
    }

    fun clearSiteData() {
        runCatching {
            runtime.storageController.clearData(StorageController.ClearFlags.ALL)
        }.onFailure { Log.w(TAG, "Unable to clear site data", it) }
    }

    fun shutdown() {
        runCatching { runtime.shutdown() }
    }

    companion object {
        private const val TAG = "BrowserEngine"
    }
}
