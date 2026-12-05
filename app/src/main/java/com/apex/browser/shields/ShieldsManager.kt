package com.apex.browser.shields

import android.content.Context
import android.net.Uri
import android.webkit.ValueCallback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.OnLifecycleEvent
import com.apex.browser.data.local.ApexDatabase
import com.apex.browser.data.local.FilterListEntity
import com.apex.browser.data.preferences.PreferencesRepository
import com.apex.browser.engine.GeckoSessionWrapper
import com.apex.browser.util.AppExecutors
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class ShieldsManager(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val appExecutors: AppExecutors
) : LifecycleObserver {

    // Adblock engine (native via JNI)
    private val adblockEngine = AdblockEngine()

    // Filter lists
    private val filterLists = mutableMapOf<String, FilterListEntity>()
    private val compiledRules = ConcurrentHashMap<String, CompiledRules>()

    // Statistics
    private val blockedRequests = AtomicLong(0)
    private val blockedTrackers = AtomicLong(0)
    private val blockedAds = AtomicLong(0)
    private val httpsUpgrades = AtomicLong(0)

    // Per-site settings
    private val siteSettings = mutableMapOf<String, SiteShieldsSettings>()

    // Initialization state
    private var isInitialized = false
    private var initializationCallback: ((Boolean) -> Unit)? = null

    init {
        initialize()
    }

    private fun initialize() {
        appExecutors.getIoExecutor().execute {
            try {
                // Load filter lists from database
                loadFilterLists()

                // Initialize adblock engine
                val success = adblockEngine.init(context)

                if (success) {
                    // Compile and load rules
                    compileAndLoadRules()

                    // Load site exceptions
                    loadSiteExceptions()
                }

                isInitialized = true
                initializationCallback?.invoke(success)
                Timber.d("ShieldsManager initialized: $success")
            } catch (e: Exception) {
                Timber.e(e, "Failed to initialize ShieldsManager")
                isInitialized = true
                initializationCallback?.invoke(false)
            }
        }
    }

    fun onInitialized(callback: (Boolean) -> Unit) {
        if (isInitialized) {
            callback(true)
        } else {
            initializationCallback = callback
        }
    }

    private fun loadFilterLists() {
        // Load from database - will be implemented with database access
        // For now, add built-in lists
        val builtInLists = listOf(
            FilterListEntity(
                id = "easylist",
                name = "EasyList",
                url = "https://easylist.to/easylist/easylist.txt",
                description = "Primary ad blocking filter list",
                enabled = true,
                isBuiltIn = true
            ),
            FilterListEntity(
                id = "easyprivacy",
                name = "EasyPrivacy",
                url = "https://easylist.to/easylist/easyprivacy.txt",
                description = "Privacy tracking protection filter list",
                enabled = true,
                isBuiltIn = true
            ),
            FilterListEntity(
                id = "annoyances",
                name = "EasyList Cookie & Annoyances",
                url = "https://easylist.to/easylist/easylist-cookie.txt",
                description = "Cookie banners and annoyances filter list",
                enabled = true,
                isBuiltIn = true
            )
        )

        builtInLists.forEach { list ->
            filterLists[list.id] = list
        }
    }

    private fun compileAndLoadRules() {
        val enabledLists = filterLists.values.filter { it.enabled }
        val allRules = StringBuilder()

        enabledLists.forEach { list ->
            // In real implementation, load rules from cached files
            // For now, we'll add placeholder rules
            allRules.append("! ${list.name}\n")
        }

        val rulesText = allRules.toString()
        adblockEngine.compileRules(rulesText) { compiled ->
            if (compiled != null) {
                compiledRules["default"] = compiled
                adblockEngine.setRules(compiled)
                Timber.d("Adblock rules compiled and loaded")
            }
        }
    }

    private fun loadSiteExceptions() {
        // Load from preferences
        // preferencesRepository.getShieldsExceptions().subscribe { json ->
        //     parse and populate siteSettings
        // }
    }

    // Attach to a GeckoSession for network request filtering
    fun attachToSession(session: GeckoSession, isPrivate: Boolean) {
        // GeckoView doesn't have a direct network interceptor API like WebView
        // We use WebExtension for content blocking
        // The adblock engine can be used via WebExtension messaging

        // Set up content blocking via WebExtension
        setupContentBlocking(session, isPrivate)
    }

    private fun setupContentBlocking(session: GeckoSession, isPrivate: Boolean) {
        // This would typically involve:
        // 1. Creating a WebExtension with declarativeNetRequest or webRequest API
        // 2. Installing it in the session
        // 3. Communicating rules to the extension

        // For GeckoView, the approach is:
        // - Use WebExtension with declarativeNetRequest (MV3) or webRequest (MV2)
        // - Compile filter lists to declarativeNetRequest format
        // - Update rules dynamically

        Timber.d("Setting up content blocking for session (private: $isPrivate)")
    }

    // Filter navigation requests
    fun filterNavigationRequest(request: GeckoSession.LoadRequest) {
        val url = request.uri.toString()
        val siteSettings = getSiteSettings(Uri.parse(url).host)

        // Check if shields are disabled for this site
        if (siteSettings?.shieldsDisabled == true) {
            return
        }

        // Check against compiled rules
        val result = adblockEngine.checkUrl(url, request.triggerType)

        if (result.matched) {
            blockedRequests.incrementAndGet()

            when (result.ruleType) {
                AdblockEngine.RuleType.TRACKER -> blockedTrackers.incrementAndGet()
                AdblockEngine.RuleType.AD -> blockedAds.incrementAndGet()
                AdblockEngine.RuleType.ANNOYANCE -> {} // Count separately if needed
            }

            // Cancel the request
            request.deny()
            Timber.d("Blocked request: $url (${result.ruleType})")
        } else if (result.httpsUpgrade) {
            httpsUpgrades.incrementAndGet()
            // Upgrade to HTTPS
            val httpsUrl = url.replaceFirst("http://", "https://")
            request.redirect(httpsUrl)
        }
    }

    // Handle permission requests
    fun handlePermissionRequest(
        request: GeckoSession.PermissionRequest,
        callback: GeckoSession.PermissionDelegate.Callback
    ) {
        val origin = request.origin
        val siteSettings = getSiteSettings(Uri.parse(origin).host)

        // Check per-site permission settings
        val permissionType = request.name
        val savedPermission = siteSettings?.permissions?.getOrDefault(permissionType, PermissionStatus.ASK)

        when (savedPermission) {
            PermissionStatus.GRANTED -> callback.allow()
            PermissionStatus.DENIED -> callback.deny()
            else -> {
                // Show prompt to user (would be handled by UI layer)
                // For now, default to ask
                callback.dismiss()
            }
        }
    }

    // Get shields status for a URL
    fun getShieldsStatus(url: String): ShieldsStatus {
        val host = Uri.parse(url).host
        val siteSettings = getSiteSettings(host)

        return ShieldsStatus(
            shieldsUp = siteSettings?.shieldsDisabled != true,
            blockedRequests = blockedRequests.get(),
            blockedTrackers = blockedTrackers.get(),
            blockedAds = blockedAds.get(),
            httpsUpgrades = httpsUpgrades.get(),
            fingerprintingBlocked = siteSettings?.fingerprintingProtection != false,
            cookieProtection = siteSettings?.cookieProtection != false,
            mode = getCurrentMode()
        )
    }

    // Get current shields mode
    fun getCurrentMode(): ShieldsMode {
        // Read from preferences
        return ShieldsMode.STANDARD // Default
    }

    // Get site-specific settings
    fun getSiteSettings(host: String): SiteShieldsSettings? {
        return siteSettings[host]
    }

    // Update site settings
    fun updateSiteSettings(host: String, settings: SiteShieldsSettings) {
        siteSettings[host] = settings
        // Persist to preferences
        saveSiteExceptions()
    }

    // Toggle shields for a site
    fun toggleShieldsForSite(host: String, enabled: Boolean) {
        val current = getSiteSettings(host) ?: SiteShieldsSettings()
        current.shieldsDisabled = !enabled
        updateSiteSettings(host, current)
    }

    // Update filter lists
    fun updateFilterLists(callback: (Boolean) -> Unit) {
        appExecutors.getIoExecutor().execute {
            // Download and compile new filter lists
            // This would fetch from URLs and update the database
            try {
                // Download each enabled filter list
                filterLists.values.filter { it.enabled }.forEach { list ->
                    downloadAndCompileList(list)
                }

                // Recompile all rules
                compileAndLoadRules()

                // Update last update timestamp
                preferencesRepository.setFilterListsLastUpdateCompletable(System.currentTimeMillis()).subscribe()

                callback(true)
            } catch (e: Exception) {
                Timber.e(e, "Failed to update filter lists")
                callback(false)
            }
        }
    }

    private fun downloadAndCompileList(list: FilterListEntity) {
        // Download filter list and save to cache
        // Parse and add to compilation
    }

    private fun saveSiteExceptions() {
        // Serialize siteSettings to JSON and save to preferences
    }

    // Statistics
    fun getBlockedRequests(): Long = blockedRequests.get()
    fun getBlockedTrackers(): Long = blockedTrackers.get()
    fun getBlockedAds(): Long = blockedAds.get()
    fun getHttpsUpgrades(): Long = httpsUpgrades.get()

    fun resetStatistics() {
        blockedRequests.set(0)
        blockedTrackers.set(0)
        blockedAds.set(0)
        httpsUpgrades.set(0)
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_TRIM_MEMORY)
    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            // Clear some caches
            compiledRules.clear()
        }
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_LOW_MEMORY)
    fun onLowMemory() {
        compiledRules.clear()
    }

    // Cleanup
    fun shutdown() {
        adblockEngine.shutdown()
    }
}

// Data classes
data class ShieldsStatus(
    val shieldsUp: Boolean,
    val blockedRequests: Long,
    val blockedTrackers: Long,
    val blockedAds: Long,
    val httpsUpgrades: Long,
    val fingerprintingBlocked: Boolean,
    val cookieProtection: Boolean,
    val mode: ShieldsMode
)

enum class ShieldsMode {
    STANDARD,
    STRICT,
    CUSTOM
}

data class SiteShieldsSettings(
    var shieldsDisabled: Boolean = false,
    var trackerProtection: Boolean = true,
    var cookieProtection: Boolean = true,
    var fingerprintingProtection: Boolean = true,
    var httpsOnly: Boolean = false,
    var javaScriptEnabled: Boolean = true,
    var popupsAllowed: Boolean = false,
    var autoplayAllowed: Boolean = false,
    val permissions: MutableMap<String, Int> = mutableMapOf()
)

// Adblock Engine JNI Wrapper
class AdblockEngine {
    companion object {
        // Load native library
        init {
            try {
                System.loadLibrary("adblock")
            } catch (e: UnsatisfiedLinkError) {
                Timber.w("Native adblock library not found, using fallback")
            }
        }
    }

    // Native methods (to be implemented in Rust/JNI)
    external fun init(context: Context): Boolean
    external fun compileRules(rules: String, callback: (CompiledRules?) -> Unit)
    external fun setRules(rules: CompiledRules): Boolean
    external fun checkUrl(url: String, triggerType: Int): CheckResult
    external fun shutdown()

    // Fallback implementations for when native library is not available
    private var fallbackRules: String = ""

    fun init(context: Context): Boolean {
        return try {
            // Try native
            initNative(context)
        } catch (e: UnsatisfiedLinkError) {
            // Fallback to pure Kotlin implementation
            true
        }
    }

    private external fun initNative(context: Context): Boolean

    fun compileRules(rules: String, callback: (CompiledRules?) -> Unit) {
        try {
            compileRulesNative(rules, callback)
        } catch (e: UnsatisfiedLinkError) {
            // Fallback
            fallbackRules = rules
            val compiled = CompiledRules(rules.hashCode(), rules)
            callback(compiled)
        }
    }

    private external fun compileRulesNative(rules: String, callback: (CompiledRules?) -> Unit)

    fun setRules(rules: CompiledRules): Boolean {
        return try {
            setRulesNative(rules)
        } catch (e: UnsatisfiedLinkError) {
            fallbackRules = rules.source
            true
        }
    }

    private external fun setRulesNative(rules: CompiledRules): Boolean

    fun checkUrl(url: String, triggerType: Int): CheckResult {
        return try {
            checkUrlNative(url, triggerType)
        } catch (e: UnsatisfiedLinkError) {
            // Fallback: simple domain matching
            fallbackCheckUrl(url)
        }
    }

    private external fun checkUrlNative(url: String, triggerType: Int): CheckResult

    private fun fallbackCheckUrl(url: String): CheckResult {
        // Very basic fallback - in reality this would use a proper rules engine
        val lowerUrl = url.lowercase()
        val isTracker = lowerUrl.contains("google-analytics") || lowerUrl.contains("doubleclick") || lowerUrl.contains("googletagmanager")
        val isAd = lowerUrl.contains("ads") || lowerUrl.contains("advert") || lowerUrl.contains("banner")

        return CheckResult(
            matched = isTracker || isAd,
            ruleType = if (isTracker) RuleType.TRACKER else if (isAd) RuleType.AD else RuleType.NONE,
            httpsUpgrade = url.startsWith("http://") && !url.contains("localhost")
        )
    }

    fun shutdown() {
        try {
            shutdownNative()
        } catch (e: UnsatisfiedLinkError) {
            // Ignore
        }
    }

    private external fun shutdownNative()

    enum class RuleType {
        NONE,
        TRACKER,
        AD,
        ANNOYANCE,
        MALWARE,
        SOCIAL
    }

    data class CheckResult(
        val matched: Boolean,
        val ruleType: RuleType = RuleType.NONE,
        val httpsUpgrade: Boolean = false
    )
}

data class CompiledRules(
    val hash: Int,
    val source: String,
    val version: String = "1.0",
    val ruleCount: Int = 0
)