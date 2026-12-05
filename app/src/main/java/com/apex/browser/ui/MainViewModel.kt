package com.apex.browser.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.apex.browser.ApexApplication
import com.apex.browser.data.local.ApexDatabase
import com.apex.browser.data.local.BookmarkEntity
import com.apex.browser.data.local.HistoryEntity
import com.apex.browser.data.preferences.PreferencesRepository
import com.apex.browser.engine.GeckoViewManager
import com.apex.browser.shields.ShieldsManager
import com.apex.browser.ui.components.BookmarkItem
import com.apex.browser.ui.components.RecentSite
import com.apex.browser.util.AppExecutors
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val apexApp = application as ApexApplication
    private val database: ApexDatabase = apexApp.getDatabase()
    private val preferencesRepository: PreferencesRepository = apexApp.getPreferencesRepository()
    private val geckoViewManager: GeckoViewManager = apexApp.getGeckoViewManager()
    private val shieldsManager: ShieldsManager = apexApp.getShieldsManager()
    private val appExecutors: AppExecutors = apexApp.getAppExecutors()

    // UI State
    private val _addressText = MutableLiveData<String>("")
    val addressText: LiveData<String> = _addressText

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _canGoBack = MutableLiveData<Boolean>(false)
    val canGoBack: LiveData<Boolean> = _canGoBack

    private val _canGoForward = MutableLiveData<Boolean>(false)
    val canGoForward: LiveData<Boolean> = _canGoForward

    private val _currentTitle = MutableLiveData<String>("")
    val currentTitle: LiveData<String> = _currentTitle

    private val _currentUrl = MutableLiveData<String>("")
    val currentUrl: LiveData<String> = _currentUrl

    private val _shieldsStatus = MutableLiveData<ShieldsStatus>()
    val shieldsStatus: LiveData<ShieldsStatus> = _shieldsStatus

    private val _tabCount = MutableLiveData<Int>(0)
    val tabCount: LiveData<Int> = _tabCount

    private val _isPrivate = MutableLiveData<Boolean>(false)
    val isPrivate: LiveData<Boolean> = _isPrivate

    // Recent sites and bookmarks for new tab page
    private val _recentSites = MutableLiveData<List<RecentSite>>(emptyList())
    val recentSites: LiveData<List<RecentSite>> = _recentSites

    private val _bookmarks = MutableLiveData<List<BookmarkItem>>(emptyList())
    val bookmarks: LiveData<List<BookmarkItem>> = _bookmarks

    init {
        loadInitialData()
        observeShields()
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            // Load recent sites from history
            loadRecentSites()

            // Load bookmarks
            loadBookmarks()
        }
    }

    private fun loadRecentSites() {
        appExecutors.getIoExecutor().execute {
            try {
                val history = database.historyDao().getHistory(20, 0).first()
                val sites = history
                    .filter { it.title != null && it.title!.isNotBlank() }
                    .distinctBy { it.domain }
                    .take(8)
                    .map { RecentSite(
                        title = it.title!!,
                        url = it.url,
                        domain = it.domain,
                        faviconUrl = it.faviconUrl,
                        lastVisited = it.visitTime
                    ) }
                _recentSites.postValue(sites)
            } catch (e: Exception) {
                Timber.e(e, "Failed to load recent sites")
            }
        }
    }

    private fun loadBookmarks() {
        appExecutors.getIoExecutor().execute {
            try {
                val bookmarksList = database.bookmarkDao().getAll().first()
                val items = bookmarksList
                    .take(8)
                    .map { BookmarkItem(
                        id = it.id,
                        title = it.title,
                        url = it.url,
                        folderId = it.folderId
                    ) }
                _bookmarks.postValue(items)
            } catch (e: Exception) {
                Timber.e(e, "Failed to load bookmarks")
            }
        }
    }

    private fun observeShields() {
        viewModelScope.launch {
            shieldsManager.getShieldsStatus("").let { status ->
                _shieldsStatus.postValue(status)
            }
        }
    }

    // Actions
    fun onAddressChanged(text: String) {
        _addressText.value = text
    }

    fun onAddressSubmitted(text: String) {
        val url = normalizeUrl(text)
        _addressText.value = url
        loadUrl(url)
    }

    fun loadUrl(url: String) {
        _isLoading.value = true
        // Actual loading happens in the GeckoSessionWrapper
        // This would be called from the UI layer with the session
    }

    fun onPageLoadStart(url: String) {
        _isLoading.value = true
        _currentUrl.value = url
    }

    fun onPageLoadStop(url: String, success: Boolean) {
        _isLoading.value = false
        if (success) {
            _currentUrl.value = url
        }
    }

    fun onTitleChanged(title: String?) {
        _currentTitle.value = title ?: ""
    }

    fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean) {
        _canGoBack.value = canGoBack
        _canGoForward.value = canGoForward
    }

    fun goBack() {
        // Handled by session
    }

    fun goForward() {
        // Handled by session
    }

    fun reload() {
        // Handled by session
    }

    fun stop() {
        // Handled by session
    }

    fun toggleShields() {
        // Toggle shields for current site
    }

    fun openShieldsPanel() {
        // Show shields bottom sheet
    }

    fun newTab(isPrivate: Boolean = false) {
        // Create new tab
    }

    fun closeTab(tabId: Long) {
        // Close tab
    }

    private fun normalizeUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""

        // Check if it's a valid URL
        if (trimmed.contains(".") && !trimmed.contains(" ") && (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.contains("."))) {
            if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                return "https://$trimmed"
            }
            return trimmed
        }

        // Otherwise treat as search query
        val searchEngine = getDefaultSearchEngine()
        return String.format(searchEngine, Uri.encode(trimmed))
    }

    private fun getDefaultSearchEngine(): String {
        // Get from preferences
        return "https://duckduckgo.com/?q=%s"
    }

    fun updateShieldsStatus(status: ShieldsStatus) {
        _shieldsStatus.postValue(status)
    }

    fun updateTabCount(count: Int) {
        _tabCount.postValue(count)
    }

    fun setPrivateMode(isPrivate: Boolean) {
        _isPrivate.postValue(isPrivate)
    }

    override fun onCleared() {
        super.onCleared()
        // Cleanup
    }
}