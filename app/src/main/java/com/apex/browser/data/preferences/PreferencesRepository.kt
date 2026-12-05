package com.apex.browser.data.preferences

import android.content.Context
import androidx.datastore.preferences.Preferences
import androidx.datastore.preferences.PreferencesKeys
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesKey
import androidx.datastore.preferences.rxjava3.RxPreferenceDataStoreBuilder
import androidx.datastore.rxjava3.RxDataStore
import com.apex.browser.util.AppExecutors
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.tasks.await

// Preference Keys
private object PrefKeys {
    // Theme
    val THEME_MODE = preferencesKey<int>("theme_mode") // 0=system, 1=light, 2=dark
    val TOOLBAR_POSITION = preferencesKey<int>("toolbar_position") // 0=top, 1=bottom

    // Search
    val DEFAULT_SEARCH_ENGINE = preferencesKey<String>("default_search_engine")
    val SEARCH_SUGGESTIONS_ENABLED = preferencesKey<Boolean>("search_suggestions_enabled")
    val CUSTOM_SEARCH_ENGINES = preferencesKey<String>("custom_search_engines_json")

    // Privacy/Shields
    val SHIELDS_MODE = preferencesKey<int>("shields_mode") // 0=standard, 1=strict, 2=custom
    val TRACKER_PROTECTION_ENABLED = preferencesKey<Boolean>("tracker_protection_enabled")
    val COOKIE_PROTECTION_ENABLED = preferencesKey<Boolean>("cookie_protection_enabled")
    val FINGERPRINTING_PROTECTION_ENABLED = preferencesKey<Boolean>("fingerprinting_protection_enabled")
    val HTTPS_ONLY_MODE = preferencesKey<Boolean>("https_only_mode")
    val SECURE_DNS_PROVIDER = preferencesKey<String>("secure_dns_provider")
    val SECURE_DNS_ENABLED = preferencesKey<Boolean>("secure_dns_enabled")

    // Shields per-site exceptions
    val SHIELDS_EXCEPTIONS = preferencesKey<String>("shields_exceptions_json")

    // Browsing
    val HOMEPAGE_URL = preferencesKey<String>("homepage_url")
    val BLOCK_POPUPS = preferencesKey<Boolean>("block_popups")
    val BLOCK_AUTOPLAY = preferencesKey<Boolean>("block_autoplay")
    val ENABLE_READER_MODE = preferencesKey<Boolean>("enable_reader_mode")

    // Tabs
    val TAB_BEHAVIOR = preferencesKey<int>("tab_behavior") // 0=new tab page, 1=homepage, 2=blank
    val SHOW_TAB_COUNT = preferencesKey<Boolean>("show_tab_count")

    // Downloads
    val DOWNLOAD_LOCATION = preferencesKey<String>("download_location")
    val ASK_DOWNLOAD_LOCATION = preferencesKey<Boolean>("ask_download_location")

    // Advanced
    val CUSTOM_FILTER_LISTS = preferencesKey<String>("custom_filter_lists_json")
    val CUSTOM_FILTER_RULES = preferencesKey<String>("custom_filter_rules_json")
    val EXPERIMENTAL_FEATURES = preferencesKey<Boolean>("experimental_features")
    val FILTER_LISTS_LAST_UPDATE = preferencesKey<Long>("filter_lists_last_update")

    // Privacy: Private browsing
    val PRIVATE_BROWSING_DEFAULT = preferencesKey<Boolean>("private_browsing_default")

    // First run
    val IS_FIRST_RUN = preferencesKey<Boolean>("is_first_run")
    val APP_VERSION_CODE = preferencesKey<Long>("app_version_code")
}

class PreferencesRepository(
    private val dataStore: RxDataStore<Preferences>,
    private val ioDispatcher: CoroutineDispatcher
) {

    // Theme
    val themeMode: Flowable<Int> = dataStore.data
        .map { it[PrefKeys.THEME_MODE] ?: 0 }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val toolbarPosition: Flowable<Int> = dataStore.data
        .map { it[PrefKeys.TOOLBAR_POSITION] ?: 0 }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    // Search
    val defaultSearchEngine: Flowable<String> = dataStore.data
        .map { it[PrefKeys.DEFAULT_SEARCH_ENGINE] ?: "https://duckduckgo.com/?q=%s" }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val searchSuggestionsEnabled: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.SEARCH_SUGGESTIONS_ENABLED] ?: true }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    // Shields/Privacy
    val shieldsMode: Flowable<Int> = dataStore.data
        .map { it[PrefKeys.SHIELDS_MODE] ?: 0 }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val trackerProtectionEnabled: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.TRACKER_PROTECTION_ENABLED] ?: true }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val cookieProtectionEnabled: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.COOKIE_PROTECTION_ENABLED] ?: true }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val fingerprintingProtectionEnabled: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.FINGERPRINTING_PROTECTION_ENABLED] ?: true }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val httpsOnlyMode: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.HTTPS_ONLY_MODE] ?: false }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val secureDnsProvider: Flowable<String> = dataStore.data
        .map { it[PrefKeys.SECURE_DNS_PROVIDER] ?: "cloudflare" }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val secureDnsEnabled: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.SECURE_DNS_ENABLED] ?: false }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    // Browsing
    val homepageUrl: Flowable<String> = dataStore.data
        .map { it[PrefKeys.HOMEPAGE_URL] ?: "apex://newtab" }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val blockPopups: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.BLOCK_POPUPS] ?: true }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val blockAutoplay: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.BLOCK_AUTOPLAY] ?: true }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val enableReaderMode: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.ENABLE_READER_MODE] ?: true }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    // Tabs
    val tabBehavior: Flowable<Int> = dataStore.data
        .map { it[PrefKeys.TAB_BEHAVIOR] ?: 0 }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    // Downloads
    val downloadLocation: Flowable<String> = dataStore.data
        .map { it[PrefKeys.DOWNLOAD_LOCATION] ?: "" }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val askDownloadLocation: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.ASK_DOWNLOAD_LOCATION] ?: false }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    // Advanced
    val experimentalFeatures: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.EXPERIMENTAL_FEATURES] ?: false }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    val filterListsLastUpdate: Flowable<Long> = dataStore.data
        .map { it[PrefKeys.FILTER_LISTS_LAST_UPDATE] ?: 0L }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    // First run
    val isFirstRun: Flowable<Boolean> = dataStore.data
        .map { it[PrefKeys.IS_FIRST_RUN] ?: true }
        .distinctUntilChanged()
        .subscribeOn(Schedulers.from(ioDispatcher.asExecutor()))

    // Suspend functions for one-shot reads
    suspend fun getThemeMode(): Int = dataStore.data.first().await() [PrefKeys.THEME_MODE] ?: 0
    suspend fun getShieldsMode(): Int = dataStore.data.first().await() [PrefKeys.SHIELDS_MODE] ?: 0
    suspend fun getDefaultSearchEngine(): String = dataStore.data.first().await() [PrefKeys.DEFAULT_SEARCH_ENGINE] ?: "https://duckduckgo.com/?q=%s"
    suspend fun getHomepageUrl(): String = dataStore.data.first().await() [PrefKeys.HOMEPAGE_URL] ?: "apex://newtab"
    suspend fun isFirstRun(): Boolean = dataStore.data.first().await() [PrefKeys.IS_FIRST_RUN] ?: true
    suspend fun getTrackerProtectionEnabled(): Boolean = dataStore.data.first().await() [PrefKeys.TRACKER_PROTECTION_ENABLED] ?: true
    suspend fun getCookieProtectionEnabled(): Boolean = dataStore.data.first().await() [PrefKeys.COOKIE_PROTECTION_ENABLED] ?: true
    suspend fun getFingerprintingProtectionEnabled(): Boolean = dataStore.data.first().await() [PrefKeys.FINGERPRINTING_PROTECTION_ENABLED] ?: true
    suspend fun getHttpsOnlyMode(): Boolean = dataStore.data.first().await() [PrefKeys.HTTPS_ONLY_MODE] ?: false
    suspend fun getSecureDnsEnabled(): Boolean = dataStore.data.first().await() [PrefKeys.SECURE_DNS_ENABLED] ?: false
    suspend fun getSecureDnsProvider(): String = dataStore.data.first().await() [PrefKeys.SECURE_DNS_PROVIDER] ?: "cloudflare"
    suspend fun getBlockPopups(): Boolean = dataStore.data.first().await() [PrefKeys.BLOCK_POPUPS] ?: true
    suspend fun getBlockAutoplay(): Boolean = dataStore.data.first().await() [PrefKeys.BLOCK_AUTOPLAY] ?: true

    // Write functions
    suspend fun setThemeMode(mode: Int) = dataStore.updateDataAsync { it[PrefKeys.THEME_MODE] = mode }.await()
    suspend fun setToolbarPosition(position: Int) = dataStore.updateDataAsync { it[PrefKeys.TOOLBAR_POSITION] = position }.await()
    suspend fun setDefaultSearchEngine(engine: String) = dataStore.updateDataAsync { it[PrefKeys.DEFAULT_SEARCH_ENGINE] = engine }.await()
    suspend fun setSearchSuggestionsEnabled(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.SEARCH_SUGGESTIONS_ENABLED] = enabled }.await()
    suspend fun setShieldsMode(mode: Int) = dataStore.updateDataAsync { it[PrefKeys.SHIELDS_MODE] = mode }.await()
    suspend fun setTrackerProtectionEnabled(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.TRACKER_PROTECTION_ENABLED] = enabled }.await()
    suspend fun setCookieProtectionEnabled(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.COOKIE_PROTECTION_ENABLED] = enabled }.await()
    suspend fun setFingerprintingProtectionEnabled(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.FINGERPRINTING_PROTECTION_ENABLED] = enabled }.await()
    suspend fun setHttpsOnlyMode(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.HTTPS_ONLY_MODE] = enabled }.await()
    suspend fun setSecureDnsEnabled(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.SECURE_DNS_ENABLED] = enabled }.await()
    suspend fun setSecureDnsProvider(provider: String) = dataStore.updateDataAsync { it[PrefKeys.SECURE_DNS_PROVIDER] = provider }.await()
    suspend fun setHomepageUrl(url: String) = dataStore.updateDataAsync { it[PrefKeys.HOMEPAGE_URL] = url }.await()
    suspend fun setBlockPopups(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.BLOCK_POPUPS] = enabled }.await()
    suspend fun setBlockAutoplay(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.BLOCK_AUTOPLAY] = enabled }.await()
    suspend fun setEnableReaderMode(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.ENABLE_READER_MODE] = enabled }.await()
    suspend fun setTabBehavior(behavior: Int) = dataStore.updateDataAsync { it[PrefKeys.TAB_BEHAVIOR] = behavior }.await()
    suspend fun setDownloadLocation(location: String) = dataStore.updateDataAsync { it[PrefKeys.DOWNLOAD_LOCATION] = location }.await()
    suspend fun setAskDownloadLocation(ask: Boolean) = dataStore.updateDataAsync { it[PrefKeys.ASK_DOWNLOAD_LOCATION] = ask }.await()
    suspend fun setExperimentalFeatures(enabled: Boolean) = dataStore.updateDataAsync { it[PrefKeys.EXPERIMENTAL_FEATURES] = enabled }.await()
    suspend fun setFilterListsLastUpdate(timestamp: Long) = dataStore.updateDataAsync { it[PrefKeys.FILTER_LISTS_LAST_UPDATE] = timestamp }.await()
    suspend fun setFirstRunComplete() = dataStore.updateDataAsync { it[PrefKeys.IS_FIRST_RUN] = false }.await()
    suspend fun setAppVersionCode(code: Long) = dataStore.updateDataAsync { it[PrefKeys.APP_VERSION_CODE] = code }.await()

    // Complex JSON preferences (using Single for one-shot)
    fun setCustomSearchEngines(json: String): Single<Unit> = dataStore.updateData { it[PrefKeys.CUSTOM_SEARCH_ENGINES] = json }
    fun getCustomSearchEngines(): Single<String> = dataStore.data.firstOrError().map { it[PrefKeys.CUSTOM_SEARCH_ENGINES] ?: "[]" }.toSingle()

    fun setShieldsExceptions(json: String): Single<Unit> = dataStore.updateData { it[PrefKeys.SHIELDS_EXCEPTIONS] = json }
    fun getShieldsExceptions(): Single<String> = dataStore.data.firstOrError().map { it[PrefKeys.SHIELDS_EXCEPTIONS] ?: "{}" }.toSingle()

    fun setCustomFilterLists(json: String): Single<Unit> = dataStore.updateData { it[PrefKeys.CUSTOM_FILTER_LISTS] = json }
    fun getCustomFilterLists(): Single<String> = dataStore.data.firstOrError().map { it[PrefKeys.CUSTOM_FILTER_LISTS] ?: "[]" }.toSingle()

    fun setCustomFilterRules(json: String): Single<Unit> = dataStore.updateData { it[PrefKeys.CUSTOM_FILTER_RULES] = json }
    fun getCustomFilterRules(): Single<String> = dataStore.data.firstOrError().map { it[PrefKeys.CUSTOM_FILTER_RULES] ?: "[]" }.toSingle()

    // Completable for fire-and-forget
    fun setFilterListsLastUpdateCompletable(timestamp: Long): Completable = dataStore.updateData { it[PrefKeys.FILTER_LISTS_LAST_UPDATE] = timestamp }.ignoreElement()
}