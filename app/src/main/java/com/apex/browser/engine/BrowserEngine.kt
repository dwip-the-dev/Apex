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

    /**
     * Tor routing captured at runtime creation (proxy prefs are startup-only).
     * Assigned in init: [torApplied] is true only when Tor was enabled AND
     * the Gecko config carrying the proxy prefs was successfully written —
     * a failed/stale config must never be reported as "Tor applied", or
     * .onion loads would be waved through to direct DNS.
     */
    val torApplied: Boolean
    val torSocksHostApplied: String
    val torSocksPortApplied: Int

    private var shieldExtension: WebExtension? = null

    /**
     * Desired Shield state from settings, recorded even while the bundled
     * install is still in flight so the async install does not force-enable
     * the extension over a persisted "shields off" choice.
     */
    @Volatile
    private var shieldEnabledDesired: Boolean =
        initial.shieldsEnabled && initial.blockTrackers

    /** Native-messaging port to the Shield extension's torproxy.js. */
    @Volatile
    private var torPort: WebExtension.Port? = null

    /**
     * Latest hide-element/autofill action requested while the port was
     * not (yet) connected; flushed from onConnect. Without this the
     * menu actions silently vanished when tapped before the Shield
     * background script connected its native port.
     */
    @Volatile
    private var pendingShieldAction: String? = null

    @Volatile
    private var lastTorSettings: AppSettings? = null

    /**
     * Optional UI handler for extension install/update permission prompts.
     * When null (the default), every such prompt is denied. A UI layer may
     * set this to show a permission dialog and complete the returned
     * GeckoResult from the user's choice; it must never auto-approve.
     * Without any delegate registered, GeckoView never resolves the
     * install callback and the install hangs.
     */
    @Volatile
    var extensionInstallPromptHandler: ((
        extension: WebExtension,
        permissions: Array<String>,
        origins: Array<String>,
        dataCollectionPermissions: Array<String>
    ) -> GeckoResult<WebExtension.PermissionPromptResponse>?)? = null

    init {
        // Defense in depth at the engine boundary: re-validate the Tor
        // SOCKS endpoint before it reaches the YAML config (where a raw
        // newline/control character could break out of the quoted scalar
        // and inject or corrupt prefs) or the extension port. Values that
        // bypassed PreferencesRepository normalization fall back to the
        // loopback default — fail closed on SOCKS, never direct.
        val effective = initial.copy(
            torSocksHost = TorConfig.normalizeHost(initial.torSocksHost)
                ?: TorConfig.DEFAULT_HOST,
            torSocksPort = TorConfig.normalizePort(initial.torSocksPort)
                ?: TorConfig.DEFAULT_PORT
        )
        lastTorSettings = effective
        torSocksHostApplied = effective.torSocksHost
        torSocksPortApplied = effective.torSocksPort
        val appContext = context.applicationContext
        val configFile = File(appContext.filesDir, "geckoview-config.yaml")
        // M20: write atomically (temp + rename) and log failures instead of
        // swallowing them — a stale/missing config silently drops Tor prefs.
        var configWritten = false
        try {
            val tempConfig = File(appContext.filesDir, "geckoview-config.yaml.tmp")
            tempConfig.writeText(buildConfigYaml(effective))
            if (!tempConfig.renameTo(configFile)) {
                tempConfig.copyTo(configFile, overwrite = true)
                tempConfig.delete()
            }
            configWritten = true
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to write GeckoView config", t)
            // Remove any stale config from a previous run: its proxy prefs
            // no longer match these settings, and Gecko would happily
            // apply them while torApplied says otherwise.
            runCatching { configFile.delete() }
        }
        torApplied = effective.torEnabled && configWritten
        if (effective.torEnabled && !configWritten) {
            Log.e(
                TAG,
                "Tor enabled but Gecko config was not written; " +
                    "reporting Tor as not applied so .onion loads fail closed"
            )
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
                // Explicit in both directions: the builder default is
                // ALLOW_ALL, so HTTPS-only must not depend on the YAML
                // pref alone if the config write above failed.
                it.allowInsecureConnections(
                    if (initial.httpsOnly) {
                        GeckoRuntimeSettings.HTTPS_ONLY
                    } else {
                        GeckoRuntimeSettings.ALLOW_ALL
                    }
                )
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

        // Fail closed on extension permission prompts. With no delegate
        // registered GeckoView never resolves the install callback (the
        // install hangs forever); with a delegate that auto-approved, any
        // XPI the UI was talked into installing would run unchecked. Deny
        // unless the UI layer installed a prompt handler that obtained an
        // explicit user choice (see extensionInstallPromptHandler).
        runtime.webExtensionController.setPromptDelegate(
            object : WebExtensionController.PromptDelegate {
                override fun onInstallPromptRequest(
                    extension: WebExtension,
                    permissions: Array<String>,
                    origins: Array<String>,
                    dataCollectionPermissions: Array<String>
                ): GeckoResult<WebExtension.PermissionPromptResponse>? {
                    extensionInstallPromptHandler?.let { handler ->
                        return handler(
                            extension,
                            permissions,
                            origins,
                            dataCollectionPermissions
                        )
                    }
                    return GeckoResult.fromValue(
                        WebExtension.PermissionPromptResponse(false, false, false)
                    )
                }

                override fun onUpdatePrompt(
                    extension: WebExtension,
                    newPermissions: Array<String>,
                    newOrigins: Array<String>,
                    newDataCollectionPermissions: Array<String>
                ): GeckoResult<AllowOrDeny>? {
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }

                override fun onOptionalPrompt(
                    extension: WebExtension,
                    permissions: Array<String>,
                    origins: Array<String>,
                    dataCollectionPermissions: Array<String>
                ): GeckoResult<AllowOrDeny>? {
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
            }
        )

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
                    // Only wire the Tor bridge / enable state to the
                    // bundled Shield itself. ensureBuiltIn was asked for
                    // SHIELD_ID from the APK asset; anything else coming
                    // back under that call is not trusted.
                    if (ext == null || ext.id != SHIELD_ID) {
                        Log.e(TAG, "Apex Shield missing or unexpected id: ${ext?.id}")
                        return@accept
                    }
                    shieldExtension = ext
                    runtime.webExtensionController.setAllowedInPrivateBrowsing(ext, true)
                    // Bridge to torproxy.js so Tor config (endpoint +
                    // per-site isolation) reaches the extension proxy.
                    runCatching {
                        ext.setMessageDelegate(
                            object : WebExtension.MessageDelegate {
                                override fun onConnect(port: WebExtension.Port) {
                                    // GeckoView docs: port/native messages
                                    // are untrusted — verify the sender
                                    // before trusting this port with Tor
                                    // config. Only the Shield background
                                    // script (session == null) may hold
                                    // apex-tor; a content script running
                                    // in a web page (session != null) or
                                    // any other extension must not receive
                                    // the replayed config or displace the
                                    // real torproxy port.
                                    val sender = port.sender
                                    if (port.name != TOR_PORT_NAME ||
                                        sender.session != null ||
                                        sender.webExtension.id != SHIELD_ID
                                    ) {
                                        Log.w(
                                            TAG,
                                            "Rejected apex-tor port from untrusted sender"
                                        )
                                        runCatching { port.disconnect() }
                                        return
                                    }
                                    torPort = port
                                    port.setDelegate(
                                        object : WebExtension.PortDelegate {
                                            override fun onPortMessage(
                                                message: Any,
                                                port: WebExtension.Port
                                            ) {
                                                // The apex-tor protocol is
                                                // app -> extension only.
                                                // Extension-originated port
                                                // messages are untrusted and
                                                // must never change Tor
                                                // routing state: ignore.
                                            }

                                            override fun onDisconnect(p: WebExtension.Port) {
                                                if (torPort === p) torPort = null
                                            }
                                        }
                                    )
                                    lastTorSettings?.let { sendTorConfig(it) }
                                    pendingShieldAction?.let { action ->
                                        pendingShieldAction = null
                                        runCatching {
                                            port.postMessage(JSONObject().put("type", action))
                                        }.onFailure {
                                            Log.w(TAG, "Unable to flush queued $action", it)
                                        }
                                    }
                                }

                                override fun onMessage(
                                    nativeApp: String,
                                    message: Any,
                                    sender: WebExtension.MessageSender
                                ): GeckoResult<Any>? {
                                    // No sendNativeMessage handling: the
                                    // bridge is connectNative-only and
                                    // one-way (app -> extension).
                                    return null
                                }
                            },
                            TOR_PORT_NAME
                        )
                    }
                    // Honor a persisted shields-off choice recorded while
                    // this async install was in flight instead of
                    // unconditionally enabling the extension.
                    val operation = if (shieldEnabledDesired) {
                        runtime.webExtensionController.enable(
                            ext,
                            WebExtensionController.EnableSource.APP
                        )
                    } else {
                        runtime.webExtensionController.disable(
                            ext,
                            WebExtensionController.EnableSource.APP
                        )
                    }
                    operation.accept(
                        { updated -> if (updated != null) shieldExtension = updated },
                        { error -> Log.w(TAG, "Unable to apply initial Shield state", error) }
                    )
                    Log.i(TAG, "Apex Shield installed")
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
        // Shape-validate what crosses the port: torproxy.js trusts
        // host/port verbatim for its proxy settings, so normalize here
        // (same fallback as init) instead of forwarding unchecked values.
        val safe = settings.copy(
            torSocksHost = TorConfig.normalizeHost(settings.torSocksHost)
                ?: TorConfig.DEFAULT_HOST,
            torSocksPort = TorConfig.normalizePort(settings.torSocksPort)
                ?: TorConfig.DEFAULT_PORT
        )
        lastTorSettings = safe
        val port = torPort ?: return
        runCatching {
            port.postMessage(
                JSONObject()
                    .put("enabled", safe.torEnabled)
                    .put("host", safe.torSocksHost)
                    .put("port", safe.torSocksPort)
                    .put("isolate", safe.torIsolatePerSite)
            )
        }.onFailure { Log.w(TAG, "Unable to send Tor config to extension", it) }
    }

    /** Asks the Shield extension to start the hide-element picker on the active tab. */
    fun sendHideElementRequest() = sendShieldAction("apex-hide-element")

    /** Asks the Shield extension to open the autofill panel on the active tab (3-dot menu). */
    fun sendAutofillRequest() = sendShieldAction("apex-autofill")

    private fun sendShieldAction(type: String) {
        val port = torPort
        if (port == null) {
            pendingShieldAction = type // latest action wins
            Log.w(TAG, "Shield port not connected; queued $type")
            return
        }
        runCatching {
            port.postMessage(JSONObject().put("type", type))
        }.onFailure {
            if (torPort === port) torPort = null // stale port: requeue
            pendingShieldAction = type
            Log.w(TAG, "Unable to send $type request", it)
        }
    }

    fun setShieldEnabled(enabled: Boolean) {
        // Record first: if the async Shield install has not landed yet,
        // installShield applies this state when it completes.
        shieldEnabledDesired = enabled
        val extension = shieldExtension ?: return
        runCatching {
            val operation = if (enabled) {
                runtime.webExtensionController.enable(extension, WebExtensionController.EnableSource.APP)
            } else {
                runtime.webExtensionController.disable(extension, WebExtensionController.EnableSource.APP)
            }
            operation.accept({ updated ->
                if (updated != null) shieldExtension = updated
            }, { error ->
                Log.w(TAG, "Unable to toggle shield", error)
            })
        }.onFailure { Log.w(TAG, "Unable to toggle shield", it) }
    }

    /**
     * Fail-closed load guard for in-page navigation/redirects (C2/H4):
     * .onion targets are denied unless Tor routing was applied at runtime
     * creation, and local/unsafe schemes (file/javascript/content/intent/
     * apex/view-source/chrome/resource/…) never load inside Gecko.
     * Top-level data: navigations (opaque-origin phishing pages) and
     * non-blank/srcdoc about: pages are denied too; data: stays allowed
     * for subframes, where embedded data documents are legitimate.
     * The VM's positive whitelist in loadUrl() is the entry-point check
     * for app-initiated loads; this gate covers redirects, link clicks,
     * subframes and popups that never pass through the VM.
     */
    private fun isBlockedLoad(uri: String, isTopLevel: Boolean = true): Boolean {
        // WHATWG URL parsing (followed by Gecko) strips leading/trailing
        // C0 controls and space and removes tab/LF/CR anywhere in the
        // URL. Normalize the same way before inspecting the scheme, so
        // obfuscations like "java\tscript:" or " file:..." cannot slip
        // past while Gecko still parses them as the blocked scheme.
        // (Gecko normally hands us a serialized spec, but app-initiated
        // loadUri values reach this delegate raw.)
        val cleaned = uri.trim { it <= ' ' }
            .filterNot { it == '\t' || it == '\n' || it == '\r' }
        if (TorConfig.isOnionUrl(cleaned) && !torApplied) return true
        val colon = cleaned.indexOf(':')
        // Schemeless/relative input fails closed: loads reaching this
        // delegate are absolute specs, so a missing scheme is malformed.
        if (colon < 0) return true
        val scheme = cleaned.substring(0, colon).lowercase()
        return when (scheme) {
            "http", "https", "blob" -> false
            "data" -> isTopLevel
            "about" -> {
                val path = cleaned.substring(colon + 1)
                    .substringBefore('?').substringBefore('#')
                    .trimStart('/').lowercase()
                path != "blank" && path != "srcdoc" && path != "neterror"
            }
            // The PDF.js viewer document is the one legitimate
            // resource:// load (its load URI is the http(s) PDF, with a
            // resource://pdf.js principal); every other resource: load
            // from web content is a local-file disclosure attempt.
            "resource" -> !cleaned.lowercase().startsWith("resource://pdf.js/")
            "file", "content", "javascript", "vbscript", "intent",
            "android-app", "apex", "view-source", "chrome",
            "chrome-resource", "moz-extension", "jar", "wyciwyg",
            "filesystem" -> true
            // Fail closed: an unknown scheme is never loaded inside Gecko.
            else -> true
        }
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
                return if (isBlockedLoad(request.uri, isTopLevel = false)) {
                    GeckoResult.fromValue(AllowOrDeny.DENY)
                } else {
                    null
                }
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                // Some Gecko popup paths (WindowWatcher/handleNewSession)
                // reach onNewSession without a prior onLoadRequest on the
                // source session, so apply the same fail-closed gate here
                // before asking the listener to create a tab. Blank
                // targets (window.open("")) become about:blank and are
                // re-gated on their first real navigation.
                if (uri.isNotBlank() && isBlockedLoad(uri, isTopLevel = true)) {
                    return GeckoResult.fromValue<GeckoSession>(null)
                }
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
                // Fail closed, explicitly. Returning null here is converted
                // by GeckoView to VALUE_PROMPT with no UI ever shown (the
                // request is denied but stored as prompt-forever, and the
                // meaning depends on that conversion). Instead: preserve
                // only an explicit stored ALLOW the user set per-site;
                // everything still at PROMPT (geolocation, notifications,
                // persistent storage, DRM, autoplay, …) is DENY. The user
                // can allow a site afterwards from Site permissions.
                // Tracking stays denied for every site.
                val value =
                    if (permission.permission == GeckoSession.PermissionDelegate.PERMISSION_TRACKING) {
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                    } else if (
                        permission.value ==
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    ) {
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    } else {
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                    }
                return GeckoResult.fromValue(value)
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
            // Require Mozilla signatures for user-installed add-ons.
            // The bundled Apex Shield needs no exception: it is a
            // built-in (resource://android) add-on, and Gecko exempts
            // built-ins from signing (XPIInstall.shouldVerifySignedState
            // returns NOT_REQUIRED for built-in locations and
            // XPIDatabase.isCorrectlySigned is true for KEY_APP_BUILTINS).
            append("  xpinstall.signatures.required: true\n")
        }

        private fun cookieBehavior(settings: AppSettings): Int = when {
            !settings.blockCookies -> 0
            settings.blockCookies -> 5
            else -> 1
        }
    }
}
