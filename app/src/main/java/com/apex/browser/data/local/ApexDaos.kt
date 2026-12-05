package com.apex.browser.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.util.List

// Bookmark DAOs
@Dao
interface BookmarkDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(bookmarks: List<BookmarkEntity>): List<Long>

    @Update
    suspend fun update(bookmark: BookmarkEntity): Int

    @Delete
    suspend fun delete(bookmark: BookmarkEntity): Int

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM bookmarks WHERE id = :id")
    suspend fun getById(id: Long): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE folderId = :folderId ORDER BY position ASC")
    fun getByFolder(folderId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :url")
    suspend fun getByUrl(url: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun getAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE isFavorite = 1 ORDER BY position ASC")
    fun getFavorites(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE title LIKE :query OR url LIKE :query ORDER BY visitCount DESC, createdAt DESC LIMIT 50")
    fun search(query: String): Flow<List<BookmarkEntity>>

    @Query("UPDATE bookmarks SET position = :position, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updatePosition(id: Long, position: Int, updatedAt: Long): Int

    @Query("UPDATE bookmarks SET folderId = :folderId, position = :position, updatedAt = :updatedAt WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?, position: Int, updatedAt: Long): Int

    @Query("DELETE FROM bookmarks WHERE folderId = :folderId")
    suspend fun deleteByFolder(folderId: Long): Int

    @RawQuery(observedEntities = [BookmarkEntity::class])
    fun getAllRaw(query: androidx.room.rawdata.RawQuery): Flow<List<BookmarkEntity>>
}

@Dao
interface BookmarkFolderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: BookmarkFolderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(folders: List<BookmarkFolderEntity>): List<Long>

    @Update
    suspend fun update(folder: BookmarkFolderEntity): Int

    @Delete
    suspend fun delete(folder: BookmarkFolderEntity): Int

    @Query("DELETE FROM bookmark_folders WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM bookmark_folders WHERE id = :id")
    suspend fun getById(id: Long): BookmarkFolderEntity?

    @Query("SELECT * FROM bookmark_folders WHERE parentId = :parentId ORDER BY position ASC")
    fun getByParent(parentId: Long?): Flow<List<BookmarkFolderEntity>>

    @Query("SELECT * FROM bookmark_folders ORDER BY position ASC")
    fun getAll(): Flow<List<BookmarkFolderEntity>>

    @Query("UPDATE bookmark_folders SET position = :position, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updatePosition(id: Long, position: Int, updatedAt: Long): Int

    @Query("UPDATE bookmark_folders SET parentId = :parentId, position = :position, updatedAt = :updatedAt WHERE id = :id")
    suspend fun moveFolder(id: Long, parentId: Long?, position: Int, updatedAt: Long): Int

    @Query("DELETE FROM bookmark_folders WHERE parentId = :parentId")
    suspend fun deleteByParent(parentId: Long): Int
}

// History DAO
@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(history: HistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(histories: List<HistoryEntity>): List<Long>

    @Update
    suspend fun update(history: HistoryEntity): Int

    @Delete
    suspend fun delete(history: HistoryEntity): Int

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM history WHERE isPrivate = 0")
    suspend fun clearHistory(): Int

    @Query("DELETE FROM history WHERE visitTime < :beforeTime AND isPrivate = 0")
    suspend fun clearHistoryBefore(beforeTime: Long): Int

    @Query("SELECT * FROM history WHERE isPrivate = 0 ORDER BY visitTime DESC LIMIT :limit OFFSET :offset")
    fun getHistory(limit: Int, offset: Int): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE isPrivate = 0 AND (title LIKE :query OR url LIKE :query) ORDER BY visitTime DESC LIMIT 100")
    fun search(query: String): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE url = :url AND isPrivate = 0 ORDER BY visitTime DESC LIMIT 1")
    suspend fun getLastVisit(url: String): HistoryEntity?

    @Query("SELECT * FROM history WHERE domain = :domain AND isPrivate = 0 ORDER BY visitTime DESC LIMIT 20")
    fun getByDomain(domain: String): Flow<List<HistoryEntity>>

    @Query("SELECT COUNT(*) FROM history WHERE isPrivate = 0")
    suspend fun getCount(): Int

    @Query("SELECT * FROM history WHERE visitTime >= :startOfDay AND visitTime < :endOfDay AND isPrivate = 0 ORDER BY visitTime DESC")
    fun getByDay(startOfDay: Long, endOfDay: Long): Flow<List<HistoryEntity>>

    @Query("SELECT DISTINCT date(visitTime/1000, 'unixepoch') as day FROM history WHERE isPrivate = 0 ORDER BY day DESC")
    suspend fun getHistoryDays(): List<String>
}

// Download DAO
@Dao
interface DownloadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(download: DownloadEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(downloads: List<DownloadEntity>): List<Long>

    @Update
    suspend fun update(download: DownloadEntity): Int

    @Delete
    suspend fun delete(download: DownloadEntity): Int

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM downloads WHERE status IN (3, 4, 5)") // COMPLETED, FAILED, CANCELLED
    suspend fun clearCompleted(): Int

    @Query("SELECT * FROM downloads ORDER BY startTime DESC")
    fun getAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status IN (0, 1, 2) ORDER BY startTime DESC") // PENDING, DOWNLOADING, PAUSED
    fun getActive(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE url = :url ORDER BY startTime DESC LIMIT 1")
    suspend fun getLatestByUrl(url: String): DownloadEntity?

    @Query("UPDATE downloads SET currentBytes = :currentBytes, status = :status WHERE id = :id")
    suspend fun updateProgress(id: Long, currentBytes: Long, status: Int): Int

    @Query("UPDATE downloads SET destinationPath = :path, mimeType = :mime, totalBytes = :total, status = 3, endTime = :endTime WHERE id = :id")
    suspend fun markComplete(id: Long, path: String, mime: String?, total: Long, endTime: Long): Int

    @Query("UPDATE downloads SET status = 4, errorMessage = :error, endTime = :endTime WHERE id = :id")
    suspend fun markFailed(id: Long, error: String, endTime: Long): Int

    @Query("UPDATE downloads SET status = 2 WHERE id = :id") // PAUSED
    suspend fun markPaused(id: Long): Int

    @Query("UPDATE downloads SET status = 1 WHERE id = :id") // DOWNLOADING
    suspend fun markResumed(id: Long): Int

    @Query("UPDATE downloads SET status = 5 WHERE id = :id") // CANCELLED
    suspend fun markCancelled(id: Long): Int
}

// Tab DAO
@Dao
interface TabDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(tab: TabEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tabs: List<TabEntity>): List<Long>

    @Update
    suspend fun update(tab: TabEntity): Int

    @Delete
    suspend fun delete(tab: TabEntity): Int

    @Query("DELETE FROM tabs WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM tabs WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: String): Int

    @Query("SELECT * FROM tabs WHERE sessionId = :sessionId ORDER BY position ASC")
    fun getBySession(sessionId: String): Flow<List<TabEntity>>

    @Query("SELECT * FROM tabs WHERE id = :id")
    suspend fun getById(id: Long): TabEntity?

    @Query("SELECT * FROM tabs WHERE sessionId = :sessionId AND isActive = 1 LIMIT 1")
    suspend fun getActiveTab(sessionId: String): TabEntity?

    @Query("SELECT * FROM tabs WHERE isPrivate = :isPrivate ORDER BY lastAccessed DESC LIMIT :limit")
    fun getRecentPrivate(isPrivate: Boolean, limit: Int): Flow<List<TabEntity>>

    @Query("UPDATE tabs SET isActive = 0 WHERE sessionId = :sessionId")
    suspend fun clearActive(sessionId: String): Int

    @Query("UPDATE tabs SET isActive = 1, lastAccessed = :now WHERE id = :id")
    suspend fun setActive(id: Long, now: Long): Int

    @Query("UPDATE tabs SET title = :title, url = :url, faviconUrl = :favicon, lastAccessed = :now WHERE id = :id")
    suspend fun updateTabInfo(id: Long, title: String?, url: String?, favicon: String?, now: Long): Int

    @Query("UPDATE tabs SET scrollX = :x, scrollY = :y, zoomLevel = :zoom WHERE id = :id")
    suspend fun updateScrollAndZoom(id: Long, x: Int, y: Int, zoom: Float): Int

    @Query("UPDATE tabs SET parentId = :parentId, position = :position WHERE id = :id")
    suspend fun updateGroup(id: Long, parentId: Long?, position: Int): Int

    @Query("UPDATE tabs SET isMuted = :muted WHERE id = :id")
    suspend fun setMuted(id: Long, muted: Boolean): Int

    @Query("UPDATE tabs SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean): Int
}

// Tab Session DAO
@Dao
interface TabSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: TabSessionEntity): Long

    @Update
    suspend fun update(session: TabSessionEntity): Int

    @Delete
    suspend fun delete(session: TabSessionEntity): Int

    @Query("DELETE FROM tab_sessions WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("SELECT * FROM tab_sessions WHERE id = :id")
    suspend fun getById(id: String): TabSessionEntity?

    @Query("SELECT * FROM tab_sessions ORDER BY updatedAt DESC")
    fun getAll(): Flow<List<TabSessionEntity>>

    @Query("SELECT * FROM tab_sessions WHERE isPrivate = :isPrivate ORDER BY updatedAt DESC")
    fun getByPrivacy(isPrivate: Boolean): Flow<List<TabSessionEntity>>
}

// Filter List DAO
@Dao
interface FilterListDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(list: FilterListEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(lists: List<FilterListEntity>): List<Long>

    @Update
    suspend fun update(list: FilterListEntity): Int

    @Delete
    suspend fun delete(list: FilterListEntity): Int

    @Query("SELECT * FROM filter_lists ORDER BY isBuiltIn DESC, name ASC")
    fun getAll(): Flow<List<FilterListEntity>>

    @Query("SELECT * FROM filter_lists WHERE enabled = 1 ORDER BY isBuiltIn DESC, name ASC")
    fun getEnabled(): Flow<List<FilterListEntity>>

    @Query("SELECT * FROM filter_lists WHERE id = :id")
    suspend fun getById(id: String): FilterListEntity?

    @Query("UPDATE filter_lists SET enabled = :enabled, lastUpdated = :lastUpdated, version = :version, checksum = :checksum, ruleCount = :ruleCount, errorMessage = :error WHERE id = :id")
    suspend fun updateStatus(id: String, enabled: Boolean, lastUpdated: Long, version: String?, checksum: String?, ruleCount: Int, error: String?): Int

    @Query("DELETE FROM filter_lists WHERE isBuiltIn = 0 AND id = :id")
    suspend fun deleteCustomList(id: String): Int
}

@Dao
interface FilterListMetadataDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(metadata: FilterListMetadataEntity): Long

    @Query("SELECT * FROM filter_list_metadata WHERE listId = :listId")
    suspend fun getByListId(listId: String): List<FilterListMetadataEntity>

    @Query("DELETE FROM filter_list_metadata WHERE listId = :listId")
    suspend fun deleteByListId(listId: String): Int
}

// Site Permissions DAO
@Dao
interface SitePermissionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(permission: SitePermissionEntity): Long

    @Update
    suspend fun update(permission: SitePermissionEntity): Int

    @Delete
    suspend fun delete(permission: SitePermissionEntity): Int

    @Query("SELECT * FROM site_permissions WHERE origin = :origin AND permissionType = :type")
    suspend fun getPermission(origin: String, type: String): SitePermissionEntity?

    @Query("SELECT * FROM site_permissions WHERE origin = :origin")
    fun getPermissionsForOrigin(origin: String): Flow<List<SitePermissionEntity>>

    @Query("DELETE FROM site_permissions WHERE origin = :origin AND permissionType = :type")
    suspend fun deletePermission(origin: String, type: String): Int

    @Query("DELETE FROM site_permissions WHERE origin = :origin")
    suspend fun clearOriginPermissions(origin: String): Int
}

// Site Settings DAO
@Dao
interface SiteSettingsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(settings: SiteSettingsEntity): Long

    @Update
    suspend fun update(settings: SiteSettingsEntity): Int

    @Delete
    suspend fun delete(settings: SiteSettingsEntity): Int

    @Query("SELECT * FROM site_settings WHERE origin = :origin")
    suspend fun getByOrigin(origin: String): SiteSettingsEntity?

    @Query("SELECT * FROM site_settings")
    fun getAll(): Flow<List<SiteSettingsEntity>>

    @Query("DELETE FROM site_settings WHERE origin = :origin")
    suspend fun deleteByOrigin(origin: String): Int
}

// Search Engine DAO
@Dao
interface SearchEngineDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(engine: SearchEngineEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(engines: List<SearchEngineEntity>): List<Long>

    @Update
    suspend fun update(engine: SearchEngineEntity): Int

    @Delete
    suspend fun delete(engine: SearchEngineEntity): Int

    @Query("SELECT * FROM search_engines ORDER BY isDefault DESC, position ASC, name ASC")
    fun getAll(): Flow<List<SearchEngineEntity>>

    @Query("SELECT * FROM search_engines WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefault(): SearchEngineEntity?

    @Query("SELECT * FROM search_engines WHERE keyword = :keyword LIMIT 1")
    suspend fun getByKeyword(keyword: String): SearchEngineEntity?

    @Query("SELECT * FROM search_engines WHERE id = :id")
    suspend fun getById(id: Long): SearchEngineEntity?

    @Query("UPDATE search_engines SET isDefault = 0 WHERE isDefault = 1")
    suspend fun clearDefault(): Int
}

// Reading List DAO
@Dao
interface ReadingListDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ReadingListEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ReadingListEntity>): List<Long>

    @Update
    suspend fun update(item: ReadingListEntity): Int

    @Delete
    suspend fun delete(item: ReadingListEntity): Int

    @Query("DELETE FROM reading_list WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM reading_list WHERE isArchived = 0 ORDER BY addedAt DESC")
    fun getUnread(): Flow<List<ReadingListEntity>>

    @Query("SELECT * FROM reading_list WHERE isArchived = 1 ORDER BY addedAt DESC")
    fun getArchived(): Flow<List<ReadingListEntity>>

    @Query("SELECT * FROM reading_list WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): ReadingListEntity?

    @Query("SELECT * FROM reading_list ORDER BY addedAt DESC")
    fun getAll(): Flow<List<ReadingListEntity>>

    @Query("UPDATE reading_list SET isRead = :read, updatedAt = :now WHERE id = :id")
    suspend fun setRead(id: Long, read: Boolean, now: Long): Int

    @Query("UPDATE reading_list SET isArchived = :archived, updatedAt = :now WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean, now: Long): Int
}