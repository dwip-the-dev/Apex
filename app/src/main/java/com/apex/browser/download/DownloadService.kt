package com.apex.browser.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.apex.browser.R
import com.apex.browser.data.local.DownloadStatus
import timber.log.Timber
import java.io.File

class DownloadService : Service() {

    companion object {
        const val CHANNEL_ID = "apex_downloads"
        const val ACTION_START = "com.apex.browser.download.START"
        const val ACTION_PAUSE = "com.apex.browser.download.PAUSE"
        const val ACTION_CANCEL = "com.apex.browser.download.CANCEL"
        const val ACTION_OPEN = "com.apex.browser.download.OPEN"
        const val EXTRA_DOWNLOAD_ID = "download_id"
        const val EXTRA_URL = "url"
        const val EXTRA_FILENAME = "filename"
        const val EXTRA_FILEPATH = "filepath"
        const val EXTRA_MIME_TYPE = "mime_type"
    }

    private var notificationManager: NotificationManager? = null
    private var downloadManager: DownloadManager? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val downloadId = intent?.getLongExtra(EXTRA_DOWNLOAD_ID, -1) ?: -1

        when (action) {
            ACTION_START -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
                val filename = intent.getStringExtra(EXTRA_FILENAME) ?: "download"
                val mimeType = intent.getStringExtra(EXTRA_MIME_TYPE)
                val referrer = intent.getStringExtra("referrer")
                val userAgent = intent.getStringExtra("user_agent")
                val isPrivate = intent.getBooleanExtra("is_private", false)
                val cookies = intent.getStringExtra("cookies")

                downloadManager?.startDownload(
                    url = url,
                    suggestedFilename = filename,
                    mimeType = mimeType,
                    referrer = referrer,
                    userAgent = userAgent,
                    isPrivate = isPrivate,
                    cookies = cookies
                ) { id ->
                    showDownloadNotification(id, filename, 0f)
                }
            }
            ACTION_PAUSE -> {
                downloadManager?.pauseDownload(downloadId)
            }
            ACTION_CANCEL -> {
                downloadManager?.cancelDownload(downloadId)
                cancelNotification(downloadId)
            }
            ACTION_OPEN -> {
                val filepath = intent.getStringExtra(EXTRA_FILEPATH) ?: return START_NOT_STICKY
                val mimeType = intent.getStringExtra(EXTRA_MIME_TYPE)
                openFile(filepath, mimeType)
                cancelNotification(downloadId)
            }
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Download progress notifications"
                setShowBadge(false)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    fun showDownloadNotification(downloadId: Long, filename: String, progress: Float) {
        val progressPercent = (progress * 100).toInt()

        val pauseIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_PAUSE
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        val pausePendingIntent = PendingIntent.getService(
            this, downloadId.toInt(), pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        val cancelPendingIntent = PendingIntent.getService(
            this, downloadId.toInt() + 10000, cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(filename)
            .setContentText("Downloading... $progressPercent%")
            .setSmallIcon(R.drawable.ic_download)
            .setProgress(100, progressPercent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_pause, "Pause", pausePendingIntent)
            .addAction(R.drawable.ic_cancel, "Cancel", cancelPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()

        startForeground(NOTIFICATION_ID_BASE + downloadId.toInt(), notification)
    }

    fun updateDownloadNotification(downloadId: Long, filename: String, progress: Float, currentBytes: Long, totalBytes: Long) {
        val progressPercent = (progress * 100).toInt()
        val formattedProgress = formatBytes(currentBytes) + " / " + formatBytes(totalBytes)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(filename)
            .setContentText(formattedProgress)
            .setSmallIcon(R.drawable.ic_download)
            .setProgress(100, progressPercent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        notificationManager?.notify(NOTIFICATION_ID_BASE + downloadId.toInt(), notification)
    }

    fun showDownloadCompleteNotification(downloadId: Long, filename: String, filepath: String, mimeType: String?) {
        val openIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_OPEN
            putExtra(EXTRA_FILEPATH, filepath)
            putExtra(EXTRA_MIME_TYPE, mimeType)
        }
        val openPendingIntent = PendingIntent.getService(
            this, downloadId.toInt() + 20000, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(filename)
            .setContentText("Download complete")
            .setSmallIcon(R.drawable.ic_download_complete)
            .setProgress(0, 0, false)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .addAction(R.drawable.ic_open, "Open", openPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()

        notificationManager?.notify(NOTIFICATION_ID_BASE + downloadId.toInt(), notification)
        stopForeground(false)
    }

    fun showDownloadFailedNotification(downloadId: Long, filename: String, error: String) {
        val retryIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_START
            // Would need to pass original download parameters
        }
        val retryPendingIntent = PendingIntent.getService(
            this, downloadId.toInt() + 30000, retryIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(filename)
            .setContentText("Failed: $error")
            .setSmallIcon(R.drawable.ic_download_failed)
            .setProgress(0, 0, false)
            .setOngoing(false)
            .setAutoCancel(true)
            .addAction(R.drawable.ic_retry, "Retry", retryPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .build()

        notificationManager?.notify(NOTIFICATION_ID_BASE + downloadId.toInt(), notification)
        stopForeground(false)
    }

    fun cancelNotification(downloadId: Long) {
        notificationManager?.cancel(NOTIFICATION_ID_BASE + downloadId.toInt())
        stopForeground(false)
    }

    private fun openFile(filepath: String, mimeType: String?) {
        val file = File(filepath)
        if (!file.exists()) {
            Timber.w("File not found: $filepath")
            return
        }

        val uri = FileProvider.getUriForFile(
            this,
            "${packageName}.fileprovider",
            file
        )

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType ?: "*/*")
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            addCategory(Intent.CATEGORY_DEFAULT)
        }

        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Timber.e(e, "Failed to open file: $filepath")
        }
    }

    private fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
            bytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format("%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }
}