package com.apex.browser.tor.engine

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pluggable transports for the built-in tor daemon: obfs4 and
 * Snowflake binaries that tor spawns via `ClientTransportPlugin`.
 *
 * Sources per transport, in order:
 *  - obfs4: jar resource `/<abi>/libobfs4proxy.so` from
 *    `org.briarproject:obfs4proxy-android`, then asset
 *    `tor-pt/<abi>/obfs4proxy`.
 *  - snowflake: asset `tor-pt/<abi>/snowflake-client`, built in CI
 *    from the Tor Project snowflake repo (see build.yml). No Maven
 *    artifact exists for it.
 *
 * Installed binaries land next to tor (`<filesDir>/tor/<binary>`).
 */
object TorPluggableTransports {

    data class Transport(
        val name: String,
        val binaryName: String,
        /** Jar resource file name under `/<abi>/`, or null for asset-only. */
        val jarEntryName: String?,
        /** jniLibs file name in nativeLibraryDir (exec-allowed location). */
        val nativeLibName: String
    )

    val REGISTRY = listOf(
        Transport("obfs4", "obfs4proxy", "libobfs4proxy.so", "libobfs4proxy.so"),
        Transport("snowflake", "snowflake-client", null, "libsnowflake.so")
    )

    private const val ASSET_ROOT = "tor-pt"

    fun installedFile(filesDir: File, transport: Transport): File? {
        val file = File(TorrcBuilder.binaryDir(filesDir), transport.binaryName)
        return file.takeIf { it.isFile && it.length() > 0 && it.canExecute() }
    }

    /**
     * Ensures every available transport binary is installed and returns
     * transport name -> executable file for those present.
     */
    /**
     * Deletes the extracted transport binaries (obfs4/snowflake) and
     * their install markers from app storage. jniLibs copies in
     * nativeLibraryDir belong to the APK and are never touched; going
     * through [TorBinaryInstaller.deleteInstalled] (which writes the
     * removed-marker) is what makes built-in tor itself report
     * not-installed. Call from IO. Returns the files deleted.
     */
    fun deleteInstalled(context: Context): List<File> {
        // Same lock as tor install/delete: a transport extraction in
        // flight (supervisor start) must not resurrect binaries after
        // the user deleted them.
        TorBinaryInstaller.lifecycleLock.lock()
        try {
            return deleteExtracted(context.filesDir)
        } finally {
            TorBinaryInstaller.lifecycleLock.unlock()
        }
    }

    internal fun deleteExtracted(filesDir: File): List<File> {
        val dir = TorrcBuilder.binaryDir(filesDir)
        val deleted = mutableListOf<File>()
        for (transport in REGISTRY) {
            val candidates = listOf(
                File(dir, transport.binaryName),
                markerFile(filesDir, transport)
            )
            for (file in candidates) {
                if (file.isFile && file.delete()) deleted += file
            }
            dir.listFiles()
                ?.filter { it.isFile && it.name.startsWith(transport.binaryName + ".tmp-") }
                ?.forEach { file ->
                    if (file.delete()) deleted += file
                }
        }
        return deleted
    }

    suspend fun installAll(context: Context): Map<String, File> = withContext(Dispatchers.IO) {
        TorBinaryInstaller.lifecycleLock.lock()
        val installed: Map<String, File>
        try {
            val result = mutableMapOf<String, File>()
            for (transport in REGISTRY) {
                installOne(context, transport)?.let { result[transport.name] = it }
            }
            installed = result
        } finally {
            TorBinaryInstaller.lifecycleLock.unlock()
        }
        installed
    }

    /** Per-binary install marker (abi + byte size), next to the binary. */
    private fun markerFile(filesDir: File, transport: Transport): File =
        File(TorrcBuilder.binaryDir(filesDir), transport.binaryName + ".version")

    /**
     * True when [file] disagrees with its marker (missing marker, marker
     * size != file size) or with the bundled source for the marker's ABI
     * (asset preferred, then jar) — i.e. a stale binary from an older
     * build that must be re-extracted.
     */
    private fun isStale(context: Context, transport: Transport, file: File): Boolean {
        val marker = markerFile(context.filesDir, transport)
        val markerBytes = TorBinaryInstaller.readMarkerBytes(marker) ?: return true
        if (markerBytes != file.length()) return true
        val abi = TorBinaryInstaller.readMarkerAbi(marker) ?: return true
        val expected = bundledLength(context, transport, abi) ?: return false
        return expected != markerBytes
    }

    /** Length of the bundled source for [abi] (asset first, then jar). */
    private fun bundledLength(context: Context, transport: Transport, abi: String): Long? {
        val assetPath = "$ASSET_ROOT/$abi/${transport.binaryName}"
        val fromAssets = runCatching { context.assets.open(assetPath) }.getOrNull()
        if (fromAssets != null) {
            return TorBinaryInstaller.streamLength(fromAssets)
        }
        val jarEntry = transport.jarEntryName ?: return null
        val fromJar = runCatching {
            TorPluggableTransports::class.java.getResourceAsStream("/$abi/$jarEntry")
        }.getOrNull() ?: return null
        return TorBinaryInstaller.streamLength(fromJar)
    }

    private fun installOne(context: Context, transport: Transport): File? {
        // Preferred: jniLibs binary in nativeLibraryDir (exec-allowed;
        // filesDir copies can be denied execve on modern Android).
        TorBinaryInstaller.bundledNativeLib(context, transport.nativeLibName)
            ?.let { return it }
        TorrcBuilder.binaryDir(context.filesDir).apply { mkdirs() }
        installedFile(context.filesDir, transport)?.let { file ->
            if (!isStale(context, transport, file)) return file
            // Stale: fall through and re-extract from the bundled source.
        }

        val target = File(TorrcBuilder.binaryDir(context.filesDir), transport.binaryName)
        for (abi in Build.SUPPORTED_ABIS) {
            // CI-built asset first (snowflake; also overrides jar obfs4).
            val assetPath = "$ASSET_ROOT/$abi/${transport.binaryName}"
            val fromAssets = runCatching { context.assets.open(assetPath) }.getOrNull()
            if (fromAssets != null) {
                if (TorBinaryInstaller.extractExecutable(fromAssets, target)) {
                    TorBinaryInstaller.writeMarker(
                        markerFile(context.filesDir, transport), abi, target.length()
                    )
                    return target
                }
                // Asset extraction failed: try the jar for the SAME abi
                // before moving on to the next ABI.
            }
            val jarEntry = transport.jarEntryName ?: continue
            val fromJar = runCatching {
                TorPluggableTransports::class.java.getResourceAsStream("/$abi/$jarEntry")
            }.getOrNull() ?: continue
            if (TorBinaryInstaller.extractExecutable(fromJar, target)) {
                TorBinaryInstaller.writeMarker(
                    markerFile(context.filesDir, transport), abi, target.length()
                )
                return target
            }
        }
        return null
    }
}
