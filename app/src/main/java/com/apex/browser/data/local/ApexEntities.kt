package com.apex.browser.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index
import kotlinx.serialization.Serializable
import java.util.concurrent.TimeUnit

@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["folderId"]),
        Index(value = ["url"]),
        Index(value = ["createdAt"])
    ]
)
@Serializable
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val folderId: Long? = null,
    val position: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false
) {
    companion object {
        const val ROOT_FOLDER_ID = -1L
    }
}

@Entity(
    tableName = "bookmark_folders",
    indices = [Index(value = ["parentId"]), Index(value = ["position"])]
)
@Serializable
data class BookmarkFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val parentId: Long? = null,
    val position: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val ROOT_FOLDER_ID = -1L
    }
}

@Entity(
    tableName = "history",
    indices = [
        Index(value = ["url"]),
        Index(value = ["visitTime"]),
        Index(value = ["domain"])
    ]
)
@Serializable
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String?,
    val url: String,
    val domain: String,
    val visitTime: Long = System.currentTimeMillis(),
    val visitCount: Int = 1,
    val isPrivate: Boolean = false,
    val faviconUrl: String? = null
)

@Entity(
    tableName = "downloads",
    indices = [
        Index(value = ["status"]),
        Index(value = ["startTime"]),
        Index(value = ["url"])
    ]
)
@Serializable
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val suggestedFilename: String,
    val destinationPath: String?,
    val mimeType: String?,
    val totalBytes: Long = -1,
    val currentBytes: Long = 0,
    val status: Int = DownloadStatus.PENDING,
    val startTime: Long = System.currentTimeMillis(),
    val endTime: Long = 0,
    val errorMessage: String? = null,
    val referrer: String? = null,
    val userAgent: String? = null,
    val isPrivate: Boolean = false,
    val etag: String? = null,
    val lastModified: String? = null
) {
    fun getProgress(): Float {
        return if (totalBytes > 0) currentBytes.toFloat() / totalBytes else 0f
    }

    fun isComplete(): Boolean = status == DownloadStatus.COMPLETED
    fun isActive(): Boolean = status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PENDING
    fun isPaused(): Boolean = status == DownloadStatus.PAUSED
    fun hasError(): Boolean = status == DownloadStatus.FAILED
}

object DownloadStatus {
    const val PENDING = 0
    const val DOWNLOADING = 1
    const val PAUSED = 2
    const val COMPLETED = 3
    const val FAILED = 4
    const val CANCELLED = 5
}

@Entity(
    tableName = "tabs",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["parentId"]),
        Index(value = ["position"]),
        Index(value = ["isPrivate"])
    ]
)
@Serializable
data class TabEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val title: String?,
    val url: String?,
    val faviconUrl: String? = null,
    val position: Int = 0,
    val parentId: Long? = null,
    val isPrivate: Boolean = false,
    val isActive: Boolean = false,
    val isPinned: Boolean = false,
    val isMuted: Boolean = false,
    val lastAccessed: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val scrollX: Int = 0,
    val scrollY: Int = 0,
    val zoomLevel: Float = 1.0f,
    val userAgent: String? = null
)

@Entity(
    tableName = "tab_sessions",
    indices = [Index(value = ["createdAt"])]
)
@Serializable
data class TabSessionEntity(
    @PrimaryKey val id: String,
    val name: String?,
    val isPrivate: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val tabCount: Int = 0
)

@Entity(
    tableName = "filter_lists",
    indices = [Index(value = ["enabled"]), Index(value = ["lastUpdated"])]
)
@Serializable
data class FilterListEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val description: String?,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val lastUpdated: Long = 0,
    val version: String? = null,
    val checksum: String? = null,
    val ruleCount: Int = 0,
    val downloadSize: Long = 0,
    val errorMessage: String? = null
)

@Entity(
    tableName = "filter_list_metadata",
    indices = [Index(value = ["listId"])]
)
@Serializable
data class FilterListMetadataEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listId: String,
    val key: String,
    val value: String
)

@Entity(
    tableName = "site_permissions",
    indices = [
        Index(value = ["origin"]),
        Index(value = ["permissionType"])
    ]
)
@Serializable
data class SitePermissionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val origin: String,
    val permissionType: String,
    val status: Int = PermissionStatus.ASK,
    val grantedAt: Long = 0,
    val expiresAt: Long = 0
) {
    companion object {
        const val TYPE_CAMERA = "camera"
        const val TYPE_MICROPHONE = "microphone"
        const val TYPE_LOCATION = "location"
        const val TYPE_NOTIFICATIONS = "notifications"
        const val TYPE_CLIPBOARD = "clipboard"
        const val TYPE_POPUPS = "popups"
        const val TYPE_AUTOPLAY = "autoplay"
        const val TYPE_MIDI_SYSEX = "midi_sysex"
        const val TYPE_USB = "usb"
        const val TYPE_HID = "hid"
        const val TYPE_SERIAL = "serial"
        const val TYPE_BLUETOOTH = "bluetooth"
        const val TYPE_NFC = "nfc"
        const val TYPE_IDLE_DETECTION = "idle_detection"
        const val TYPE_WINDOW_MANAGEMENT = "window_management"
        const val TYPE_LOCAL_FONTS = "local_fonts"
        const val TYPE_DISPLAY_CAPTURE = "display_capture"
    }
}

object PermissionStatus {
    const val GRANTED = 0
    const val DENIED = 1
    const val ASK = 2
}

@Entity(
    tableName = "site_settings",
    indices = [Index(value = ["origin"], unique = true)]
)
@Serializable
data class SiteSettingsEntity(
    @PrimaryKey val origin: String,
    val shieldsMode: Int = -1, // -1 = use global
    val trackerProtection: Boolean = true,
    val cookieProtection: Boolean = true,
    val fingerprintingProtection: Boolean = true,
    val httpsOnly: Boolean = false,
    val javaScriptEnabled: Boolean = true,
    val popupsAllowed: Boolean = false,
    val autoplayAllowed: Boolean = false,
    val desktopSiteRequested: Boolean = false,
    val readerModeAvailable: Boolean = false,
    val zoomLevel: Float = 1.0f,
    val lastVisited: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "search_engines",
    indices = [Index(value = ["isDefault"]), Index(value = ["keyword"])]
)
@Serializable
data class SearchEngineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val keyword: String, // Short keyword for address bar (e.g., "g", "ddg", "b")
    val searchUrl: String, // URL with %s placeholder
    val suggestUrl: String? = null,
    val iconUrl: String? = null,
    val isDefault: Boolean = false,
    val isBuiltIn: Boolean = false,
    val position: Int = 0,
    val encoding: String = "UTF-8",
    val method: String = "GET"
)

@Entity(
    tableName = "reading_list",
    indices = [Index(value = ["addedAt"]), Index(value = ["url"], unique = true)]
)
@Serializable
data class ReadingListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val excerpt: String?,
    val faviconUrl: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val isArchived: Boolean = false
)