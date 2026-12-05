package com.apex.browser.data.repository

import android.content.Context
import com.apex.browser.data.local.ApexDatabase
import com.apex.browser.data.local.BookmarkEntity
import com.apex.browser.data.local.BookmarkFolderEntity
import com.apex.browser.data.local.FilterListEntity
import com.apex.browser.data.local.SearchEngineEntity
import com.apex.browser.util.AppExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import timber.log.Timber

class RepositoryInitializer(
    private val context: Context,
    private val database: ApexDatabase,
    private val appExecutors: AppExecutors
) {

    fun initialize() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                initializeBuiltInData()
                Timber.d("Repository initialized successfully")
            } catch (e: Exception) {
                Timber.e(e, "Failed to initialize repository")
            }
        }
    }

    private suspend fun initializeBuiltInData() {
        // Initialize default search engines
        initializeSearchEngines()

        // Initialize default filter lists
        initializeFilterLists()

        // Initialize default bookmark folders
        initializeBookmarkFolders()
    }

    private suspend fun initializeSearchEngines() {
        val searchEngineDao = database.searchEngineDao()
        val existing = searchEngineDao.getAll().firstOrNull() ?: emptyList()
        if (existing.isNotEmpty()) return

        val defaultEngines = listOf(
            SearchEngineEntity(
                name = "DuckDuckGo",
                keyword = "d",
                searchUrl = "https://duckduckgo.com/?q=%s",
                suggestUrl = "https://duckduckgo.com/ac/?q=%s",
                isDefault = true,
                isBuiltIn = true,
                position = 0
            ),
            SearchEngineEntity(
                name = "Google",
                keyword = "g",
                searchUrl = "https://www.google.com/search?q=%s",
                suggestUrl = "https://www.google.com/complete/search?q=%s",
                isDefault = false,
                isBuiltIn = true,
                position = 1
            ),
            SearchEngineEntity(
                name = "Bing",
                keyword = "b",
                searchUrl = "https://www.bing.com/search?q=%s",
                suggestUrl = "https://api.bing.com/osjson.aspx?query=%s",
                isDefault = false,
                isBuiltIn = true,
                position = 2
            ),
            SearchEngineEntity(
                name = "Brave Search",
                keyword = "br",
                searchUrl = "https://search.brave.com/search?q=%s",
                suggestUrl = "https://search.brave.com/api/suggest?q=%s",
                isDefault = false,
                isBuiltIn = true,
                position = 3
            ),
            SearchEngineEntity(
                name = "Startpage",
                keyword = "sp",
                searchUrl = "https://www.startpage.com/sp/search?q=%s",
                suggestUrl = "https://www.startpage.com/sp/suggest?q=%s",
                isDefault = false,
                isBuiltIn = true,
                position = 4
            )
        )

        searchEngineDao.insertAll(defaultEngines)
    }

    private suspend fun initializeFilterLists() {
        val filterListDao = database.filterListDao()
        val existing = filterListDao.getAll().firstOrNull() ?: emptyList()
        if (existing.isNotEmpty()) return

        val defaultLists = listOf(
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
                id = "easylist-cookie",
                name = "EasyList Cookie & Annoyances",
                url = "https://easylist.to/easylist/easylist-cookie.txt",
                description = "Cookie banners and annoyances filter list",
                enabled = true,
                isBuiltIn = true
            ),
            FilterListEntity(
                id = "ublock-filters",
                name = "uBlock Filters",
                url = "https://raw.githubusercontent.com/uBlockOrigin/uAssets/main/filters/filters.txt",
                description = "uBlock Origin filter lists",
                enabled = false,
                isBuiltIn = true
            ),
            FilterListEntity(
                id = "ublock-privacy",
                name = "uBlock Privacy",
                url = "https://raw.githubusercontent.com/uBlockOrigin/uAssets/main/filters/privacy.txt",
                description = "uBlock Origin privacy filters",
                enabled = false,
                isBuiltIn = true
            ),
            FilterListEntity(
                id = "ublock-annoyances",
                name = "uBlock Annoyances",
                url = "https://raw.githubusercontent.com/uBlockOrigin/uAssets/main/filters/annoyances.txt",
                description = "uBlock Origin annoyance filters",
                enabled = false,
                isBuiltIn = true
            ),
            FilterListEntity(
                id = "ublock-malware",
                name = "uBlock Malware",
                url = "https://raw.githubusercontent.com/uBlockOrigin/uAssets/main/filters/badware.txt",
                description = "uBlock Origin malware domains",
                enabled = false,
                isBuiltIn = true
            )
        )

        filterListDao.insertAll(defaultLists)
    }

    private suspend fun initializeBookmarkFolders() {
        val folderDao = database.bookmarkFolderDao()
        val existing = folderDao.getAll().firstOrNull() ?: emptyList()
        if (existing.isNotEmpty()) return

        // Create root folder structure
        val rootFolder = BookmarkFolderEntity(
            id = BookmarkFolderEntity.ROOT_FOLDER_ID,
            name = "Bookmarks",
            parentId = null,
            position = 0
        )
        folderDao.insert(rootFolder)

        val toolbarFolder = BookmarkFolderEntity(
            name = "Toolbar",
            parentId = BookmarkFolderEntity.ROOT_FOLDER_ID,
            position = 0
        )
        folderDao.insert(toolbarFolder)

        val otherFolder = BookmarkFolderEntity(
            name = "Other Bookmarks",
            parentId = BookmarkFolderEntity.ROOT_FOLDER_ID,
            position = 1
        )
        folderDao.insert(otherFolder)

        val mobileFolder = BookmarkFolderEntity(
            name = "Mobile Bookmarks",
            parentId = BookmarkFolderEntity.ROOT_FOLDER_ID,
            position = 2
        )
        folderDao.insert(mobileFolder)
    }
}