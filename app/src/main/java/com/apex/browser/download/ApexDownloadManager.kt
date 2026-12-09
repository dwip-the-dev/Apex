package com.apex.browser.download

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.apex.browser.MainActivity
import com.apex.browser.R
import com.apex.browser.data.DownloadEntry
import com.apex.browser.data.PreferencesRepository
import com.apex.browser.tor.TorConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Downloads through Android's DownloadManager, but shows Apex's own
 * notification with live progress, speed and remaining time.
 *
 * DownloadManager still does the transfer (so it keeps working in the
 * background), while this class polls its query API once a second for active
 * downloads, publishes [liveDownloads] for the in-app downloads screen, and
 * updates one ongoing notification per download.
 */
class ApexDownloadManager(
    private val context: Context,
    private val prefs: PreferencesRepository
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Persisted download writes go through a single-threaded scope so their
    // execution order matches launch order. On the multi-threaded IO scope a
    // terminal updateDownload() launched just before a removeDownload() could
    // run after it and resurrect the removed row (updateDownload inserts when
    // the id is absent).
    private val prefsScope = CoroutineScope(
        SupervisorJob() + Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    )
    private val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val notifications = NotificationManagerCompat.from(context)
    // Seed above every persisted id as well as the wall clock: clock skew or
    // a burst of downloads in a previous process could otherwise leave
    // restored ids at or above a fresh manager's first id, colliding with
    // (and overwriting) a restored active download.
    private val nextEntryId = AtomicLong(
        maxOf(
            System.currentTimeMillis(),
            prefs.downloads.value.maxOfOrNull { it.id } ?: 0L
        )
    )

    private val activeLock = Any()
    private val activeDownloads = mutableMapOf<Long, DownloadEntry>()
    private val lastPollById = mutableMapOf<Long, Pair<Long, Long>>()
    private val missingPollsById = mutableMapOf<Long, Int>()
    private val streamJobs = mutableMapOf<Long, Job>()
    private val streamInputs = mutableMapOf<Long, InputStream>()
    private val streamCancelledIds = mutableSetOf<Long>()
    // Ids whose terminal status (completed/failed/cancelled/removed) has been
    // claimed this process. The first claimer wins; later finish/poll/cancel/
    // remove attempts must not overwrite its persisted status or notification.
    // Entries are never removed: ids are monotonic (see nextEntryId seeding),
    // so a claimed id can never be reused by a later download.
    private val terminalIds = mutableSetOf<Long>()

    private val _liveDownloads = MutableStateFlow<List<DownloadEntry>>(emptyList())
    val liveDownloads: StateFlow<List<DownloadEntry>> = _liveDownloads.asStateFlow()

    init {
        createNotificationChannel()
        scope.launch {
            restoreActiveDownloads()
            while (isActive) {
                pollActiveDownloads()
                val hasActive = synchronized(activeLock) { activeDownloads.isNotEmpty() }
                delay(if (hasActive) POLL_INTERVAL_MS else IDLE_POLL_INTERVAL_MS)
            }
        }
    }

    fun enqueue(
        url: String,
        suggestedName: String?,
        mimeType: String?,
        referer: String? = null
    ): DownloadEntry? {
        // M12: exact scheme check (a bare startsWith("http") also accepts
        // "http:evil"-style junk). Non-stream downloads go through
        // DownloadManager outside Gecko/Tor, so .onion fails closed here too.
        val scheme = runCatching { Uri.parse(url).scheme }.getOrNull()?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        if (TorConfig.isOnionUrl(url)) return null
        // Defense in depth: DownloadManager fetches outside GeckoView, so it
        // bypasses the Tor proxy entirely. Callers gate on Tor routing being
        // applied; refuse here whenever Tor is selected as well, so a toggle
        // flipped after the caller checked (restart pending) can never turn
        // this fallback into a direct-IP leak. Streamed downloads through
        // Gecko (enqueueStream) are unaffected.
        if (prefs.settings.value.torEnabled) {
            Log.w(TAG, "Refusing DownloadManager fallback while Tor is on")
            return null
        }
        val fileName = uniqueDownloadFileName(
            sanitizeName(
                suggestedName?.takeIf { it.isNotBlank() } ?: guessFileName(url)
            )
        )
        return try {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(fileName)
                // Apex posts its own progress notification; hide the system's.
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_HIDDEN)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                .addRequestHeader("User-Agent", USER_AGENT)
            if (!referer.isNullOrBlank()) {
                request.addRequestHeader("Referer", referer)
            }

            if (!mimeType.isNullOrBlank()) {
                request.setMimeType(mimeType)
            }

            val systemId = manager.enqueue(request)
            val entry = DownloadEntry(
                id = nextEntryId.incrementAndGet(),
                systemId = systemId,
                fileName = fileName,
                url = url,
                status = STATUS_QUEUED,
                mimeType = mimeType,
                referer = referer
            )
            synchronized(activeLock) { activeDownloads[entry.id] = entry }
            publishLiveDownloads()
            prefsScope.launch { prefs.addDownload(entry) }
            notifyProgress(entry)
            entry
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to enqueue download", t)
            null
        }
    }

    /**
     * Streams a response body GeckoView already fetched for this page.
     *
     * This is the correct path for in-page downloads: the request already
     * carries the page's cookies, headers and any one-time signed URL, all
     * of which a fresh DownloadManager request lacks — which is why those
     * downloads used to burst for a second and then die. The bytes are
     * copied straight into Downloads with the same live progress UI.
     */
    fun enqueueStream(
        url: String,
        suggestedName: String?,
        mimeType: String?,
        totalBytes: Long,
        input: InputStream,
        referer: String? = null
    ): DownloadEntry? {
        val scheme = runCatching { Uri.parse(url).scheme }.getOrNull()?.lowercase()
        if (scheme != "http" && scheme != "https") {
            runCatching { input.close() }
            return null
        }
        val entry = DownloadEntry(
            id = nextEntryId.incrementAndGet(),
            systemId = -1L,
            fileName = sanitizeName(
                suggestedName?.takeIf { it.isNotBlank() } ?: guessFileName(url)
            ),
            url = url,
            status = STATUS_DOWNLOADING,
            totalBytes = totalBytes,
            mimeType = mimeType,
            referer = referer
        )
        // M10: register the Job before it can run (LAZY start) — registering
        // after launch raced a fast finish/cancel against the map write.
        val job = scope.launch(start = CoroutineStart.LAZY) { streamToDownloads(entry, input) }
        synchronized(activeLock) {
            activeDownloads[entry.id] = entry
            streamInputs[entry.id] = input
            streamJobs[entry.id] = job
        }
        publishLiveDownloads()
        prefsScope.launch { prefs.addDownload(entry) }
        notifyProgress(entry)
        job.start()
        return entry
    }

    private suspend fun streamToDownloads(entry: DownloadEntry, input: InputStream) {
        var uri: Uri? = null
        var file: File? = null
        var localUri: String? = null
        var downloaded = 0L
        var lastSampleTime = System.currentTimeMillis()
        var lastSampleBytes = 0L
        var speed = 0L
        var current = entry
        try {
            val output: OutputStream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, entry.fileName)
                    put(MediaStore.Downloads.MIME_TYPE, entry.mimeType ?: "application/octet-stream")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val inserted = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Unable to create file in Downloads")
                uri = inserted
                localUri = inserted.toString()
                resolver.openOutputStream(inserted) ?: error("Unable to open Downloads file")
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "Download").apply { mkdirs() }
                val target = uniqueFile(dir, entry.fileName)
                file = target
                localUri = runCatching {
                    androidx.core.content.FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        target
                    ).toString()
                }.getOrElse { Uri.fromFile(target).toString() }
                target.outputStream()
            }
            // fileName from the claimed pre-Q target: it may carry a " (n)"
            // suffix when the plain name was taken (see uniqueFile).
            current = current.copy(
                localUri = localUri,
                fileName = file?.name ?: entry.fileName
            )
            synchronized(activeLock) { activeDownloads[current.id] = current }

            val buffer = ByteArray(64 * 1024)
            output.use { out ->
                input.use { inp ->
                    while (true) {
                        if (!currentCoroutineContext().isActive) {
                            throw CancellationException("Download cancelled")
                        }
                        val read = inp.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            out.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastSampleTime >= 500L) {
                                val instant = ((downloaded - lastSampleBytes) * 1000L) /
                                    (now - lastSampleTime).coerceAtLeast(1L)
                                speed = if (speed <= 0L) instant else (speed + instant) / 2L
                                lastSampleTime = now
                                lastSampleBytes = downloaded
                                current = current.copy(
                                    status = STATUS_DOWNLOADING,
                                    downloadedBytes = downloaded,
                                    // Keep an unknown total (-1) unknown while
                                    // downloading: substituting the running
                                    // byte count made percentOf() report a
                                    // misleading 100% (and a full progress
                                    // bar) for the whole transfer. The final
                                    // size is recorded at completion instead.
                                    totalBytes = entry.totalBytes,
                                    speedBytesPerSec = speed,
                                    etaSeconds = etaSeconds(downloaded, entry.totalBytes, speed),
                                    localUri = localUri
                                )
                                synchronized(activeLock) { activeDownloads[current.id] = current }
                                publishLiveDownloads()
                                notifyProgress(current)
                            }
                        }
                    }
                }
            }

            if (entry.totalBytes > 0L && downloaded < entry.totalBytes) {
                deletePartial(uri, file)
                finishStreaming(
                    current.copy(
                        status = STATUS_FAILED,
                        downloadedBytes = downloaded,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        error = "Download ended early"
                    )
                )
                return
            }

            if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                runCatching { context.contentResolver.update(uri!!, values, null, null) }
            }
            finishStreaming(
                current.copy(
                    status = STATUS_COMPLETED,
                    downloadedBytes = downloaded,
                    totalBytes = if (entry.totalBytes > 0L) entry.totalBytes else downloaded,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    localUri = localUri,
                    error = null
                )
            )
        } catch (e: CancellationException) {
            deletePartial(uri, file)
            throw e
        } catch (t: Throwable) {
            val cancelled = synchronized(activeLock) { streamCancelledIds.contains(entry.id) }
            deletePartial(uri, file)
            if (!cancelled && currentCoroutineContext().isActive) {
                Log.w(TAG, "Streaming download failed", t)
                finishStreaming(
                    current.copy(
                        status = STATUS_FAILED,
                        downloadedBytes = downloaded,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        error = "Download failed"
                    )
                )
            }
        } finally {
            // M10: close the Gecko input even when output creation failed
            // before the inner use{} block could own it (double-close of an
            // already-consumed stream is harmless here).
            runCatching { input.close() }
            synchronized(activeLock) {
                streamJobs.remove(entry.id)
                streamInputs.remove(entry.id)
                streamCancelledIds.remove(entry.id)
            }
        }
    }

    private fun finishStreaming(entry: DownloadEntry) {
        // Claim the terminal state and enqueue its persistence inside the
        // same critical section: if cancel/remove already claimed this id,
        // the download was cancelled/removed first and this late completion
        // must not resurrect its row or re-post a completion notification.
        // Launching inside the lock also keeps prefsScope queue order equal
        // to claim order against a concurrent removeDownload().
        val claimed = synchronized(activeLock) {
            if (!terminalIds.add(entry.id)) {
                false
            } else {
                activeDownloads.remove(entry.id)
                lastPollById.remove(entry.id)
                missingPollsById.remove(entry.id)
                prefsScope.launch { prefs.updateDownload(entry) }
                true
            }
        }
        if (!claimed) {
            // Cancel/remove won. The stream may already have finalized its
            // file (IS_PENDING cleared just before this call), so delete it
            // rather than leaving a completed file behind a cancelled row.
            // On the failed paths this is a no-op (partial already deleted).
            deleteLocal(entry)
            return
        }
        publishLiveDownloads()
        notifyFinal(entry)
    }

    private fun deletePartial(uri: Uri?, file: File?) {
        runCatching {
            if (uri != null) {
                context.contentResolver.delete(uri, null, null)
            }
            file?.delete()
        }
    }

    private fun deleteLocal(download: DownloadEntry) {
        val local = download.localUri ?: return
        runCatching {
            val parsed = Uri.parse(local)
            when (parsed.scheme) {
                "content" -> {
                    val deleted = runCatching {
                        context.contentResolver.delete(parsed, null, null)
                    }.getOrDefault(0)
                    // FileProvider URIs (pre-Q streamed files) are not
                    // deletable through ContentResolver on every API level,
                    // so a completed download could survive its confirmed
                    // deletion as an orphan. Fall back to the backing file.
                    if (deleted <= 0 &&
                        parsed.authority == "${context.packageName}.fileprovider"
                    ) {
                        deleteFileProviderCopy(parsed)
                    }
                }
                "file" -> parsed.path?.let { File(it).delete() }
                else -> context.contentResolver.delete(parsed, null, null)
            }
        }
    }

    private fun deleteFileProviderCopy(uri: Uri) {
        val fileName = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: return
        val dirs = listOfNotNull(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            File(context.filesDir, "Download"),
            context.filesDir,
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        )
        dirs.forEach { dir ->
            val candidate = File(dir, fileName)
            // Containment: only a direct child of a known download directory
            // may be deleted, so a crafted segment ("..", a nested path)
            // can never escape those directories.
            if (candidate.canonicalFile.parentFile == dir.canonicalFile &&
                candidate.isFile
            ) {
                candidate.delete()
            }
        }
    }

    private fun cancelStreaming(entry: DownloadEntry, persistCancelled: Boolean = true): Boolean {
        // M10: only mark a streaming id cancelled when a stream job actually
        // exists — otherwise the id leaked in streamCancelledIds forever.
        // The terminal claim and its persistence launch happen in the same
        // section, so a stream finishing at the same moment either wins both
        // (finishStreaming claims first) or loses both — it can no longer
        // persist COMPLETED over this CANCELLED (or vice versa).
        val (job, claimed) = synchronized(activeLock) {
            val existing = streamJobs.remove(entry.id) ?: return false
            val firstClaim = terminalIds.add(entry.id)
            if (firstClaim) {
                streamCancelledIds += entry.id
                if (persistCancelled) {
                    prefsScope.launch {
                        prefs.updateDownload(
                            entry.copy(
                                status = STATUS_CANCELLED,
                                speedBytesPerSec = 0L,
                                etaSeconds = -1L,
                                error = null
                            )
                        )
                    }
                }
            }
            existing to firstClaim
        }
        // The stream already reached a terminal state (finish/remove claimed
        // it first). Report handled so callers do not fall through to the
        // DownloadManager branch and overwrite that status with CANCELLED.
        if (!claimed) return true
        synchronized(activeLock) { streamInputs.remove(entry.id) }
            ?.let { runCatching { it.close() } }
        job.cancel()
        notifications.cancel(notificationId(entry))
        synchronized(activeLock) {
            activeDownloads.remove(entry.id)
            lastPollById.remove(entry.id)
            missingPollsById.remove(entry.id)
        }
        publishLiveDownloads()
        return true
    }

    fun open(entry: DownloadEntry) {
        runCatching {
            entry.localUri?.let { local ->
                val parsed = Uri.parse(local)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(parsed, entry.mimeType ?: "*/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            }
            val uri = manager.getUriForDownloadedFile(entry.systemId)
            if (uri == null) {
                Log.w(TAG, "No file available for download ${entry.systemId}")
                return
            }
            val mime = runCatching {
                manager.getMimeTypeForDownloadedFile(entry.systemId)
            }.getOrNull() ?: entry.mimeType ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { Log.w(TAG, "Unable to open download", it) }
    }

    fun cancel(entry: DownloadEntry) {
        if (cancelStreaming(entry)) return
        // Claim the terminal state (and enqueue its persistence) before
        // stopping the transfer: a poll that settles this download at the
        // same moment must lose, and a cancel call carrying a stale
        // "downloading" snapshot of an already-finished download must not
        // overwrite its completed/failed status with CANCELLED.
        synchronized(activeLock) {
            if (!terminalIds.add(entry.id)) return
            activeDownloads.remove(entry.id)
            lastPollById.remove(entry.id)
            missingPollsById.remove(entry.id)
            prefsScope.launch {
                prefs.updateDownload(
                    entry.copy(
                        status = STATUS_CANCELLED,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        error = null
                    )
                )
            }
        }
        runCatching { manager.remove(entry.systemId) }
        notifications.cancel(notificationId(entry))
        publishLiveDownloads()
    }

    fun cancelById(entryId: Long) {
        val entry = synchronized(activeLock) { activeDownloads[entryId] } ?: return
        cancel(entry)
    }

    fun remove(entry: DownloadEntry) {
        if (cancelStreaming(entry, persistCancelled = false)) {
            deleteLocal(entry)
            prefsScope.launch { prefs.removeDownload(entry.id) }
            return
        }
        // Claim the terminal state and enqueue the row removal in the same
        // section, before touching files/DownloadManager: a poll settling
        // this download concurrently then loses the claim and cannot
        // re-persist (resurrect) the row after it was removed. If the poll
        // claimed first, its update was enqueued first and this removal,
        // launched second on the serial prefsScope, still runs last.
        synchronized(activeLock) {
            terminalIds.add(entry.id)
            activeDownloads.remove(entry.id)
            lastPollById.remove(entry.id)
            missingPollsById.remove(entry.id)
            prefsScope.launch { prefs.removeDownload(entry.id) }
        }
        deleteLocal(entry)
        if (entry.systemId > 0L) {
            runCatching { manager.remove(entry.systemId) }
        }
        notifications.cancel(notificationId(entry))
        publishLiveDownloads()
    }

    private fun createNotificationChannel() {
        runCatching {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Download progress from Apex"
                setShowBadge(false)
            }
            val system = context.getSystemService(NotificationManager::class.java)
            system?.createNotificationChannel(channel)
        }.onFailure { Log.w(TAG, "Unable to create download channel", it) }
    }

    /**
     * Reattaches to downloads that were still running when the process died.
     * DownloadManager keeps those transfers alive, so the first poll after a
     * restart resumes their notifications and settles any that finished (or
     * failed) while Apex was away. Entries saved before progress tracking
     * existed decode as queued and are settled by the same query.
     */
    private fun restoreActiveDownloads() {
        // Streamed downloads cannot survive the process, so anything still
        // marked active with no DownloadManager id was interrupted.
        prefs.downloads.value
            .filter { entry ->
                entry.systemId <= 0L &&
                    (entry.status == STATUS_QUEUED ||
                        entry.status == STATUS_DOWNLOADING ||
                        entry.status == STATUS_PAUSED)
            }
            .forEach { entry ->
                // Claim before launching, atomically: if the user already
                // removed this row during startup, restore must not persist
                // FAILED over the removal (which would resurrect the row).
                synchronized(activeLock) {
                    if (terminalIds.add(entry.id)) {
                        prefsScope.launch {
                            prefs.updateDownload(
                                entry.copy(
                                    status = STATUS_FAILED,
                                    speedBytesPerSec = 0L,
                                    etaSeconds = -1L,
                                    error = "Download interrupted"
                                )
                            )
                        }
                    }
                }
            }
        val restored = prefs.downloads.value.filter { entry ->
            entry.systemId > 0L &&
                (entry.status == STATUS_QUEUED ||
                    entry.status == STATUS_DOWNLOADING ||
                    entry.status == STATUS_PAUSED)
        }
        if (restored.isEmpty()) return
        synchronized(activeLock) {
            // Skip ids already terminal-claimed (e.g. removed during startup
            // before this restore ran) so they are not resurrected as active.
            restored.forEach {
                if (it.id !in terminalIds) activeDownloads[it.id] = it
            }
        }
        publishLiveDownloads()
    }

    private fun pollActiveDownloads() {
        // Streamed downloads (systemId <= 0) report their own progress and
        // must never be queried against DownloadManager.
        val snapshot = synchronized(activeLock) {
            activeDownloads.values.filter { it.systemId > 0L }
        }
        if (snapshot.isEmpty()) return

        // M11: a query exception is "unknown", not "row missing" — skip this
        // poll entirely instead of counting toward fail-after-3.
        val rows = queryRows(snapshot.map { it.systemId }) ?: return
        val finished = mutableListOf<DownloadEntry>()

        snapshot.forEach { current ->
            val row = rows[current.systemId]
            if (row == null) {
                val missing = synchronized(activeLock) {
                    val count = (missingPollsById[current.id] ?: 0) + 1
                    missingPollsById[current.id] = count
                    count
                }
                if (missing > MAX_MISSING_POLLS) {
                    finished += current.copy(
                        status = STATUS_FAILED,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        error = "Download is no longer available"
                    )
                }
                return@forEach
            }

            synchronized(activeLock) { missingPollsById.remove(current.id) }
            val now = System.currentTimeMillis()
            val speed = computeSpeed(current, row.downloadedBytes, now)
            val status = mapStatus(row.status)
            val updated = current.copy(
                status = status,
                downloadedBytes = row.downloadedBytes.coerceAtLeast(0L),
                totalBytes = row.totalBytes,
                speedBytesPerSec = if (status == STATUS_DOWNLOADING) speed else 0L,
                etaSeconds = if (status == STATUS_DOWNLOADING) {
                    etaSeconds(row.downloadedBytes, row.totalBytes, speed)
                } else {
                    -1L
                },
                mimeType = row.mimeType ?: current.mimeType,
                error = if (status == STATUS_FAILED) failureText(row.reason) else null
            )

            if (status == STATUS_COMPLETED || status == STATUS_FAILED) {
                // M11: re-check membership before write-back — the entry may
                // have been cancelled/removed while the query was in flight.
                val stillActive = synchronized(activeLock) {
                    activeDownloads.containsKey(updated.id)
                }
                if (stillActive) finished += updated
            } else {
                val stillActive = synchronized(activeLock) {
                    if (activeDownloads.containsKey(updated.id)) {
                        activeDownloads[updated.id] = updated
                        true
                    } else {
                        false
                    }
                }
                if (stillActive) notifyProgress(updated)
            }
        }

        if (finished.isNotEmpty()) {
            // Claim each terminal state and enqueue its persistence inside
            // the same section. The membership re-check above is not enough:
            // cancel/remove may claim the id between that check and here
            // (the loop above takes time per row), and without the claim this
            // block re-posted the completion notification and persisted
            // COMPLETED/FAILED over the user's cancel/remove. Losing entries
            // are skipped entirely — no notification, no write.
            val claimedFinished = mutableListOf<DownloadEntry>()
            synchronized(activeLock) {
                finished.forEach { entry ->
                    if (!terminalIds.add(entry.id)) {
                        // Lost the claim: still drop any active/poll state
                        // (a startup restore may have re-added this id after
                        // its removal), but persist/notify nothing.
                        activeDownloads.remove(entry.id)
                        lastPollById.remove(entry.id)
                        missingPollsById.remove(entry.id)
                        return@forEach
                    }
                    activeDownloads.remove(entry.id)
                    lastPollById.remove(entry.id)
                    missingPollsById.remove(entry.id)
                    val terminal = entry.copy(speedBytesPerSec = 0L, etaSeconds = -1L)
                    claimedFinished += terminal
                    prefsScope.launch { prefs.updateDownload(terminal) }
                }
            }
            claimedFinished.forEach { entry -> notifyFinal(entry) }
        }
        publishLiveDownloads()
    }

    /** Null on query failure (unknown), empty/non-empty map on success. */
    private fun queryRows(systemIds: List<Long>): Map<Long, Row>? {
        if (systemIds.isEmpty()) return emptyMap()
        val rows = mutableMapOf<Long, Row>()
        var failed = false
        runCatching {
            val query = DownloadManager.Query().setFilterById(*systemIds.toLongArray())
            manager.query(query)?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                val statusIndex = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                val reasonIndex = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
                val downloadedIndex = cursor.getColumnIndexOrThrow(
                    DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR
                )
                val totalIndex = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                // Optional column: present on stock providers, absent on some
                // OEM ones. Reading it gives DM downloads their real media
                // type (open/PDF-edit affordances) instead of the guessed one.
                val mediaTypeIndex = cursor.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)
                while (cursor.moveToNext()) {
                    val systemId = cursor.getLong(idIndex)
                    rows[systemId] = Row(
                        status = cursor.getInt(statusIndex),
                        reason = cursor.getInt(reasonIndex),
                        downloadedBytes = cursor.getLong(downloadedIndex),
                        totalBytes = cursor.getLong(totalIndex),
                        mimeType = if (mediaTypeIndex >= 0) {
                            cursor.getString(mediaTypeIndex)
                        } else {
                            null
                        }
                    )
                }
            }
        }.onFailure {
            failed = true
            Log.w(TAG, "Unable to query download progress", it)
        }
        return if (failed) null else rows
    }

    private fun computeSpeed(current: DownloadEntry, downloadedBytes: Long, now: Long): Long {
        val previous = synchronized(activeLock) {
            val old = lastPollById[current.id]
            lastPollById[current.id] = now to downloadedBytes
            old
        } ?: return current.speedBytesPerSec

        val elapsedSeconds = (now - previous.first) / 1000f
        if (elapsedSeconds <= 0f) return current.speedBytesPerSec
        val delta = downloadedBytes - previous.second
        if (delta < 0L) return 0L
        val instant = (delta / elapsedSeconds).toLong()
        return if (current.speedBytesPerSec <= 0L) {
            instant
        } else {
            ((current.speedBytesPerSec * 0.5f) + (instant * 0.5f)).toLong()
        }
    }

    private fun publishLiveDownloads() {
        _liveDownloads.value = synchronized(activeLock) {
            activeDownloads.values.sortedByDescending { it.createdAt }
        }
    }

    private fun notifyProgress(entry: DownloadEntry) {
        if (!notifications.areNotificationsEnabled()) return
        runCatching {
            val total = entry.totalBytes
            val percent = percentOf(entry.downloadedBytes, total)
            val builder = baseBuilder(entry)
                .setContentText(progressText(entry))
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(downloadsPanelIntent(entry))
            if (total > 0 && percent >= 0) {
                builder.setProgress(100, percent, false)
            } else {
                builder.setProgress(0, 0, true)
            }
            builder.addAction(
                NotificationCompat.Action.Builder(
                    IconCompat.createWithResource(context, R.drawable.ic_stat_download),
                    "Cancel",
                    cancelPendingIntent(entry)
                ).build()
            )
            notifications.notify(notificationId(entry), builder.build())
        }.onFailure { Log.w(TAG, "Unable to post download notification", it) }
    }

    private fun notifyFinal(entry: DownloadEntry) {
        if (!notifications.areNotificationsEnabled()) return
        runCatching {
            val builder = baseBuilder(entry)
                .setOngoing(false)
                .setAutoCancel(true)
                .setProgress(0, 0, false)
            when (entry.status) {
                STATUS_COMPLETED -> builder
                    .setContentTitle(entry.fileName)
                    .setContentText(
                        "Download complete · ${formatBytes(entry.downloadedBytes)}"
                    )
                    .setContentIntent(openFilePendingIntent(entry))
                STATUS_FAILED -> builder
                    .setContentTitle(entry.fileName)
                    .setContentText(entry.error ?: "Download failed. Tap to open Downloads.")
                    .setContentIntent(downloadsPanelIntent(entry))
            }
            notifications.notify(notificationId(entry), builder.build())
        }.onFailure { Log.w(TAG, "Unable to post final download notification", it) }
    }

    private fun baseBuilder(entry: DownloadEntry): NotificationCompat.Builder {
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(entry.fileName)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            // M12: file names/URLs must not show on the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setShowWhen(false)
    }

    private fun downloadsPanelIntent(entry: DownloadEntry): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            putExtra(EXTRA_OPEN_DOWNLOADS, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            notificationId(entry),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openFilePendingIntent(entry: DownloadEntry): PendingIntent {
        entry.localUri?.let { local ->
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(local), entry.mimeType ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return PendingIntent.getActivity(
                context,
                notificationId(entry),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val uri = runCatching { manager.getUriForDownloadedFile(entry.systemId) }.getOrNull()
        if (uri == null) return downloadsPanelIntent(entry)
        val mime = runCatching {
            manager.getMimeTypeForDownloadedFile(entry.systemId)
        }.getOrNull() ?: entry.mimeType ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            context,
            notificationId(entry),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelPendingIntent(entry: DownloadEntry): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).apply {
            action = DownloadActionReceiver.ACTION_CANCEL
            putExtra(DownloadActionReceiver.EXTRA_DOWNLOAD_ID, entry.id)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId(entry) + 1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notificationId(entry: DownloadEntry): Int {
        val value = (entry.id % 1_000_000_007L).toInt()
        return if (value == 0) 1 else value
    }

    private fun mapStatus(status: Int): String = when (status) {
        DownloadManager.STATUS_PENDING -> STATUS_QUEUED
        DownloadManager.STATUS_RUNNING -> STATUS_DOWNLOADING
        DownloadManager.STATUS_PAUSED -> STATUS_PAUSED
        DownloadManager.STATUS_SUCCESSFUL -> STATUS_COMPLETED
        DownloadManager.STATUS_FAILED -> STATUS_FAILED
        else -> STATUS_QUEUED
    }

    private data class Row(
        val status: Int,
        val reason: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val mimeType: String?
    )

    private fun guessFileName(url: String): String {
        val segment = Uri.parse(url).lastPathSegment
            ?.substringBefore('?')
            ?.substringBefore('#')
        return if (segment.isNullOrBlank()) "download" else segment
    }

    private fun sanitizeName(name: String): String {
        // M12: strip control chars, then truncate the stem (not the
        // extension) so the 120-char cap still yields a usable file type.
        // Separators are already replaced above, so a name can never contain
        // a path segment — except the pure-segment names "." and ".."
        // themselves (e.g. a URL ending in "/.."): trimming trailing dots
        // collapses those to blank, and "download" replaces them, so no
        // destination API ever receives a traversal segment as a file name.
        // Trailing dots/spaces are also stripped because Windows handlers
        // silently drop them, which can resurrect a reserved stem below.
        val cleaned = name
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "_")
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .trimEnd('.', ' ')
            .ifBlank { "download" }
        // Windows reserved device stems (CON, PRN, AUX, NUL, COM1-9,
        // LPT1-9) with any extension are unusable/inaccessible when the
        // file is later handled on Windows; prefix them away.
        val reservedSafe = if (
            cleaned.substringBefore('.').uppercase(java.util.Locale.ROOT) in RESERVED_STEMS
        ) {
            "_$cleaned"
        } else {
            cleaned
        }
        if (reservedSafe.length <= 120) return reservedSafe
        val extension = reservedSafe.substringAfterLast('.', "")
        val suffix = if (extension.isNotEmpty() && extension.length <= 16) ".$extension" else ""
        val stem = if (suffix.isEmpty()) reservedSafe else reservedSafe.dropLast(suffix.length)
        return (stem.take(120 - suffix.length).trimEnd('.', ' ') + suffix).ifBlank { "download" }
    }

    private fun uniqueDownloadFileName(fileName: String): String {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return uniqueName(fileName) { candidate -> File(dir, candidate).exists() }
    }

    private fun uniqueFile(dir: File, fileName: String): File {
        // Claim the candidate atomically with createNewFile() instead of an
        // exists-check followed by a later open: two concurrent streams with
        // the same suggested name previously passed the exists-check together
        // and truncated/overwrote each other's file. The empty placeholder
        // created here is this download's own file from then on (deleted by
        // deletePartial if the stream never completes).
        val extension = fileName.substringAfterLast('.', "")
        val stem = if (extension.isEmpty()) fileName else fileName.dropLast(extension.length + 1)
        for (index in 0..999) {
            val candidate = when {
                index == 0 -> fileName
                extension.isEmpty() -> "$stem ($index)"
                else -> "$stem ($index).$extension"
            }
            val claimed = File(dir, candidate)
            if (claimed.createNewFile()) return claimed
        }
        val fallback = File(
            dir,
            if (extension.isEmpty()) {
                "$stem (${System.currentTimeMillis()})"
            } else {
                "$stem (${System.currentTimeMillis()}).$extension"
            }
        )
        fallback.createNewFile()
        return fallback
    }

    private fun uniqueName(fileName: String, exists: (String) -> Boolean): String {
        if (!exists(fileName)) return fileName
        val extension = fileName.substringAfterLast('.', "")
        val stem = if (extension.isEmpty()) fileName else fileName.dropLast(extension.length + 1)
        for (index in 1..999) {
            val candidate = if (extension.isEmpty()) "$stem ($index)" else "$stem ($index).$extension"
            if (!exists(candidate)) return candidate
        }
        // Never fall back to the taken name itself: a DownloadManager
        // destination that already exists fails the download, and any
        // open-for-write fallback would silently overwrite the user's file.
        val timestamped = if (extension.isEmpty()) {
            "$stem (${System.currentTimeMillis()})"
        } else {
            "$stem (${System.currentTimeMillis()}).$extension"
        }
        return timestamped
    }

    companion object {
        private const val TAG = "ApexDownloadManager"
        private const val CHANNEL_ID = "apex_downloads"
        private const val POLL_INTERVAL_MS = 1_000L
        private const val IDLE_POLL_INTERVAL_MS = 2_000L
        private const val MAX_MISSING_POLLS = 3
        private const val USER_AGENT =
            "Mozilla/5.0 (Android 14; Mobile; rv:161.0) Gecko/161.0 Firefox/161.0"
        private val RESERVED_STEMS = setOf(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
        )

        const val EXTRA_OPEN_DOWNLOADS = "com.apex.browser.OPEN_DOWNLOADS"

        const val STATUS_QUEUED = "queued"
        const val STATUS_DOWNLOADING = "downloading"
        const val STATUS_PAUSED = "paused"
        const val STATUS_COMPLETED = "completed"
        const val STATUS_FAILED = "failed"
        const val STATUS_CANCELLED = "cancelled"

        fun percentOf(downloadedBytes: Long, totalBytes: Long): Int {
            // Overshoot (server sent more than Content-Length promised) is
            // reported as unknown rather than a misleading clamped 100%.
            if (totalBytes <= 0L || downloadedBytes < 0L || downloadedBytes > totalBytes) return -1
            return ((downloadedBytes * 100L) / totalBytes)
                .coerceIn(0L, 100L)
                .toInt()
        }

        fun etaSeconds(downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long): Long {
            if (totalBytes <= downloadedBytes || speedBytesPerSec <= 0L) return -1L
            val remaining = totalBytes - downloadedBytes
            return (remaining + speedBytesPerSec - 1L) / speedBytesPerSec
        }

        fun progressText(entry: DownloadEntry): String {
            return when (entry.status) {
                STATUS_QUEUED -> "Waiting to start"
                STATUS_PAUSED -> {
                    val percent = percentOf(entry.downloadedBytes, entry.totalBytes)
                    if (percent >= 0) "Paused · $percent%" else "Paused"
                }
                STATUS_COMPLETED -> "Download complete · ${formatBytes(entry.downloadedBytes)}"
                STATUS_FAILED -> entry.error ?: "Download failed"
                STATUS_CANCELLED -> "Cancelled"
                else -> {
                    val parts = mutableListOf<String>()
                    val percent = percentOf(entry.downloadedBytes, entry.totalBytes)
                    if (percent >= 0) parts += "$percent%"
                    if (entry.totalBytes > 0L) {
                        parts += "${formatBytes(entry.downloadedBytes)} of ${formatBytes(entry.totalBytes)}"
                    } else if (entry.downloadedBytes > 0L) {
                        parts += formatBytes(entry.downloadedBytes)
                    }
                    if (entry.speedBytesPerSec > 0L) {
                        parts += "${formatBytes(entry.speedBytesPerSec)}/s"
                    }
                    val eta = entry.etaSeconds
                    if (eta >= 0L) parts += "${formatEta(eta)} left"
                    if (parts.isEmpty()) "Downloading…" else parts.joinToString(" · ")
                }
            }
        }

        fun formatBytes(bytes: Long): String {
            if (bytes < 0L) return "Unknown size"
            if (bytes < 1024L) return "$bytes B"
            val units = listOf("KB", "MB", "GB", "TB")
            var value = bytes.toDouble() / 1024.0
            var unit = units[0]
            for (index in 1 until units.size) {
                if (value < 1024.0) break
                value /= 1024.0
                unit = units[index]
            }
            return String.format(java.util.Locale.US, "%.1f %s", value, unit)
        }

        fun formatEta(totalSeconds: Long): String {
            if (totalSeconds < 0L) return ""
            if (totalSeconds < 60L) return "${totalSeconds}s"
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            if (minutes < 60L) {
                return if (seconds == 0L) "${minutes}m" else "${minutes}m ${seconds}s"
            }
            val hours = minutes / 60L
            val remainingMinutes = minutes % 60L
            return if (remainingMinutes == 0L) "${hours}h" else "${hours}h ${remainingMinutes}m"
        }

        fun failureText(reason: Int): String = when (reason) {
            DownloadManager.ERROR_UNKNOWN -> "Unknown error"
            DownloadManager.ERROR_FILE_ERROR -> "File error"
            DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Server returned an error"
            DownloadManager.ERROR_HTTP_DATA_ERROR -> "Downloaded data error"
            DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Too many redirects"
            DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage"
            DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage not found"
            DownloadManager.ERROR_CANNOT_RESUME -> "Cannot resume this download"
            DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "File already exists"
            else -> "Download failed"
        }
    }
}
