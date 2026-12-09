package com.apex.browser.tor.engine

/** Which daemon provides Tor: the external Orbot app, or Apex's built-in tor. */
object TorEngineSource {
    const val ORBOT = "orbot"
    const val BUILTIN = "builtin"

    val ALL = listOf(ORBOT, BUILTIN)
}

enum class TorEnginePhase {
    NOT_INSTALLED,
    STOPPED,
    STARTING,
    BOOTSTRAPPING,
    RUNNING,
    FAILED
}

/** Live state of the built-in tor daemon (see [TorProcessSupervisor]). */
data class TorEngineState(
    val phase: TorEnginePhase = TorEnginePhase.STOPPED,
    /** Tor bootstrap completion 0..100 while starting/bootstrapping. */
    val bootstrapPercent: Int = 0,
    val message: String = "",
    /** "host:port" the daemon's SOCKS listener is bound to, when running. */
    val socksEndpoint: String? = null
)

/**
 * Install/copy progress: (bytesCopied, bytesTotal). The bundled binary
 * ships in the APK, so this is local extracting/preparing progress,
 * never a network download. bytesTotal is -1 when the source length is
 * unknown (e.g. a jar resource stream), in which case no percentage can
 * be shown honestly.
 */
typealias TorInstallProgress = (bytesCopied: Long, bytesTotal: Long) -> Unit

/** Result of copying a bundled tor binary into app storage. */
sealed interface TorInstallResult {
    data class Installed(val binaryPath: String, val bytes: Long, val abi: String) : TorInstallResult
    /** No tor binary for this device's ABI is bundled in this build yet. */
    data object AssetMissing : TorInstallResult
    data class Failed(val message: String) : TorInstallResult
}
