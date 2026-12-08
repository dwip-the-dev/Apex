package com.apex.browser.tor.engine

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Installs the bundled tor binary into internal storage and marks it
 * executable. Sources, in order:
 *  1. app assets `tor/<abi>/tor` (custom/CI-built tor), then
 *  2. the `org.briarproject:tor-android` jar resource
 *     `/<abi>/libtor.so` (Part 2: Guardian Project tor 0.4.8 PIE
 *     executable, statically linked except system libs).
 */
object TorBinaryInstaller {

    private const val ASSET_ROOT = "tor"
    private const val MARKER_NAME = "tor.version"

    fun isInstalled(filesDir: File): Boolean {
        val binary = TorrcBuilder.binaryFile(filesDir)
        return binary.isFile && binary.length() > 0 && binary.canExecute()
    }

    suspend fun install(context: Context): TorInstallResult = withContext(Dispatchers.IO) {
        runCatching {
            val assetAbis = context.assets.list(ASSET_ROOT)?.toSet() ?: emptySet()
            val abi = Build.SUPPORTED_ABIS.firstOrNull { candidate ->
                candidate in assetAbis || hasJarBinary(candidate)
            } ?: return@runCatching TorInstallResult.AssetMissing

            val dir = TorrcBuilder.binaryDir(context.filesDir).apply { mkdirs() }
            val target = TorrcBuilder.binaryFile(context.filesDir)
            val temp = File(dir, "tor.tmp")
            val input = if (abi in assetAbis) {
                context.assets.open("$ASSET_ROOT/$abi/tor")
            } else {
                openJarBinary(abi)
            } ?: return@runCatching TorInstallResult.AssetMissing
            input.use { stream ->
                temp.outputStream().use { output -> stream.copyTo(output) }
            }
            if (!temp.setExecutable(true, false)) {
                temp.delete()
                return@runCatching TorInstallResult.Failed("Could not make tor executable")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            val bytes = target.length()
            File(dir, MARKER_NAME).writeText("$abi\n$bytes\n${System.currentTimeMillis()}\n")
            TorInstallResult.Installed(target.absolutePath, bytes, abi)
        }.getOrElse { error ->
            TorInstallResult.Failed(error.message ?: error.javaClass.simpleName)
        }
    }

    private fun hasJarBinary(abi: String): Boolean =
        runCatching {
            openJarBinary(abi)?.use { it.read() >= 0 }
        }.getOrDefault(false)

    private fun openJarBinary(abi: String) =
        TorBinaryInstaller::class.java.getResourceAsStream("/$abi/libtor.so")
}
