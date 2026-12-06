package com.apex.browser.download

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import com.apex.browser.data.DownloadEntry
import com.apex.browser.data.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Thin wrapper around Android's DownloadManager. GeckoView hands downloads to
 * the platform, which keeps them working even if the app is backgrounded.
 */
class ApexDownloadManager(
    private val context: Context,
    private val prefs: PreferencesRepository
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    fun enqueue(url: String, suggestedName: String?, mimeType: String?) {
        if (!url.startsWith("http", ignoreCase = true)) return
        val fileName = sanitizeName(
            suggestedName?.takeIf { it.isNotBlank() } ?: guessFileName(url)
        )
        try {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(fileName)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

            if (!mimeType.isNullOrBlank()) {
                request.setMimeType(mimeType)
            }

            val systemId = manager.enqueue(request)
            val entry = DownloadEntry(
                id = System.currentTimeMillis(),
                systemId = systemId,
                fileName = fileName,
                url = url
            )
            scope.launch { prefs.addDownload(entry) }
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to enqueue download", t)
        }
    }

    fun open(entry: DownloadEntry) {
        runCatching { manager.openDownloadedFile(entry.systemId) }
            .onFailure { Log.w(TAG, "Unable to open download", it) }
    }

    fun remove(entry: DownloadEntry) {
        runCatching { manager.remove(entry.systemId) }
        scope.launch { prefs.removeDownload(entry.id) }
    }

    private fun guessFileName(url: String): String {
        val segment = Uri.parse(url).lastPathSegment
            ?.substringBefore('?')
            ?.substringBefore('#')
        return if (segment.isNullOrBlank()) "download" else segment
    }

    private fun sanitizeName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120).ifBlank { "download" }
    }

    companion object {
        private const val TAG = "ApexDownloadManager"
    }
}
