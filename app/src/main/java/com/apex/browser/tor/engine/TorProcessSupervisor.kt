package com.apex.browser.tor.engine

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.apex.browser.data.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Owns the built-in tor daemon process lifecycle: writes torrc,
 * spawns `<filesDir>/tor/tor`, watches bootstrap progress over the
 * control port, and shuts it down cleanly. Part 1 of the bundled
 * engine — the tor binary asset arrives in Part 2, at which point
 * this supervisor starts it unchanged.
 *
 * Note: the built-in daemon and Orbot both want SOCKS 9050 /
 * ControlPort 9051. Run one or the other, not both.
 */
class TorProcessSupervisor(private val scope: CoroutineScope) {

    var state by mutableStateOf(TorEngineState())
        private set

    @Volatile
    private var process: Process? = null

    private var controlClient: TorControlClient? = null

    val isRunning: Boolean
        get() = state.phase == TorEnginePhase.RUNNING && process?.isAlive == true

    fun refreshInstalled(context: Context) {
        if (state.phase == TorEnginePhase.RUNNING || state.phase == TorEnginePhase.BOOTSTRAPPING) {
            return
        }
        state = if (TorBinaryInstaller.isInstalled(context.filesDir)) {
            state.copy(phase = TorEnginePhase.STOPPED, message = "Built-in tor installed")
        } else {
            state.copy(
                phase = TorEnginePhase.NOT_INSTALLED,
                message = "Built-in tor not installed yet — tap Install built-in tor"
            )
        }
    }

    fun start(context: Context, settings: AppSettings) {
        if (process?.isAlive == true) return
        val filesDir = context.filesDir
        if (!TorBinaryInstaller.isInstalled(filesDir)) {
            state = TorEngineState(
                phase = TorEnginePhase.NOT_INSTALLED,
                message = "Built-in tor not installed yet — tap Install built-in tor"
            )
            return
        }
        scope.launch {
            var missingNote = ""
            runCatching {
                withContext(Dispatchers.IO) {
                    val dataDir = TorrcBuilder.dataDir(filesDir).apply { mkdirs() }
                    val log = TorrcBuilder.logFile(filesDir)
                    log.parentFile?.mkdirs()
                    // Part 3: install pluggable transports tor will spawn
                    // for the configured bridges (obfs4/snowflake).
                    val neededTransports = com.apex.browser.tor.TorConfig
                        .bridgeTransports(settings.torBridgeLines)
                    val installedTransports = TorPluggableTransports.installAll(context)
                    val missing = neededTransports - installedTransports.keys
                    if (missing.isNotEmpty()) {
                        missingNote = " (missing transport binary: ${missing.joinToString()})"
                    }
                    val clientTransports = installedTransports
                        .filterKeys { it in neededTransports }
                        .mapValues { it.value.absolutePath }
                    val torrc = TorrcBuilder.torrcFile(filesDir)
                    torrc.writeText(
                        TorrcBuilder.build(
                            TorrcBuilder.Request(
                                dataDirectory = dataDir,
                                socksHost = settings.torSocksHost,
                                socksPort = settings.torSocksPort,
                                bridgeLines = settings.torBridgeLines,
                                isolatePerSite = settings.torIsolatePerSite,
                                logFile = log,
                                clientTransports = clientTransports
                            )
                        )
                    )
                    val builder = ProcessBuilder(
                        TorrcBuilder.binaryFile(filesDir).absolutePath,
                        "-f", torrc.absolutePath
                    )
                    builder.directory(dataDir)
                    builder.redirectErrorStream(true)
                    builder.redirectOutput(log)
                    process = builder.start()
                }
                controlClient = TorControlClient(
                    cookieFile = { TorrcBuilder.controlCookieFile(filesDir) }
                )
                state = TorEngineState(
                    phase = TorEnginePhase.BOOTSTRAPPING,
                    bootstrapPercent = 0,
                    message = "Waiting for tor bootstrap…$missingNote",
                    socksEndpoint = "${settings.torSocksHost}:${settings.torSocksPort}"
                )
                awaitBootstrap(filesDir, missingNote)
            }.onFailure { error ->
                state = TorEngineState(
                    phase = TorEnginePhase.FAILED,
                    message = error.message ?: error.javaClass.simpleName
                )
            }
        }
    }

    private suspend fun awaitBootstrap(filesDir: File, missingNote: String = "") {
        val client = controlClient ?: return
        val deadline = System.nanoTime() + BOOTSTRAP_TIMEOUT_MS * 1_000_000L
        var lastPercent = -1
        while (System.nanoTime() < deadline) {
            val alive = process?.isAlive == true
            if (!alive) {
                val tail = runCatching {
                    TorrcBuilder.logFile(filesDir)
                        .readLines()
                        .takeLast(3)
                        .joinToString(" · ")
                }.getOrDefault("")
                state = state.copy(
                    phase = TorEnginePhase.FAILED,
                    message = "tor exited early. $tail".trim()
                )
                return
            }
            val progress = client.bootstrapProgress()
            if (progress != null && progress != lastPercent) {
                lastPercent = progress
                if (progress >= 100) {
                    state = TorEngineState(
                        phase = TorEnginePhase.RUNNING,
                        bootstrapPercent = 100,
                        message = "Built-in tor connected",
                        socksEndpoint = state.socksEndpoint
                    )
                    return
                }
                state = state.copy(
                    phase = TorEnginePhase.BOOTSTRAPPING,
                    bootstrapPercent = progress,
                    message = "Bootstrapping Tor… $progress%$missingNote"
                )
            }
            delay(BOOTSTRAP_POLL_MS)
        }
        state = state.copy(
            phase = TorEnginePhase.FAILED,
            bootstrapPercent = lastPercent.coerceAtLeast(0),
            message = "Tor did not finish bootstrapping in time — check bridges/network"
        )
    }

    /** Rotates to a fresh circuit (new exit) via the control port. */
    fun newCircuit() {
        scope.launch {
            val ok = controlClient?.signalNewNym() ?: false
            state = state.copy(
                message = if (ok) {
                    "New circuit requested. Test again to see the new exit IP."
                } else {
                    "Could not reach the built-in tor control port"
                }
            )
        }
    }

    fun stop() {
        val running = process ?: run {
            state = state.copy(phase = TorEnginePhase.STOPPED, bootstrapPercent = 0)
            return
        }
        scope.launch {
            controlClient?.signalShutdown()
            delay(300)
            runCatching { running.destroy() }
            runCatching { running.waitFor(3, TimeUnit.SECONDS) }
            if (running.isAlive) {
                runCatching { running.destroyForcibly() }
            }
            process = null
            state = TorEngineState(
                phase = TorEnginePhase.STOPPED,
                message = "Built-in tor stopped"
            )
        }
    }

    private companion object {
        const val BOOTSTRAP_TIMEOUT_MS = 180_000L
        const val BOOTSTRAP_POLL_MS = 1_500L
    }
}
