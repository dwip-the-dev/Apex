package com.apex.browser

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.apex.browser.apexInternal.ApexPage
import com.apex.browser.apexInternal.apexPageFor
import com.apex.browser.apexInternal.canonicalApexUrl
import com.apex.browser.ui.BrowserScreen
import com.apex.browser.ui.MainViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Notification denial is harmless. */ }

    private val sitePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.onSitePermissionsResult(result)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        preferSmoothestDisplay()

        setContent {
            // Hide the system bars for fullscreen video, restore them on exit.
            LaunchedEffect(viewModel.isFullscreen) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                if (viewModel.isFullscreen) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }

            // Forward website camera/mic/location requests to the system dialog.
            LaunchedEffect(viewModel.sitePermissions) {
                viewModel.sitePermissions?.let { permissions ->
                    sitePermissionLauncher.launch(permissions)
                }
            }

            BrowserScreen(
                viewModel = viewModel,
                onExit = { finish() }
            )
        }

        requestNotificationPermissionIfNeeded()
        // Only handle the launch intent on a fresh create: on recreation
        // (rotation/process restore) the same intent is still set and
        // re-handling it would reload VIEW urls / re-pop panels.
        if (savedInstanceState == null) {
            handleIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Under memory pressure, sleep background tabs instead of risking
        // Android killing the whole browser process.
        // TRIM_MEMORY_UI_HIDDEN simply means the UI went to the background —
        // that is not memory pressure. Only discard under a real low-memory
        // signal.
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            viewModel.discardBackgroundTabs()
        }
    }

    /**
     * Asks the window for the panel's highest refresh-rate mode (120 Hz on
     * capable devices) so Compose animations render at full frame rate.
     * Devices without a faster mode are unaffected.
     */
    @Suppress("DEPRECATION") // defaultDisplay needs API<30 fallback path below via SDK guard; window.display unresolved in this stub set
    private fun preferSmoothestDisplay() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val modes = windowManager.defaultDisplay.supportedModes
            val best = modes.maxByOrNull { it.refreshRate } ?: return
            val attrs = window.attributes
            attrs.preferredDisplayModeId = best.modeId
            window.attributes = attrs
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun handleIntent(intent: Intent?) {
        // The downloads-panel extra is only ever sent by our own
        // immutable notification PendingIntent (ACTION_MAIN, explicit
        // component). Honor it only on that shape of intent instead of
        // trusting the extra on any intent an other app cares to send
        // to this exported activity.
        if (intent?.action == Intent.ACTION_MAIN &&
            intent.component?.className == MainActivity::class.java.name &&
            intent.getBooleanExtra("com.apex.browser.OPEN_DOWNLOADS", false)
        ) {
            viewModel.requestDownloadsPanel()
            // Consume the flag so a recreated activity holding this same
            // intent cannot pop the panel again.
            intent.removeExtra("com.apex.browser.OPEN_DOWNLOADS")
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.dataString ?: return
            // Deep links are attacker-controlled (any app, and any web
            // page via a BROWSABLE intent). Reject whitespace/control
            // characters anywhere in the URL: Android Uri retains them,
            // but Gecko's URL parser strips tab/LF/CR, so a link like
            // "http://trusted.example\n@evil.example/" would be checked
            // against one host and loaded from another.
            if (data.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) {
                return
            }
            // Only web and internal schemes may arrive via deep links;
            // file:, javascript:, data: and friends are refused here.
            val scheme = data.substringBefore(':').lowercase()
            when (scheme) {
                "http", "https" -> {
                    // Require a real authority with a host, and refuse
                    // userinfo ("https://trusted.example@evil.example/"
                    // is the oldest phishing costume there is; legitimate
                    // VIEW intents from browsers never carry credentials).
                    val parsed = runCatching { Uri.parse(data) }.getOrNull()
                    if (parsed?.host.isNullOrBlank() || parsed.userInfo != null) {
                        return
                    }
                    viewModel.loadAddressFromExternal(data)
                }
                "apex" -> {
                    // #15: only canonical apex://home|tools|games|newtab are
                    // accepted. canonicalApexUrl returns null for unknown
                    // hosts; the apexPageFor check is kept as a second,
                    // independent gate on the raw input.
                    val canonical = canonicalApexUrl(data)
                    val known = setOf(
                        "apex://home", "apex://tools", "apex://games", "apex://docs",
                        "apex://changelog", "apex://newtab"
                    )
                    if (canonical != null && canonical in known &&
                        apexPageFor(data) != ApexPage.NONE
                    ) {
                        // Load the canonical form, not the raw deep-link
                        // string (which may carry extra path/query a
                        // sender tacked onto a known page).
                        viewModel.loadAddressFromExternal(canonical)
                    }
                    // Unknown apex hosts are ignored (no load at all).
                }
                else -> Unit
            }
        }
    }
}
