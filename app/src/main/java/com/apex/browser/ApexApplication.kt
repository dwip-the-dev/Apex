package com.apex.browser

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import com.apex.browser.data.PreferencesRepository
import com.apex.browser.data.FaviconStore
import com.apex.browser.data.WallpaperStore
import com.apex.browser.download.ApexDownloadManager
import com.apex.browser.engine.BrowserEngine
import com.apex.browser.engine.ExtensionManager
import com.apex.browser.engine.SitePermissionManager
import com.apex.browser.shields.ShieldsManager

class ApexApplication : Application() {

    lateinit var preferences: PreferencesRepository
        private set

    /**
     * GeckoView is created lazily on the main thread, the first time the browser
     * UI needs it. Creating it eagerly in [onCreate] slows startup and can also
     * run inside Gecko's child processes, which must not touch the runtime.
     */
    val engine: BrowserEngine? by lazy {
        try {
            BrowserEngine(this, preferences.currentSettings())
        } catch (t: Throwable) {
            Log.e(TAG, "GeckoView failed to initialize", t)
            null
        }
    }

    lateinit var downloads: ApexDownloadManager
        private set

    val shields: ShieldsManager by lazy { ShieldsManager(preferences) }

    val favicons: FaviconStore by lazy { FaviconStore(java.io.File(cacheDir, "favicons")) }

    val wallpapers: WallpaperStore by lazy {
        WallpaperStore(java.io.File(cacheDir, "wallpapers"), BuildConfig.PEXELS_API_KEY)
    }

    val extensions: ExtensionManager? by lazy<ExtensionManager?> {
        val runtime = engine?.runtime
        if (runtime == null) null else ExtensionManager(runtime)
    }

    val sitePermissions: SitePermissionManager? by lazy<SitePermissionManager?> {
        val runtime = engine?.runtime
        if (runtime == null) null else SitePermissionManager(runtime)
    }

    override fun onCreate() {
        super.onCreate()

        // GeckoView spawns :gpu, :tab and :socket child processes. Only the main
        // process may initialize app state or the GeckoRuntime.
        if (!isMainProcess()) return

        instance = this

        preferences = PreferencesRepository(this)
        downloads = ApexDownloadManager(this, preferences)
    }

    private fun isMainProcess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName() == packageName
        } else {
            try {
                val pid = android.os.Process.myPid()
                val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val process = am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName
                // Fail closed: if the process name cannot be determined, do
                // not treat this process as the main one.
                process == packageName
            } catch (t: Throwable) {
                false
            }
        }
    }

    companion object {
        private const val TAG = "ApexApplication"

        lateinit var instance: ApexApplication
    }
}
