package com.apex.browser

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
        handleIntent(intent)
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
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            viewModel.discardBackgroundTabs()
        }
    }

    /**
     * Asks the window for the panel's highest refresh-rate mode (120 Hz on
     * capable devices) so Compose animations render at full frame rate.
     * Devices without a faster mode are unaffected.
     */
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
        if (intent?.getBooleanExtra("com.apex.browser.OPEN_DOWNLOADS", false) == true) {
            viewModel.requestDownloadsPanel()
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.dataString ?: return
            // Only web and internal schemes may arrive via deep links;
            // file:, javascript:, data: and friends are refused here.
            val scheme = data.substringBefore(':').lowercase()
            when (scheme) {
                "http", "https" -> viewModel.loadAddressFromExternal(data)
                "apex" -> {
                    // #15: only canonical apex://home|tools|games|newtab are
                    // accepted. canonicalApexUrl currently falls back to
                    // home for unknown hosts, so ALSO require a known page
                    // via apexPageFor — when ApexUrls is tightened to return
                    // null for unknown hosts, the canonical check alone
                    // rejects them and this stays correct.
                    val canonical = canonicalApexUrl(data)
                    val known = setOf(
                        "apex://home", "apex://tools", "apex://games", "apex://newtab"
                    )
                    if (canonical != null && canonical in known &&
                        apexPageFor(data) != ApexPage.NONE
                    ) {
                        viewModel.loadAddressFromExternal(data)
                    }
                    // Unknown apex hosts are ignored (no load at all).
                }
                else -> Unit
            }
        }
    }
}
