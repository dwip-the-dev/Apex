package com.apex.browser.tor

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.apex.browser.data.AppSettings
import com.apex.browser.data.PreferencesRepository
import com.apex.browser.tor.engine.TorBinaryInstaller
import com.apex.browser.tor.engine.TorEngineSource
import com.apex.browser.tor.engine.TorEngineState
import com.apex.browser.tor.engine.TorInstallResult
import com.apex.browser.tor.engine.TorProcessSupervisor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.system.exitProcess

/**
 * Owns all Tor-engine state and actions for the browser UI: engine
 * on/off, the SOCKS endpoint, Orbot control, connection testing, and
 * the process restart that applies new Gecko proxy preferences.
 * MainViewModel stays a thin host — the UI talks to this controller.
 */
class TorController(
    private val prefs: PreferencesRepository,
    private val scope: CoroutineScope,
    private val currentSettings: () -> AppSettings,
    private val appliedSnapshot: () -> TorApplied,
    private val toast: (String) -> Unit,
    /** Pushes the latest Tor config to the Shield extension (proxy/isolation). */
    private val pushTorConfig: () -> Unit = {},
    /** Built-in tor daemon host; null when unavailable. */
    private val builtinSupervisor: TorProcessSupervisor? = null
) {
    var orbotInstalled by mutableStateOf(false)
        private set
    var testing by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf<String?>(null)
        private set
    var exitIp by mutableStateOf<String?>(null)
        private set
    var confirmed by mutableStateOf(false)
        private set

    /**
     * Bumped whenever the SOCKS endpoint or engine selection changes
     * (or a new test starts), so a slow in-flight test for the old
     * endpoint can never overwrite the status of the new one.
     */
    private var testGeneration: Int = 0

    /** " — restart built-in tor to apply" while the daemon is alive. */
    private fun builtinRestartHint(): String =
        if (builtinSupervisor?.hasLiveProcess == true) {
            " — restart built-in tor to apply"
        } else {
            ""
        }

    private fun invalidateTest() {
        testGeneration++
        testing = false
    }

    /** True when this process's GeckoView was started with Tor routing. */
    fun routingApplied(): Boolean = appliedSnapshot().enabled

    /** True when the Tor settings differ from what this process is running. */
    fun restartPending(): Boolean {
        val s = currentSettings()
        val a = appliedSnapshot()
        if (s.torEnabled != a.enabled) return true
        return s.torEnabled && (s.torSocksHost != a.socksHost || s.torSocksPort != a.socksPort)
    }

    fun refreshOrbot(context: Context) {
        orbotInstalled = OrbotController.isOrbotInstalled(context)
    }

    fun setEnabled(value: Boolean, context: Context) {
        invalidateTest()
        scope.launch {
            prefs.setTorEnabled(value)
            pushTorConfig()
            confirmed = false
            exitIp = null
            statusMessage = null
            // Auto-pack: with the built-in daemon selected, enabling Tor
            // installs (extracted-fallback path; jniLibs is instant) and
            // starts tor right away — no manual Install/Start taps, the
            // same flow as Tor Browser. Gecko routing still needs the
            // restart, but the daemon + Test button work immediately.
            if (value &&
                currentSettings().torEngineSource == TorEngineSource.BUILTIN
            ) {
                if (TorBinaryInstaller.resolveBinary(context) == null) {
                    TorBinaryInstaller.install(context)
                }
                builtinSupervisor?.start(context, currentSettings())
            }
        }
        refreshOrbot(context)
        toast(
            if (value) {
                if (currentSettings().torEngineSource == TorEngineSource.BUILTIN) {
                    "Tor engine on — built-in tor starting; restart Apex to apply routing"
                } else {
                    "Tor engine on — start Orbot, then restart Apex to apply routing"
                }
            } else {
                "Tor engine off — restart Apex to return to a direct connection"
            }
        )
    }

    fun setSocks(hostRaw: String, portRaw: String) {
        val host = TorConfig.normalizeHost(hostRaw)
        val port = TorConfig.normalizePort(portRaw)
        if (host == null || port == null) {
            toast("Enter a valid SOCKS host and a port between 1 and 65535")
            return
        }
        invalidateTest()
        scope.launch {
            prefs.setTorSocks(host, port)
            pushTorConfig()
        }
        confirmed = false
        exitIp = null
        statusMessage = null
        toast("Tor proxy set to $host:$port — restart Apex to apply")
    }

    fun saveBridgeLines(raw: String) {
        val normalized = TorConfig.normalizeBridgeLines(raw)
        if (normalized == null) {
            toast("Those don't look like bridge lines — expected e.g. “obfs4 1.2.3.4:443 <fingerprint> cert=…”")
            return
        }
        scope.launch { prefs.setTorBridgeLines(normalized) }
        val count = normalized.lines().count { it.isNotBlank() }
        toast(
            if (normalized.isEmpty()) {
                "Bridge lines cleared" + builtinRestartHint()
            } else {
                "Saved $count bridge line(s) — copy them into Orbot, or use the torrc snippet" +
                    builtinRestartHint()
            }
        )
    }

    /**
     * Copies bridge lines so they can be pasted into Orbot. Prefers
     * [text] when given (the settings card passes its unsaved draft),
     * otherwise the saved lines.
     */
    fun copyBridgeLines(context: Context, text: String? = null) {
        val lines = (text ?: currentSettings().torBridgeLines).trim()
        if (lines.isEmpty()) {
            toast("No bridge lines saved yet — paste some first")
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("tor bridges", lines))
        toast("Bridge lines copied — paste them in Orbot → Settings → Bridges")
    }

    /**
     * Per-site circuit isolation: the Shield extension tags each site's
     * requests with its own SOCKS identity so Tor builds separate
     * circuits per site. Applies immediately (no restart) when the
     * extension proxy API is available; otherwise it is a no-op and
     * traffic stays on the global SOCKS route.
     */
    fun setIsolatePerSite(value: Boolean) {
        scope.launch {
            prefs.setTorIsolatePerSite(value)
            pushTorConfig()
        }
        toast(
            if (value) {
                "Per-site circuit isolation on (experimental)" + builtinRestartHint()
            } else {
                "Per-site circuit isolation off" + builtinRestartHint()
            }
        )
    }

    /** Silently asks Orbot to start Tor (used when Apex launches on Tor). */
    fun autoStartOrbot(context: Context) {
        refreshOrbot(context)
        if (orbotInstalled) {
            OrbotController.requestTorStart(context)
        }
    }

    fun setEngineSource(value: String, context: Context) {
        scope.launch { prefs.setTorEngineSource(value) }
        if (value == TorEngineSource.BUILTIN) {
            builtinSupervisor?.refreshInstalled(context)
            toast("Built-in tor selected — install/start it below (Orbot stays available)")
        } else {
            toast("Orbot selected as the Tor daemon")
        }
    }

    /** Live state of the built-in daemon, when a supervisor exists. */
    fun builtinState(): TorEngineState? = builtinSupervisor?.state

    fun installBuiltinTor(context: Context) {
        scope.launch {
            when (val result = TorBinaryInstaller.install(context)) {
                is TorInstallResult.Installed ->
                    toast("Built-in tor installed (${result.abi}, ${result.bytes / 1024} KB)")
                TorInstallResult.AssetMissing ->
                    toast("No built-in tor binary for this device — use Orbot")
                is TorInstallResult.Failed ->
                    toast("Built-in tor install failed: ${result.message}")
            }
            builtinSupervisor?.refreshInstalled(context)
        }
    }

    fun startBuiltinTor(context: Context) {
        val supervisor = builtinSupervisor ?: run {
            toast("Built-in tor engine unavailable")
            return
        }
        supervisor.start(context, currentSettings())
        toast("Starting built-in tor…")
    }

    fun stopBuiltinTor() {
        builtinSupervisor?.stop()
    }

    fun refreshBuiltin(context: Context) {
        builtinSupervisor?.refreshInstalled(context)
    }

    fun startOrbot(context: Context) {
        refreshOrbot(context)
        if (!orbotInstalled) {
            toast("Orbot is not installed — opening its store page")
            if (!OrbotController.openStorePage(context)) {
                toast("Install Orbot (org.torproject.android) to use Tor")
            }
            return
        }
        val sent = OrbotController.requestTorStart(context)
        statusMessage = if (sent) {
            "Tor start requested in Orbot. Wait until Orbot says Connected, then test."
        } else {
            "Open Orbot and tap Start, then come back and test."
        }
        toast(if (sent) "Asked Orbot to start Tor" else "Open Orbot to start Tor")
    }

    fun openOrbot(context: Context) {
        refreshOrbot(context)
        if (!OrbotController.openOrbot(context) && !OrbotController.openStorePage(context)) {
            toast("Install Orbot (org.torproject.android) to use Tor")
        }
    }

    /** Rotates to a fresh Tor circuit (new exit node/IP). */
    fun newCircuit(context: Context) {
        // Built-in daemon: NEWNYM goes over its own control port.
        if (currentSettings().torEngineSource == TorEngineSource.BUILTIN) {
            val supervisor = builtinSupervisor
            // Allowed while the process is alive, including while it is
            // still bootstrapping (control port may already answer).
            if (supervisor == null || !supervisor.hasLiveProcess) {
                toast("Built-in tor is not running — start it first")
                return
            }
            scope.launch {
                val ok = supervisor.newCircuit()
                confirmed = false
                exitIp = null
                statusMessage = if (ok) {
                    "New circuit requested. Test again to see the new exit IP."
                } else {
                    "Could not reach the built-in tor control port"
                }
                toast(if (ok) "Requested a new Tor circuit" else "Could not reach built-in tor")
            }
            return
        }
        refreshOrbot(context)
        if (!orbotInstalled) {
            toast("Orbot is not installed — install it to use Tor circuits")
            return
        }
        val sent = OrbotController.requestNewCircuit(context)
        statusMessage = if (sent) {
            "New circuit requested. Test again to see the new exit IP."
        } else {
            "Open Orbot to build a new circuit."
        }
        toast(if (sent) "Requested a new Tor circuit" else "Open Orbot for a new circuit")
        confirmed = false
        exitIp = null
    }

    fun testConnection() {
        if (testing) return
        val s = currentSettings()
        // Capture the endpoint + generation this test belongs to; a
        // completion for a superseded endpoint is dropped, not applied.
        val host = s.torSocksHost
        val port = s.torSocksPort
        val gen = ++testGeneration
        testing = true
        confirmed = false
        exitIp = null
        statusMessage = "Testing $host:$port…"
        scope.launch {
            val result = TorSocksClient.testSocks(host, port)
            if (gen != testGeneration) return@launch // stale: endpoint changed mid-test
            testing = false
            val now = currentSettings()
            if (now.torSocksHost != host || now.torSocksPort != port) return@launch
            confirmed = result.torConfirmed
            exitIp = result.exitIp
            statusMessage = listOfNotNull(
                result.message,
                result.exitIp?.let { "Exit IP: $it" }
            ).joinToString(" · ")
        }
    }

    /**
     * Restarts the process so GeckoView picks up new network-engine
     * prefs. The caller persists tab state first (MainViewModel).
     */
    fun restart(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        // Stop the built-in daemon first so it isn't orphaned holding
        // SOCKS/control ports across the process restart.
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(3_000) { builtinSupervisor?.shutdownAndWait() }
        }
        val pending = PendingIntent.getActivity(
            context,
            RESTART_REQUEST_CODE,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val triggerAt = System.currentTimeMillis() + 300
        // Relaunch via a detached shell first: inexact alarms proved
        // unreliable on-device (did not fire within 35s+). The shell
        // outlives this process and starts the new instance after exit.
        runCatching {
            val component = launch.component?.flattenToString()
            if (component != null) {
                ProcessBuilder("sh", "-c", "sleep 1; am start -n $component")
                    .redirectErrorStream(true)
                    .start()
            }
        }
        try {
            // set() is inexact/batched and may not fire for minutes on
            // this device (verified); prefer exact-and-allow-while-idle
            // when permitted, else allow-while-idle inexact.
            val exactAllowed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                alarm?.canScheduleExactAlarms() == true
            if (exactAllowed) {
                alarm!!.setExactAndAllowWhileIdle(AlarmManager.RTC, triggerAt, pending)
            } else {
                alarm?.setAndAllowWhileIdle(AlarmManager.RTC, triggerAt, pending)
            }
        } catch (e: SecurityException) {
            alarm?.set(AlarmManager.RTC, triggerAt, pending)
        }
        exitProcess(0)
    }

    private companion object {
        const val RESTART_REQUEST_CODE = 4242
    }
}
