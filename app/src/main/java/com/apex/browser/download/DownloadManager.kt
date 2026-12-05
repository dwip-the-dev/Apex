package com.apex.browser.download

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.OnLifecycleEvent
import com.apex.browser.data.local.ApexDatabase
import com.apex.browser.data.local.DownloadEntity
import com.apex.browser.data.local.DownloadStatus
import com.apex.browser.util.AppExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.buffer
import okio.sink
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class DownloadManager(
    private val context: Context,
    private val database: ApexDatabase,
    private val appExecutors: AppExecutors
) : LifecycleObserver {

    private val activeDownloads = ConcurrentHashMap<Long, DownloadTask>()
    private val okHttpClient = OkHttpClient.Builder()
        .addNetworkInterceptor(DownloadProgressInterceptor())
        .build()
    private val scope = CoroutineScope(Dispatchers.IO)
    private var notificationManager: DownloadNotificationManager? = null

    init {
        // Initialize notification manager
        notificationManager = DownloadNotificationManager(context)
    }

    // Start a new download
    fun startDownload(
        url: String,
        suggestedFilename: String,
        mimeType: String? = null,
        referrer: String? = null,
        userAgent: String? = null,
        isPrivate: Boolean = false,
        cookies: String? = null,
        callback: (Long) -> Unit
    ) {
        appExecutors.getIoExecutor().execute {
            try {
                // Determine download destination
                val destination = determineDestination(suggestedFilename, mimeType)

                // Create database entry
                val entity = DownloadEntity(
                    url = url,
                    suggestedFilename = suggestedFilename,
                    destinationPath = destination.absolutePath,
                    mimeType = mimeType,
                    referrer = referrer,
                    userAgent = userAgent,
                    isPrivate = isPrivate,
                    status = DownloadStatus.PENDING
                )

                val downloadId = database.downloadDao().insert(entity)

                // Start download task
                val task = DownloadTask(
                    downloadId = downloadId,
                    url = url,
                    destination = destination,
                    entity = entity,
                    database = database,
                    okHttpClient = okHttpClient,
                    notificationManager = notificationManager,
                    onComplete = { success, error ->
                        activeDownloads.remove(downloadId)
                        if (!success) {
                            Timber.w("Download $downloadId failed: $error")
                        }
                    }
                )

                activeDownloads[downloadId] = task
                scope.launch { task.execute() }

                callback(downloadId)
            } catch (e: Exception) {
                Timber.e(e, "Failed to start download")
                callback(-1)
            }
        }
    }

    // Pause a download
    fun pauseDownload(downloadId: Long) {
        activeDownloads[downloadId]?.pause()
    }

    // Resume a download
    fun resumeDownload(downloadId: Long) {
        val task = activeDownloads[downloadId]
        if (task != null && task.isPaused) {
            scope.launch { task.execute() }
        }
    }

    // Cancel a download
    fun cancelDownload(downloadId: Long) {
        activeDownloads.remove(downloadId)?.cancel()
    }

    // Retry a failed download
    fun retryDownload(downloadId: Long) {
        appExecutors.getIoExecutor().execute {
            val entity = database.downloadDao().getById(downloadId) ?: return@execute
            if (entity.hasError() || entity.isCancelled()) {
                val newEntity = entity.copy(
                    status = DownloadStatus.PENDING,
                    currentBytes = 0,
                    errorMessage = null,
                    endTime = 0
                )
                database.downloadDao().update(newEntity)
                startDownload(
                    url = entity.url,
                    suggestedFilename = entity.suggestedFilename,
                    mimeType = entity.mimeType,
                    referrer = entity.referrer,
                    userAgent = entity.userAgent,
                    isPrivate = entity.isPrivate
                ) { _ -> }
            }
        }
    }

    // Delete a download record
    fun deleteDownload(downloadId: Long) {
        cancelDownload(downloadId)
        appExecutors.getIoExecutor().execute {
            database.downloadDao().deleteById(downloadId)
            // Also delete file if exists
            val entity = database.downloadDao().getById(downloadId)
            entity?.destinationPath?.let { File(it).delete() }
        }
    }

    // Get active downloads
    fun getActiveDownloads(): List<DownloadTask> {
        return activeDownloads.values.toList()
    }

    // Check if a download is active
    fun isDownloading(url: String): Boolean {
        return activeDownloads.values.any { it.url == url && it.isActive }
    }

    // Determine download destination
    private fun determineDestination(filename: String, mimeType: String?): File {
        val downloadsDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        } else {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }

        downloadsDir?.mkdirs()

        var file = File(downloadsDir, filename)
        var counter = 1
        val nameWithoutExt = filename.substringBeforeLast(".")
        val ext = filename.substringAfterLast(".").takeIf { it != filename } ?: ""

        while (file.exists()) {
            val newName = if (ext.isNotEmpty()) {
                "$nameWithoutExt ($counter).$ext"
            } else {
                "$nameWithoutExt ($counter)"
            }
            file = File(downloadsDir, newName)
            counter++
        }

        return file
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    fun onDestroy() {
        // Cancel all active downloads
        activeDownloads.values.forEach { it.cancel() }
        activeDownloads.clear()
        okHttpClient.dispatcher().executorService?.shutdown()
        scope.cancel()
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_TRIM_MEMORY)
    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            // Could pause non-critical downloads
        }
    }
}

// Download Task
class DownloadTask(
    val downloadId: Long,
    val url: String,
    val destination: File,
    var entity: DownloadEntity,
    private val database: ApexDatabase,
    private val okHttpClient: OkHttpClient,
    private val notificationManager: DownloadNotificationManager?,
    private val onComplete: (Boolean, String?) -> Unit
) {

    private var response: Response? = null
    private val cancelled = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)

    val isActive: Boolean get() = response != null && !cancelled.get() && !paused.get()
    val isPaused: Boolean get() = paused.get()
    val isCancelled: Boolean get() = cancelled.get()

    suspend fun execute() {
        try {
            // Update status to downloading
            updateStatus(DownloadStatus.DOWNLOADING)

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", entity.userAgent ?: "Apex Browser")
                .apply { entity.referrer?.let { header("Referer", it) } }
                .apply { entity.etag?.let { header("If-None-Match", it) } }
                .apply { entity.lastModified?.let { header("If-Modified-Since", it) } }
                .build()

            response = okHttpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }

            val body = response.body ?: throw IOException("No response body")
            val totalBytes = body.contentLength()
            if (totalBytes > 0) {
                entity = entity.copy(totalBytes = totalBytes)
                database.downloadDao().update(entity)
            }

            val sink = destination.sink()
            val bufferedSink = sink.buffer()
            var currentBytes = 0L

            body.source().readAll(bufferedSink)
            currentBytes = bufferedSink.buffer().size

            bufferedSink.close()

            // Verify download
            if (totalBytes > 0 && currentBytes != totalBytes) {
                throw IOException("Incomplete download: $currentBytes / $totalBytes")
            }

            // Update entity with final info
            val mimeType = response.headers["Content-Type"] ?: entity.mimeType
            val etag = response.headers["ETag"]
            val lastModified = response.headers["Last-Modified"]

            entity = entity.copy(
                currentBytes = currentBytes,
                totalBytes = if (totalBytes > 0) totalBytes else currentBytes,
                mimeType = mimeType,
                etag = etag,
                lastModified = lastModified,
                status = DownloadStatus.COMPLETED,
                endTime = System.currentTimeMillis()
            )

            database.downloadDao().update(entity)

            notificationManager?.onDownloadComplete(downloadId, destination.absolutePath)
            onComplete(true, null)

        } catch (e: Exception) {
            if (!cancelled.get()) {
                entity = entity.copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = e.message,
                    endTime = System.currentTimeMillis()
                )
                database.downloadDao().update(entity)

                notificationManager?.onDownloadFailed(downloadId, e.message ?: "Unknown error")
                onComplete(false, e.message)
            }
        }
    }

    fun pause() {
        paused.set(true)
        response?.close()
        updateStatus(DownloadStatus.PAUSED)
        notificationManager?.onDownloadPaused(downloadId)
    }

    fun cancel() {
        cancelled.set(true)
        paused.set(true)
        response?.close()

        // Delete partial file
        if (destination.exists()) {
            destination.delete()
        }

        updateStatus(DownloadStatus.CANCELLED)
        notificationManager?.onDownloadCancelled(downloadId)
    }

    private fun updateStatus(status: Int) {
        entity = entity.copy(status = status)
        database.downloadDao().update(entity)
    }
}

// Progress Interceptor for OkHttp
class DownloadProgressInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        return response.newBuilder()
            .body(ProgressResponseBody(response.body!!))
            .build()
    }
}

class ProgressResponseBody(private val responseBody: ResponseBody) : ResponseBody() {
    override fun contentType() = responseBody.contentType()
    override fun contentLength() = responseBody.contentLength()

    override fun source() = responseBody.source()
}

// Notification Manager for downloads
class DownloadNotificationManager(private val context: Context) {
    private val NOTIFICATION_ID_BASE = 10000

    fun onDownloadStart(downloadId: Long, filename: String) {
        // Show notification with progress
    }

    fun onDownloadProgress(downloadId: Long, progress: Float, currentBytes: Long, totalBytes: Long) {
        // Update notification progress
    }

    fun onDownloadComplete(downloadId: Long, filePath: String) {
        // Show completion notification with open action
    }

    fun onDownloadFailed(downloadId: Long, error: String) {
        // Show failure notification with retry action
    }

    fun onDownloadPaused(downloadId: Long) {
        // Update notification to show paused state
    }

    fun onDownloadCancelled(downloadId: Long) {
        // Cancel notification
    }
}