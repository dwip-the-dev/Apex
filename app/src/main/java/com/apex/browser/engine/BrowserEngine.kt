package com.apex.browser.engine

import android.content.Context
import android.util.Log
import com.apex.browser.core.BrowserFeatureFlags
import com.apex.browser.data.AppSettings
import com.apex.browser.tor.TorConfig
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.TranslationsController
import org.mozilla.geckoview.WebExtensionController
import org.mozilla.geckoview.WebResponse
import org.json.JSONObject
import java.io.File

/** Callbacks from a [GeckoSession]. All methods have safe defaults. */
interface SessionListener {
    fun onTitle(title: String) {}
    fun onLocation(url: String) {}
    fun onProgress(progress: Int) {}
    fun onPageStart(url: String) {}
    fun onPageStop(success: Boolean) {}
    fun onCanGoBack(value: Boolean) {}
    fun onCanGoForward(value: Boolean) {}
    fun onScrollChanged(scrollX: Int, scrollY: Int) {}
    fun onTranslationStateChanged(
        translated: Boolean,
        docLang: String?,
        userLang: String?
    ) {}
    fun onSessionState(state: String?) {}
    fun onTranslationOffer() {}
    fun onSelectionChanged(
        text: String,
        actions: Set<String>,
        perform: (String) -> Unit,
        hide: () -> Unit
    ) {}
    fun onSelectionHidden() {}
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

    fun onMediaPermissionRequest(
        uri: String,
        video: Array<GeckoSession.PermissionDelegate.MediaSource>?,
        audio: Array<GeckoSession.PermissionDelegate.MediaSource>?,
        callback: GeckoSession.PermissionDelegate.MediaCallback
    ) {
        callback.reject()
    }
}

class BrowserEngine(context: Context, initial: AppSettings) {

    val runtime: GeckoRuntime

    /** Tor routing captured at runtime creation (proxy prefs are startup-only). */
    val torApplied: Boolean = initial.torEnabled
    val torSocksHostApplied: String = initial.torSocksHost
    val torSocksPortApplied: Int = initial.torSocksPort

    private var shieldExtension: WebExtension? = null

    /** Native-messaging port to the Shield extension's torproxy.js. */
    @Volatile
    private var torPort: WebExtension.Port? = null

    @Volatile
    private var lastTorSettings: AppSettings? = null

    init {
        lastTorSettings = initial
        val appContext = context.applicationContext
        val configFile = File(appContext.filesDir, "geckoview-config.yaml")
        // M20: write atomically (temp + rename) and log failures instead of
        // swallowing them — a stale/missing config silently drops Tor prefs.
        try {
            val tempConfig = File(appContext.filesDir, "geckoview-config.yaml.tmp")
            tempConfig.writeText(buildConfigYaml(initial))
            if (!tempConfig.renameTo(configFile)) {
                tempConfig.copyTo(configFile, overwrite = true)
                tempConfig.delete()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to write GeckoView config", t)
        }

        val contentBlocking = ContentBlocking.Settings.Builder()
            .antiTracking(
                when {
                    !initial.shieldsEnabled || !initial.blockTrackers -> ContentBlocking.AntiTracking.NONE
                    initial.blockFingerprinting -> ContentBlocking.AntiTracking.DEFAULT or
                        ContentBlocking.AntiTracking.FINGERPRINTING
                    else -> ContentBlocking.AntiTracking.DEFAULT
                }
            )
            .cookieBehavior(
                if (initial.blockCookies) {
                    ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
                } else {
                    ContentBlocking.CookieBehavior.ACCEPT_ALL
                }
            )
            .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            .cookiePurging(initial.blockCookies)
            .strictSocialTrackingProtection(initial.shieldsEnabled && initial.blockTrackers)
            .emailTrackerBlockingPrivateMode(initial.shieldsEnabled && initial.blockTrackers)
            .queryParameterStrippingEnabled(true)
            .queryParameterStrippingPrivateBrowsingEnabled(true)
            .allowListBaselineTrackingProtection(true)
            .allowListConvenienceTrackingProtection(true)
            .contentBlockingDatabase(true)
            .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
            .build()

        val settings = GeckoRuntimeSettings.Builder()
            .javaScriptEnabled(true)
            .aboutConfigEnabled(false)
            .remoteDebuggingEnabled(false)
            .consoleOutput(false)
            .debugLogging(false)
            .webFontsEnabled(initial.webFontsEnabled)
            .automaticFontSizeAdjustment(true)
            .forceUserScalableEnabled(true)
            .inputAutoZoomEnabled(false)
            .webManifest(true)
            .crashPullNeverShowAgain(true)
            .setLnaEnabled(true)
            .setLnaBlocking(true)
            .setLnaBlockTrackers(true)
            .trustedRecursiveResolverMode(
                // DoH would leak DNS outside Tor, so Tor always wins.
                if (TorConfig.trrMode(initial.dohEnabled, initial.torEnabled) == 2) {
                    GeckoRuntimeSettings.TRR_MODE_ONLY
                } else {
                    GeckoRuntimeSettings.TRR_MODE_OFF
                }
            )
            .trustedRecursiveResolverUri("https://cloudflare-dns.com/dns-query")
            .also {
                if (!initial.httpsOnly) {
                    it.allowInsecureConnections(GeckoRuntimeSettings.ALLOW_ALL)
                }
            }
            .extensionsProcessEnabled(true)
            .globalPrivacyControlEnabled(true)
            .preferredColorScheme(
                if (initial.forceDarkSites) {
                    GeckoRuntimeSettings.COLOR_SCHEME_DARK
                } else {
                    GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
                }
            )
            .configFilePath(configFile.absolutePath)
            .contentBlocking(contentBlocking)
            .build()

        runtime = try {
            GeckoRuntime.create(appContext, settings)
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to create GeckoRuntime", t)
            throw t
        }

        installShield()
    }

    /**
     * Installs the bundled Apex Shield WebExtension (EasyList + EasyPrivacy +
     * custom hosts). It blocks ad/tracker requests at the network layer, which
     * GeckoView's Enhanced Tracking Protection alone does not do.
     */
    private fun installShield() {
        runCatching {
            runtime.webExtensionController.ensureBuiltIn(SHIELD_ASSET_URI, SHIELD_ID).accept(
                { ext ->
                    shieldExtension = ext
                    if (ext != null) {
                        runtime.webExtensionController.setAllowedInPrivateBrowsing(ext, true)
                        // Bridge to torproxy.js so Tor config (endpoint +
                        // per-site isolation) reaches the extension proxy.
                        runCatching {
                            ext.setMessageDelegate(
                                object : WebExtension.MessageDelegate {
                                    override fun onConnect(port: WebExtension.Port) {
                                        torPort = port
                                        port.setDelegate(
                                            object : WebExtension.PortDelegate {
                                                override fun onDisconnect(p: WebExtension.Port) {
                                                    if (torPort === p) torPort = null
                                                }
                                            }
                                        )
                                        lastTorSettings?.let { sendTorConfig(it) }
                                    }
                                },
                                TOR_PORT_NAME
                            )
                        }
                        runtime.webExtensionController.enable(
                            ext,
                            WebExtensionController.EnableSource.APP
                        )
                        Log.i(TAG, "Apex Shield installed")
                    }
                },
                { error -> Log.e(TAG, "Apex Shield installation failed", error) }
            )
        }.onFailure { Log.e(TAG, "Apex Shield installation error", it) }
    }

    /**
     * Sends the current Tor configuration to torproxy.js in the Shield
     * extension over the native-messaging port. Best-effort: when the
     * port is not connected yet, the config is replayed on connect.
     */
    fun sendTorConfig(settings: AppSettings) {
        lastTorSettings = settings
        val port = torPort ?: return
        runCatching {
            port.postMessage(
                JSONObject()
                    .put("enabled", settings.torEnabled)
                    .put("host", settings.torSocksHost)
                    .put("port", settings.torSocksPort)
                    .put("isolate", settings.torIsolatePerSite)
            )
        }.onFailure { Log.w(TAG, "Unable to send Tor config to extension", it) }
    }

    /** Asks the Shield extension to start the hide-element picker on the active tab. */
    fun sendHideElementRequest() {
        val port = torPort ?: return
        runCatching {
            port.postMessage(JSONObject().put("type", "apex-hide-element"))
        }.onFailure { Log.w(TAG, "Unable to send hide-element request", it) }
    }

    /** Asks the Shield extension to open the autofill panel on the active tab (3-dot menu). */
    fun sendAutofillRequest() {
        val port = torPort ?: return
        runCatching {
            port.postMessage(JSONObject().put("type", "apex-autofill"))
        }.onFailure { Log.w(TAG, "Unable to send autofill request", it) }
    }

    fun setShieldEnabled(enabled: Boolean) {
        val extension = shieldExtension ?: return
        runCatching {
            val operation = if (enabled) {
                runtime.webExtensionController.enable(extension, WebExtensionController.EnableSource.APP)
            } else {
                runtime.webExtensionController.disable(extension, WebExtensionController.EnableSource.APP)
            }
            operation.accept({ updated -> shieldExtension = updated }, { error ->
                Log.w(TAG, "Unable to toggle shield", error)
            })
        }.onFailure { Log.w(TAG, "Unable to toggle shield", it) }
    }

    /**
     * Fail-closed load guard for in-page navigation/redirects (C2/H4):
     * .onion targets are denied unless Tor routing was applied at runtime
     * creation, and local/unsafe top-level schemes (file/javascript/content/
     * intent/apex, which the VM renders natively) never load inside Gecko.
     * http/https/about and other Gecko-internal schemes are left alone here;
     * the VM's positive whitelist in loadUrl() is the entry-point check.
     */
    private fun isBlockedLoad(uri: String): Boolean {
        if (TorConfig.isOnionUrl(uri) && !torApplied) return true
        val scheme = uri.substringBefore(':').lowercase()
        return scheme == "file" || scheme == "javascript" || scheme == "content" ||
            scheme == "intent" || scheme == "apex" || scheme == "android-app"
    }

    fun createSession(
        isPrivate: Boolean,
        listener: SessionListener,
        openSession: Boolean = true
    ): GeckoSession {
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

            override fun onSessionStateChange(
                session: GeckoSession,
                state: GeckoSession.SessionState
            ) {
                // Serialized history/scroll/form state for full tab restore.
                runCatching { state.toString() }
                    .getOrNull()
                    ?.let { listener.onSessionState(it) }
            }
        }

        session.scrollDelegate = object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                listener.onScrollChanged(scrollX, scrollY)
            }
        }

        session.selectionActionDelegate =
            object : GeckoSession.SelectionActionDelegate {
                override fun onShowActionRequest(
                    session: GeckoSession,
                    selection: GeckoSession.SelectionActionDelegate.Selection
                ) {
                    val perform: (String) -> Unit = { action ->
                        runCatching { selection.execute(action) }
                    }
                    val hide: () -> Unit = { runCatching { selection.hide() } }
                    listener.onSelectionChanged(
                        text = selection.text,
                        actions = selection.availableActions.toSet(),
                        perform = perform,
                        hide = hide
                    )
                }

                override fun onHideAction(session: GeckoSession, reason: Int) {
                    listener.onSelectionHidden()
                }
            }

        session.setTranslationsSessionDelegate(
            object : TranslationsController.SessionTranslation.Delegate {
                override fun onOfferTranslate(session: GeckoSession) {
                    listener.onTranslationOffer()
                }
                override fun onTranslationStateChange(
                    session: GeckoSession,
                    translationState: TranslationsController.SessionTranslation.TranslationState?
                ) {
                    val detected = translationState?.detectedLanguages
                    listener.onTranslationStateChanged(
                        translated = translationState?.hasVisibleChange == true,
                        docLang = detected?.docLangTag,
                        userLang = detected?.userLangTag
                    )
                }
            }
        )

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

            // GeckoView 161 signature (verified against upstream GeckoSession.java):
            // onLoadRequest(GeckoSession, NavigationDelegate.LoadRequest):
            //   GeckoResult<AllowOrDeny>?  — LoadRequest.uri/.isRedirect/
            //   .hasUserGesture/.isDirectNavigation carry the details the old
            //   (uri,isRedirect,...) overload had. Null means ALLOW (unhandled);
            //   DENY abandons the load. The old GeckoResult<Boolean> form does
            //   not exist in this version, so do not resurrect it.
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny>? {
                return if (isBlockedLoad(request.uri)) {
                    GeckoResult.fromValue(AllowOrDeny.DENY)
                } else {
                    null
                }
            }

            override fun onSubframeLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny>? {
                return if (isBlockedLoad(request.uri)) {
                    GeckoResult.fromValue(AllowOrDeny.DENY)
                } else {
                    null
                }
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

        // Returning null tells GeckoView the prompt is handled asynchronously by
        // the Compose dialog layer.
        session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                listener.onPrompt(PromptRequest.Alert(prompt))
                return null
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                listener.onPrompt(PromptRequest.Confirm(prompt))
                return null
            }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                listener.onPrompt(PromptRequest.Text(prompt))
                return null
            }

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                listener.onPrompt(PromptRequest.Choice(prompt))
                return null
            }

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                listener.onPrompt(PromptRequest.Auth(prompt))
                return null
            }

            override fun onPopupPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.PopupPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                listener.onPrompt(PromptRequest.Popup(prompt))
                return null
            }

            override fun onBeforeUnloadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                listener.onPrompt(PromptRequest.BeforeUnload(prompt))
                return null
            }

            override fun onRepostConfirmPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                listener.onPrompt(PromptRequest.Repost(prompt))
                return null
            }

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                listener.onPrompt(PromptRequest.File(prompt))
                return null
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                listener.onAndroidPermissions(permissions ?: emptyArray(), callback)
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                listener.onMediaPermissionRequest(uri, video, audio, callback)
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

        // Gecko opens sessions returned from onNewSession itself. Opening one
        // here would fail with "Must use an unopened GeckoSession instance".
        if (openSession) session.open(runtime)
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
        private const val SHIELD_ASSET_URI = "resource://android/assets/extensions/apex_shield/"
        private const val SHIELD_ID = "shield@apex.browser"
        private const val TOR_PORT_NAME = "apex-tor"

        /**
         * Gecko preferences applied at runtime creation: rendering/performance
         * for benchmark and scroll smoothness, plus privacy hardening.
         */
        private fun buildConfigYaml(s: AppSettings): String = buildString {
            append("prefs:\n")
            // GPU / rendering pipeline
            append("  gfx.webrender.all: ${BrowserFeatureFlags.WEBRENDER}\n")
            append("  gfx.webrender.compositor: ${BrowserFeatureFlags.GPU_COMPOSITING}\n")
            append("  gfx.webrender.software: false\n")
            append("  gfx.canvas.accelerated: true\n")
            append("  layers.acceleration.force-enabled: ${BrowserFeatureFlags.GPU_COMPOSITING}\n")
            append("  webgl.disabled: false\n")
            if (BrowserFeatureFlags.FORCE_HIGH_REFRESH_RATE) {
                append("  layout.frame_rate: 0\n")
            }
            append("  fission.autostart: false\n")
            append("  dom.ipc.processCount: 4\n")
            append("  dom.ipc.processCount.webIsolated: 4\n")
            // Site storage: localStorage/sessionStorage, IndexedDB and caches
            // stay available to pages (partitioned per top-level site by the
            // network-state pref below, and never kept for private tabs).
            append("  dom.storage.enabled: true\n")
            append("  dom.indexedDB.enabled: true\n")
            append("  dom.cacheAPI.enabled: true\n")
            append("  dom.serviceWorkers.enabled: true\n")
            append("  javascript.enabled: true\n")
            append("  browser.cache.memory.capacity: 32768\n")
            append("  network.prefetch-next: ${BrowserFeatureFlags.SPECULATIVE_PRECONNECT}\n")
            append("  network.dns.disablePrefetch: false\n")
            append("  network.http.speculative-parallel-limit: 8\n")
            // Media: hardware decode for smooth video/audio playback
            append("  media.hardware-video-decoding.enabled: ${BrowserFeatureFlags.HARDWARE_VIDEO_DECODING}\n")
            append("  media.decoder.do-not-block-hardware-decoding: true\n")
            append("  media.eme.enabled: true\n")
            // Privacy
            append("  privacy.donottrackheader.enabled: ${BrowserFeatureFlags.DO_NOT_TRACK}\n")
            append("  privacy.globalprivacycontrol.enabled: ${BrowserFeatureFlags.GLOBAL_PRIVACY_CONTROL}\n")
            append("  privacy.partition.network_state: ${BrowserFeatureFlags.NETWORK_STATE_PARTITIONING}\n")
            append("  privacy.trackingprotection.enabled: ${s.shieldsEnabled && s.blockTrackers}\n")
            append("  privacy.fingerprintingProtection: ${s.shieldsEnabled && s.blockTrackers && s.blockFingerprinting}\n")
            append("  network.cookie.cookieBehavior: ${cookieBehavior(s)}\n")
            append("  dom.security.https_only_mode: ${s.httpsOnly}\n")
            append("  network.http.referer.defaultPolicy: 2\n")
            append("  network.http.referer.XOriginTrimmingPolicy: 2\n")
            append("  dom.security.https_first: ${BrowserFeatureFlags.HTTPS_FIRST}\n")
            append("  security.pki.crlite_mode: 2\n")
            // DNS over HTTPS (Cloudflare) when enabled; system DNS otherwise.
            // Tor disables DoH entirely: DNS must stay inside the proxy.
            append("  network.trr.mode: ${TorConfig.trrMode(s.dohEnabled, s.torEnabled)}\n")
            append("  network.trr.uri: https://cloudflare-dns.com/dns-query\n")
            append("  network.trr.bootstrapAddress: 1.1.1.1\n")
            // Network engine (see tor/TorConfig.kt): Tor routes every page
            // load through the SOCKS5 proxy with remote DNS, so .onion names
            // are resolved by Tor. If the proxy is down, loads fail closed
            // instead of falling back direct.
            append(TorConfig.geckoProxyPrefs(s.torEnabled, s.torSocksHost, s.torSocksPort))
            append("  ui.systemUsesDarkTheme: ${s.forceDarkSites}\n")
            // Bundled unsigned Apex Shield extension
            append("  xpinstall.signatures.required: false\n")
        }

        private fun cookieBehavior(settings: AppSettings): Int = when {
            !settings.blockCookies -> 0
            settings.blockCookies -> 5
            else -> 1
        }
    }
}
