package com.apex.browser.tor.engine

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock

/**
 * Resolves the bundled tor binary. Android denies execve() from
 * app-writable storage (filesDir) for modern targetSdk (W^X,
 * error=13 Permission denied on-device), so the executable must run
 * from the APK's native library directory — the same way Orbot does.
 * Sources, in order:
 *  1. `<nativeLibraryDir>/libtor.so` (jniLibs in the APK, CI-fetched),
 *  2. app assets `tor/<abi>/tor` extracted to filesDir (fallback;
 *     exec may be denied on newer Android), then
 *  3. a classpath jar resource `/<abi>/libtor.so` if present.
 */
object TorBinaryInstaller {

    /**
     * Serializes install vs delete (and transport install/delete, which
     * take the same lock) across ALL callers. TorController has its own
     * single-flight guard, but process-start auto-install calls
     * [install] directly, bypassing it; without a lock here a delete
     * and an install can interleave so that the install resurrects a
     * binary and clears the removed-marker after the user deleted it.
     * A lock is used (not a coroutine Mutex) because [deleteInstalled]
     * is a plain blocking function; every acquisition happens on an IO
     * thread or in a short file operation.
     */
    internal val lifecycleLock = ReentrantLock()

    private const val ASSET_ROOT = "tor"
    private const val MARKER_NAME = "tor.version"
    private const val NATIVE_LIB_NAME = "libtor.so"
    private const val REMOVED_MARKER_NAME = ".removed"

    fun isInstalled(filesDir: File): Boolean {
        val binary = TorrcBuilder.binaryFile(filesDir)
        return binary.isFile && binary.length() > 0 && binary.canExecute()
    }

    /**
     * Marker written by [deleteExtracted]: the user deleted built-in
     * tor, so the APK-bundled copy in nativeLibraryDir must be treated
     * as not installed until [install] runs again. The bundled file
     * itself belongs to the APK (Android owns it) and cannot be removed
     * from app storage — it stays on disk and Install reuses it.
     */
    internal fun removedMarker(filesDir: File): File =
        File(TorrcBuilder.binaryDir(filesDir), REMOVED_MARKER_NAME)

    fun isRemoved(filesDir: File): Boolean = removedMarker(filesDir).isFile

    /** The jniLibs-bundled binary in the APK install dir, if present. */
    fun bundledNativeLib(context: Context, fileName: String): File? {
        val dir = context.applicationInfo.nativeLibraryDir ?: return null
        return File(dir, fileName).takeIf { it.isFile && it.length() > 0 }
    }

    /**
     * The tor executable to actually run: nativeLibraryDir first
     * (exec-allowed), then the extracted filesDir copy.
     */
    fun resolveBinary(context: Context): File? {
        // Deleted via Settings: report not-installed even though the
        // APK-bundled copy still exists, until Install runs again.
        if (isRemoved(context.filesDir)) return null
        return bundledNativeLib(context, NATIVE_LIB_NAME)
            ?: TorrcBuilder.binaryFile(context.filesDir)
                // Same bar as isInstalled: a file that lost its
                // executable bit (e.g. the copy fallback in
                // extractExecutable) must not be handed to ProcessBuilder
                // as if it were a working tor.
                .takeIf { it.isFile && it.length() > 0 && it.canExecute() }
    }

    /**
     * True when the installed binary does not match what this build
     * would install: missing/not executable, a missing or unreadable
     * marker, a marker byte-size that disagrees with the file on disk,
     * or a bundled jar-resource/asset length that disagrees with the
     * marker (a stale binary left over from an older build).
     */
    fun isStale(context: Context): Boolean {
        // Deleted in Settings: needs a fresh Install before it can run.
        if (isRemoved(context.filesDir)) return true
        // jniLibs binaries are replaced atomically with every APK
        // update by the package manager — never stale.
        if (bundledNativeLib(context, NATIVE_LIB_NAME) != null) return false
        val filesDir = context.filesDir
        if (!isInstalled(filesDir)) return true
        val binary = TorrcBuilder.binaryFile(filesDir)
        val markerBytes = readMarkerBytes(File(TorrcBuilder.binaryDir(filesDir), MARKER_NAME))
            ?: return true
        if (markerBytes != binary.length()) return true
        val expected = expectedBundledLength(context) ?: return false
        return expected != markerBytes
    }

    /** Byte size stored on line 2 of an install marker, or null. */
    internal fun readMarkerBytes(marker: File): Long? {
        if (!marker.isFile) return null
        val lines = runCatching { marker.readLines() }.getOrNull() ?: return null
        return lines.getOrNull(1)?.trim()?.toLongOrNull()
    }

    /** ABI recorded on line 1 of an install marker, or null. */
    internal fun readMarkerAbi(marker: File): String? {
        if (!marker.isFile) return null
        val lines = runCatching { marker.readLines() }.getOrNull() ?: return null
        return lines.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    internal fun writeMarker(marker: File, abi: String, bytes: Long) {
        marker.parentFile?.mkdirs()
        marker.writeText("$abi\n$bytes\n${System.currentTimeMillis()}\n")
    }

    /** Consumes [input] counting its bytes; returns the total length. */
    internal fun streamLength(input: InputStream): Long {
        var total = 0L
        input.use { stream ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
            }
        }
        return total
    }

    /** Length of the tor binary this build would install, if bundled. */
    private fun expectedBundledLength(context: Context): Long? {
        val assetAbis = context.assets.list(ASSET_ROOT)?.toSet() ?: emptySet()
        for (abi in Build.SUPPORTED_ABIS) {
            if (abi in assetAbis) {
                val fromAssets = runCatching { context.assets.open("$ASSET_ROOT/$abi/tor") }
                    .getOrNull() ?: continue
                return streamLength(fromAssets)
            }
            if (hasJarBinary(abi)) {
                val fromJar = openJarBinary(abi) ?: continue
                return streamLength(fromJar)
            }
        }
        return null
    }

    suspend fun install(
        context: Context,
        onProgress: TorInstallProgress? = null
    ): TorInstallResult = withContext(Dispatchers.IO) {
        // Single-flight across every caller (manual Install, Tor-on
        // auto-start, process-start auto-install): a concurrent install
        // waits here instead of racing extracts/markers.
        lifecycleLock.lock()
        val installResult: TorInstallResult
        try {
            installResult = runCatching {
                // Preferred: already bundled as a jniLib — nothing to copy,
                // and it is the only location execve() reliably allows.
                bundledNativeLib(context, NATIVE_LIB_NAME)?.let { native ->
                    onProgress?.invoke(native.length(), native.length())
                    // Only a successful install clears a previous
                    // Settings → Delete marker. Clearing it up front (as
                    // before) meant a failed/missing install re-exposed
                    // whatever extracted binary happened to be left in
                    // filesDir, even though the marker was the only thing
                    // keeping that stale file from being executed.
                    removedMarker(context.filesDir).delete()
                    return@runCatching TorInstallResult.Installed(
                        native.absolutePath,
                        native.length(),
                        Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
                    )
                }
                val assetAbis = context.assets.list(ASSET_ROOT)?.toSet() ?: emptySet()
                val abi = Build.SUPPORTED_ABIS.firstOrNull { candidate ->
                    candidate in assetAbis || hasJarBinary(candidate)
                } ?: return@runCatching TorInstallResult.AssetMissing

                val dir = TorrcBuilder.binaryDir(context.filesDir).apply { mkdirs() }
                val target = TorrcBuilder.binaryFile(context.filesDir)
                val assetPath = "$ASSET_ROOT/$abi/tor"
                // AssetFileDescriptor length is -1 for compressed assets;
                // jar resources have no length at all. Unknown total means
                // the UI shows an indeterminate bar (copied bytes only).
                val total = if (abi in assetAbis) {
                    runCatching { context.assets.openFd(assetPath).use { it.length } }
                        .getOrDefault(-1L)
                } else {
                    -1L
                }
                val input = if (abi in assetAbis) {
                    context.assets.open(assetPath)
                } else {
                    openJarBinary(abi)
                } ?: return@runCatching TorInstallResult.AssetMissing
                onProgress?.invoke(0L, total)
                if (!extractExecutable(input, target, total, onProgress)) {
                    return@runCatching TorInstallResult.Failed("Could not install tor executable")
                }
                val bytes = target.length()
                writeMarker(File(dir, MARKER_NAME), abi, bytes)
                // Success only: clear a previous Settings → Delete marker
                // (see the bundled-nativeLib branch above).
                removedMarker(context.filesDir).delete()
                TorInstallResult.Installed(target.absolutePath, bytes, abi)
            }.getOrElse { error ->
                TorInstallResult.Failed(error.message ?: error.javaClass.simpleName)
            }
        } finally {
            lifecycleLock.unlock()
        }
        installResult
    }

    /**
     * Deletes the extracted built-in tor from app storage: the filesDir
     * binary and its install marker, the generated torrc, leftover
     * `*.tmp-*` files from interrupted extracts, and the daemon data
     * directory (keys/caches/logs under `tor-data`). The APK-bundled
     * copy in nativeLibraryDir is never touched (Android owns it); a
     * removed-marker is written instead so [resolveBinary] reports
     * not-installed until [install] clears it. Call from IO. Returns
     * the extracted files/directories that were deleted. Throws if the
     * removed-marker cannot be written: without it the bundled native
     * lib would still resolve, so a "successful" delete would be a lie.
     */
    fun deleteInstalled(context: Context): List<File> {
        lifecycleLock.lock()
        try {
            return deleteExtracted(context.filesDir)
        } finally {
            lifecycleLock.unlock()
        }
    }

    internal fun deleteExtracted(filesDir: File): List<File> {
        val deleted = mutableListOf<File>()
        val dir = TorrcBuilder.binaryDir(filesDir)
        // Written FIRST. [resolveBinary] honours it over the bundled
        // native lib (which cannot be deleted from here), so from this
        // moment tor reads as not-installed: a concurrent start attempt
        // aborts instead of spawning from a half-deleted tree, and if
        // the process dies mid-delete the deletion still survives the
        // restart instead of resurrecting on next launch. A failure
        // here throws before anything is removed, leaving the installed
        // state truthful.
        dir.mkdirs()
        removedMarker(filesDir).writeText("${System.currentTimeMillis()}\n")
        val targets = listOf(
            TorrcBuilder.binaryFile(filesDir),
            File(dir, MARKER_NAME),
            TorrcBuilder.torrcFile(filesDir)
        )
        for (file in targets) {
            if (file.isFile && file.delete()) deleted += file
        }
        dir.listFiles()
            ?.filter { it.isFile && it.name.contains(".tmp-") }
            ?.forEach { file ->
                if (file.delete()) deleted += file
            }
        val dataDir = TorrcBuilder.dataDir(filesDir)
        if (dataDir.exists()) {
            dataDir.deleteRecursively()
            deleted += dataDir
        }
        return deleted
    }

    private fun hasJarBinary(abi: String): Boolean {
        val stream = openJarBinary(abi) ?: return false
        return stream.use { it.read() >= 0 }
    }

    private fun openJarBinary(abi: String) =
        TorBinaryInstaller::class.java.getResourceAsStream("/$abi/libtor.so")

    /**
     * Streams an executable into place atomically (temp file + rename)
     * and marks it executable. Shared with TorPluggableTransports.
     * Caller owns closing [input] via this function (it is consumed).
     */
    /** Copies [input] to [output], reporting cumulative bytes copied. */
    internal fun copyWithProgress(
        input: InputStream,
        output: OutputStream,
        totalBytes: Long = -1L,
        onProgress: TorInstallProgress? = null
    ): Long {
        var copied = 0L
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            copied += read
            onProgress?.invoke(copied, totalBytes)
        }
        return copied
    }

    internal fun extractExecutable(
        input: InputStream,
        target: File,
        totalBytes: Long = -1L,
        onProgress: TorInstallProgress? = null
    ): Boolean {
        val dir = target.parentFile?.apply { mkdirs() } ?: return false
        // Unique temp name: concurrent installs must not share a suffix.
        val temp = File(dir, target.name + ".tmp-" + UUID.randomUUID())
        runCatching {
            input.use { stream ->
                temp.outputStream().use { output ->
                    copyWithProgress(stream, output, totalBytes, onProgress)
                }
            }
        }.onFailure {
            temp.delete()
            return false
        }
        if (!temp.setExecutable(true, false)) {
            temp.delete()
            return false
        }
        // No pre-delete: rename atomically replaces the target, so a
        // failed install never leaves a missing/corrupt binary behind.
        if (!temp.renameTo(target)) {
            runCatching { temp.copyTo(target, overwrite = true) }
                .onFailure { temp.delete(); return false }
            // The copy fallback loses the executable bit; restore it.
            target.setExecutable(true, false)
            temp.delete()
        }
        return target.isFile && target.length() > 0 && target.canExecute()
    }
}
