package com.apex.browser.tor.engine

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.apex.browser.data.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * Owns the built-in tor daemon process lifecycle: writes torrc,
 * spawns `<filesDir>/tor/tor`, watches bootstrap progress over the
 * control port, and shuts it down cleanly. The tor binary ships in
 * the APK (see [TorBinaryInstaller]); this supervisor launches it
 * and owns every restart/stop generation so stale bootstrap watches
 * can never resurrect or clobber a newer run.
 *
 * Note: the built-in daemon and Orbot both want SOCKS 9050 /
 * ControlPort 9051. Run one or the other, not both.
 */
class TorProcessSupervisor(private val scope: CoroutineScope) {

    var state by mutableStateOf(TorEngineState())
        private set

    @Volatile
    private var process: Process? = null

    /** The in-flight start (spawn + bootstrap watch) job, if any. */
    @Volatile
    private var startJob: Job? = null

    /**
     * Bumped on every start/stop. Bootstrap-watch completions carrying
     * an older generation are ignored instead of overwriting the state
     * of a newer run (or of an explicit stop).
     */
    @Volatile
    private var generation: Int = 0

    private var controlClient: TorControlClient? = null

    val isRunning: Boolean
        get() = state.phase == TorEnginePhase.RUNNING && process?.isAlive == true

    /** True while a tor process exists and has not exited (any phase). */
    val hasLiveProcess: Boolean
        get() = process?.isAlive == true

    fun refreshInstalled(context: Context, force: Boolean = false) {
        val livePhase = state.phase == TorEnginePhase.RUNNING ||
            state.phase == TorEnginePhase.BOOTSTRAPPING ||
            state.phase == TorEnginePhase.STARTING
        if (livePhase) {
            // A live phase whose process died (and whose start job is
            // gone) is a failure, not a silent "installed" reset. While
            // the start job is still active the process may legitimately
            // not exist yet (spawn in flight), so leave it alone.
            if (process?.isAlive != true && startJob?.isActive != true) {
                state = state.copy(
                    phase = TorEnginePhase.FAILED,
                    message = "Built-in tor exited. ${readLogTail(context.filesDir)}".trim()
                )
            }
            return
        }
        // Never clobber a FAILED state with a plain installed/not-installed
        // reset: the failure message is the useful thing on screen.
        // Install/delete callers pass force=true: after a successful
        // install the binary exists again, after a delete it is gone
        // (removed-marker), and the plain reset is the truthful state.
        if (state.phase == TorEnginePhase.FAILED && !force) return
        state = if (TorBinaryInstaller.resolveBinary(context) != null) {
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
        if (startJob?.isActive == true) return
        val filesDir = context.filesDir
        // Resolve the exec-allowed binary (nativeLibraryDir preferred;
        // exec from filesDir is denied on modern Android, error=13).
        val torBinary = TorBinaryInstaller.resolveBinary(context)
        if (torBinary == null) {
            state = TorEngineState(
                phase = TorEnginePhase.NOT_INSTALLED,
                message = "Built-in tor not installed yet — tap Install built-in tor"
            )
            return
        }
        val gen = ++generation
        state = TorEngineState(
            phase = TorEnginePhase.STARTING,
            message = "Starting built-in tor…"
        )
        startJob = scope.launch {
            var missingNote = ""
            runCatching {
                withContext(Dispatchers.IO) {
                    val dataDir = TorrcBuilder.dataDir(filesDir).apply { mkdirs() }
                    val log = TorrcBuilder.logFile(filesDir)
                    log.parentFile?.mkdirs()
                    // Truncate an oversize log before spawn so the tail
                    // reader (and disk) stay bounded across restarts.
                    if (log.isFile && log.length() > MAX_LOG_BYTES) {
                        log.writeText("")
                    }
                    // Re-check the removed-marker here, not only at
                    // start() entry: a Settings delete may have begun
                    // (and written the marker first) while this start
                    // was queued or preparing.
                    if (TorBinaryInstaller.isRemoved(filesDir)) {
                        if (gen == generation) {
                            state = TorEngineState(
                                phase = TorEnginePhase.NOT_INSTALLED,
                                message = "Built-in tor not installed yet — tap Install built-in tor"
                            )
                        }
                        throw CancellationException("built-in tor deleted")
                    }
                    // Reap a stale tor left holding the SOCKS/control
                    // ports by a previous Apex process that died without
                    // shutdownAndWait (its child is reparented and keeps
                    // running). Only a control port that AUTHENTICATEs
                    // with OUR cookie file is ours to shut down —
                    // TorControlClient sends SIGNAL only after a
                    // successful AUTH, so an Orbot/other tor answering
                    // on the port is left alone. Bounded wait for exit.
                    val staleClient = TorControlClient(
                        port = TorrcBuilder.controlPortFor(settings.torSocksPort),
                        cookieFile = { TorrcBuilder.controlCookieFile(filesDir) }
                    )
                    if (staleClient.bootstrapProgress() != null) {
                        staleClient.signalShutdown()
                        val reapDeadline = System.nanoTime() +
                            STALE_REAP_TIMEOUT_MS * 1_000_000L
                        while (System.nanoTime() < reapDeadline) {
                            delay(100)
                            if (staleClient.bootstrapProgress() == null) break
                        }
                    }
                    // Install pluggable transports tor will spawn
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
                    val removedWhilePreparing = TorBinaryInstaller.isRemoved(filesDir)
                    if (gen != generation || removedWhilePreparing) {
                        // Stopped (or superseded, or deleted) while
                        // preparing: do not spawn.
                        if (removedWhilePreparing && gen == generation) {
                            state = TorEngineState(
                                phase = TorEnginePhase.NOT_INSTALLED,
                                message = "Built-in tor not installed yet — tap Install built-in tor"
                            )
                        }
                        throw CancellationException(
                            if (removedWhilePreparing) {
                                "built-in tor deleted"
                            } else {
                                "tor start superseded"
                            }
                        )
                    }
                    val builder = ProcessBuilder(
                        torBinary.absolutePath,
                        "-f", torrc.absolutePath
                    )
                    builder.directory(dataDir)
                    builder.redirectErrorStream(true)
                    builder.redirectOutput(log)
                    val spawned = builder.start()
                    process = spawned
                    if (gen != generation) {
                        // Stopped while spawning: don't leave an orphan
                        // tor holding the ports — destroy AND wait for
                        // it, so a following start cannot race a dying
                        // process for the SOCKS/control bind.
                        runCatching { spawned.destroy() }
                        runCatching { spawned.waitFor(2, TimeUnit.SECONDS) }
                        if (spawned.isAlive) {
                            runCatching { spawned.destroyForcibly() }
                            runCatching { spawned.waitFor(2, TimeUnit.SECONDS) }
                        }
                        if (process === spawned) process = null
                        throw CancellationException("tor start superseded")
                    }
                    // Exit watcher: awaitBootstrap only watches until
                    // RUNNING. Without this, a tor that exits later
                    // left the UI claiming Connected indefinitely
                    // (nothing re-ran refreshInstalled). The
                    // generation/process identity checks keep
                    // intentional stops — which bump the generation
                    // before destroying the process — from being
                    // reported as failures.
                    scope.launch(Dispatchers.IO) {
                        runCatching { spawned.waitFor() }
                        if (gen == generation && process === spawned) {
                            state = state.copy(
                                phase = TorEnginePhase.FAILED,
                                message = "Built-in tor exited. ${readLogTail(filesDir)}".trim()
                            )
                        }
                    }
                }
                controlClient = TorControlClient(
                    port = TorrcBuilder.controlPortFor(settings.torSocksPort),
                    cookieFile = { TorrcBuilder.controlCookieFile(filesDir) }
                )
                if (gen != generation) return@launch
                state = TorEngineState(
                    phase = TorEnginePhase.BOOTSTRAPPING,
                    bootstrapPercent = 0,
                    message = "Waiting for tor bootstrap…$missingNote",
                    socksEndpoint = "${settings.torSocksHost}:${settings.torSocksPort}"
                )
                awaitBootstrap(filesDir, missingNote, gen)
            }.onFailure { error ->
                if (error is CancellationException) throw error
                if (gen == generation) {
                    state = TorEngineState(
                        phase = TorEnginePhase.FAILED,
                        message = error.message ?: error.javaClass.simpleName
                    )
                }
            }
        }
    }

    private suspend fun awaitBootstrap(filesDir: File, missingNote: String = "", gen: Int) {
        val client = controlClient ?: return
        val deadline = System.nanoTime() + BOOTSTRAP_TIMEOUT_MS * 1_000_000L
        var lastPercent = -1
        while (System.nanoTime() < deadline) {
            if (gen != generation) return // stale watch: stop() superseded us
            val alive = process?.isAlive == true
            if (!alive) {
                if (gen != generation) return
                val tail = readLogTail(filesDir)
                state = state.copy(
                    phase = TorEnginePhase.FAILED,
                    message = "tor exited early. $tail".trim()
                )
                return
            }
            val progress = client.bootstrapProgress()
            if (gen != generation) return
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
        if (gen != generation) return
        // Bootstrap timed out: kill the process instead of leaving a
        // half-bootstrapped tor holding the SOCKS/control ports, and
        // wait for it to actually die before reporting FAILED (a
        // merely signalled process can still hold the ports when the
        // user immediately taps Start again).
        destroyProcessAndWait()
        if (gen != generation) return
        state = state.copy(
            phase = TorEnginePhase.FAILED,
            bootstrapPercent = lastPercent.coerceAtLeast(0),
            message = "Tor did not finish bootstrapping in time — check bridges/network"
        )
    }

    /** Rotates to a fresh circuit (new exit) via the control port. */
    suspend fun newCircuit(): Boolean {
        val ok = controlClient?.signalNewNym() ?: false
        if (ok) {
            state = state.copy(
                message = "New circuit requested. Test again to see the new exit IP."
            )
        }
        return ok
    }

    fun stop() {
        // Capture the run being stopped synchronously. The teardown then
        // works only on that generation/process: it must never cancel a
        // newer start or kill a process spawned after this call.
        val gen = ++generation
        val job = startJob
        val target = process
        startJob = null
        job?.cancel()
        if (target == null && job == null) {
            state = state.copy(phase = TorEnginePhase.STOPPED, bootstrapPercent = 0)
            return
        }
        scope.launch(Dispatchers.IO) {
            runCatching { controlClient?.signalShutdown() }
            if (target != null) {
                delay(300)
                runCatching { target.destroy() }
                runCatching { target.waitFor(3, TimeUnit.SECONDS) }
                if (target.isAlive) {
                    runCatching { target.destroyForcibly() }
                    runCatching { target.waitFor(2, TimeUnit.SECONDS) }
                }
            }
            if (process === target) process = null
            // Only claim STOPPED when no newer start/stop superseded this.
            if (gen == generation) {
                state = TorEngineState(
                    phase = TorEnginePhase.STOPPED,
                    message = "Built-in tor stopped"
                )
            }
        }
    }

    /**
     * Cleanly shuts the daemon down and waits for it to exit: asks tor
     * over the control port first, then destroys the process (forcibly
     * if needed). Runs on Dispatchers.IO; bumps the generation and
     * cancels any bootstrap watch so nothing resurrects the run.
     */
    suspend fun shutdownAndWait() {
        val gen = ++generation
        val job = startJob
        startJob = null
        if (job != null && job != kotlinx.coroutines.currentCoroutineContext()[Job]) {
            job.cancel()
        }
        withContext(Dispatchers.IO) {
            val running = process
            runCatching { controlClient?.signalShutdown() }
            if (running != null) {
                delay(300)
                runCatching { running.destroy() }
                runCatching { running.waitFor(3, TimeUnit.SECONDS) }
                if (running.isAlive) {
                    runCatching { running.destroyForcibly() }
                    runCatching { running.waitFor(2, TimeUnit.SECONDS) }
                }
            }
            if (process === running) process = null
        }
        // Only claim STOPPED if no newer start/stop superseded this
        // shutdown while it was suspending in IO: unconditionally
        // writing STOPPED here clobbered a fresh STARTING/BOOTSTRAPPING
        // run (and left its process running under a stopped state).
        if (gen == generation) {
            state = TorEngineState(
                phase = TorEnginePhase.STOPPED,
                message = "Built-in tor stopped"
            )
        }
    }

    /** Destroys the current process and waits (on IO) for it to exit. */
    private suspend fun destroyProcessAndWait() {
        val running = process ?: return
        withContext(Dispatchers.IO) {
            runCatching { running.destroy() }
            runCatching { running.waitFor(2, TimeUnit.SECONDS) }
            if (running.isAlive) {
                runCatching { running.destroyForcibly() }
                runCatching { running.waitFor(2, TimeUnit.SECONDS) }
            }
        }
        if (process === running) process = null
    }

    /** Last ~3 lines of the tor log, reading only the final 8 KB. */
    private fun readLogTail(filesDir: File): String {
        val log = TorrcBuilder.logFile(filesDir)
        if (!log.isFile) return ""
        return runCatching {
            val length = log.length()
            val toRead = minOf(length, LOG_TAIL_BYTES)
            val bytes = ByteArray(toRead.toInt())
            RandomAccessFile(log, "r").use { raf ->
                raf.seek(length - toRead)
                raf.readFully(bytes)
            }
            bytes.toString(Charsets.UTF_8)
                .lines()
                .takeLast(3)
                .joinToString(" · ")
                .trim()
        }.getOrDefault("")
    }

    private companion object {
        const val STALE_REAP_TIMEOUT_MS = 3_000L
        const val BOOTSTRAP_TIMEOUT_MS = 180_000L
        const val BOOTSTRAP_POLL_MS = 1_500L
        const val LOG_TAIL_BYTES = 8_192L
        const val MAX_LOG_BYTES = 2L * 1024 * 1024
    }
}
