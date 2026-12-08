package com.apex.browser.tor.engine

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Installs the bundled tor binary into internal storage and marks it
 * executable. Sources, in order:
 *  1. app assets `tor/<abi>/tor` (custom/CI-built tor), then
 *  2. the `org.briarproject:tor-android` jar resource
 *     `/<abi>/libtor.so` (Guardian Project tor 0.4.8 PIE
 *     executable, statically linked except system libs).
 */
object TorBinaryInstaller {

    private const val ASSET_ROOT = "tor"
    private const val MARKER_NAME = "tor.version"

    fun isInstalled(filesDir: File): Boolean {
        val binary = TorrcBuilder.binaryFile(filesDir)
        return binary.isFile && binary.length() > 0 && binary.canExecute()
    }

    /**
     * True when the installed binary does not match what this build
     * would install: missing/not executable, a missing or unreadable
     * marker, a marker byte-size that disagrees with the file on disk,
     * or a bundled jar-resource/asset length that disagrees with the
     * marker (a stale binary left over from an older build).
     */
    fun isStale(context: Context): Boolean {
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

    suspend fun install(context: Context): TorInstallResult = withContext(Dispatchers.IO) {
        runCatching {
            val assetAbis = context.assets.list(ASSET_ROOT)?.toSet() ?: emptySet()
            val abi = Build.SUPPORTED_ABIS.firstOrNull { candidate ->
                candidate in assetAbis || hasJarBinary(candidate)
            } ?: return@runCatching TorInstallResult.AssetMissing

            val dir = TorrcBuilder.binaryDir(context.filesDir).apply { mkdirs() }
            val target = TorrcBuilder.binaryFile(context.filesDir)
            val input = if (abi in assetAbis) {
                context.assets.open("$ASSET_ROOT/$abi/tor")
            } else {
                openJarBinary(abi)
            } ?: return@runCatching TorInstallResult.AssetMissing
            if (!extractExecutable(input, target)) {
                return@runCatching TorInstallResult.Failed("Could not install tor executable")
            }
            val bytes = target.length()
            writeMarker(File(dir, MARKER_NAME), abi, bytes)
            TorInstallResult.Installed(target.absolutePath, bytes, abi)
        }.getOrElse { error ->
            TorInstallResult.Failed(error.message ?: error.javaClass.simpleName)
        }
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
    internal fun extractExecutable(input: InputStream, target: File): Boolean {
        val dir = target.parentFile?.apply { mkdirs() } ?: return false
        // Unique temp name: concurrent installs must not share a suffix.
        val temp = File(dir, target.name + ".tmp-" + UUID.randomUUID())
        runCatching {
            input.use { stream ->
                temp.outputStream().use { output -> stream.copyTo(output) }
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
