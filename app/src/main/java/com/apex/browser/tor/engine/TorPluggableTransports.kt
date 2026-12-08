package com.apex.browser.tor.engine

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pluggable transports for the built-in tor daemon (Part 3): obfs4 and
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
        val jarEntryName: String?
    )

    val REGISTRY = listOf(
        Transport("obfs4", "obfs4proxy", "libobfs4proxy.so"),
        Transport("snowflake", "snowflake-client", null)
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
    suspend fun installAll(context: Context): Map<String, File> = withContext(Dispatchers.IO) {
        val result = mutableMapOf<String, File>()
        for (transport in REGISTRY) {
            installOne(context, transport)?.let { result[transport.name] = it }
        }
        result
    }

    private fun installOne(context: Context, transport: Transport): File? {
        TorrcBuilder.binaryDir(context.filesDir).apply { mkdirs() }
        installedFile(context.filesDir, transport)?.let { return it }

        val target = File(TorrcBuilder.binaryDir(context.filesDir), transport.binaryName)
        for (abi in Build.SUPPORTED_ABIS) {
            // CI-built asset first (snowflake; also overrides jar obfs4).
            val assetPath = "$ASSET_ROOT/$abi/${transport.binaryName}"
            val fromAssets = runCatching { context.assets.open(assetPath) }.getOrNull()
            if (fromAssets != null) {
                if (TorBinaryInstaller.extractExecutable(fromAssets, target)) {
                    return target
                }
                continue
            }
            val jarEntry = transport.jarEntryName ?: continue
            val fromJar = runCatching {
                TorPluggableTransports::class.java.getResourceAsStream("/$abi/$jarEntry")
            }.getOrNull() ?: continue
            if (TorBinaryInstaller.extractExecutable(fromJar, target)) {
                return target
            }
        }
        return null
    }
}
