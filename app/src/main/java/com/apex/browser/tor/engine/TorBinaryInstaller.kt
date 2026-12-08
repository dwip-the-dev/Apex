package com.apex.browser.tor.engine

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Installs the bundled tor binary from app assets
 * (`assets/tor/<abi>/tor`) into internal storage and marks it
 * executable. Part 1 ships the installer + supervisor; the tor binary
 * asset itself lands in Part 2 (CI cross-compile or vendored prebuilt —
 * see docs/TOR.md). Until then this reports [TorInstallResult.AssetMissing]
 * and the Orbot engine remains the working path.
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
            val assets = context.assets
            val available = assets.list(ASSET_ROOT)?.toSet() ?: emptySet()
            val abi = Build.SUPPORTED_ABIS.firstOrNull { it in available }
                ?: return@runCatching TorInstallResult.AssetMissing

            val dir = TorrcBuilder.binaryDir(context.filesDir).apply { mkdirs() }
            val target = TorrcBuilder.binaryFile(context.filesDir)
            val temp = File(dir, "tor.tmp")
            assets.open("$ASSET_ROOT/$abi/tor").use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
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
}
