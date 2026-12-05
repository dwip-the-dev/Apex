package com.apex.browser.engine

import android.content.Context
import android.util.Log
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebResponse

interface SessionListener {
    fun onTitle(title: String)
    fun onLocation(url: String)
    fun onProgress(progress: Int)
    fun onPageStart(url: String)
    fun onPageStop(success: Boolean)
    fun onCanGoBack(value: Boolean)
    fun onCanGoForward(value: Boolean)
    fun onTrackerBlocked(url: String)
    fun onDownload(response: WebResponse)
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
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                listener.onTitle(title.orEmpty())
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                listener.onDownload(response)
            }
        }

        session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(session: GeckoSession, event: ContentBlocking.BlockEvent) {
                if (event.isBlocking()) {
                    listener.onTrackerBlocked(event.uri)
                }
            }
        }

        session.open(runtime)
        return session
    }

    fun shutdown() {
        runCatching { runtime.shutdown() }
    }

    companion object {
        private const val TAG = "BrowserEngine"
    }
}
