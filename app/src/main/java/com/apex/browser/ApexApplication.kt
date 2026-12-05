package com.apex.browser

import android.app.Application
import android.util.Log
import com.apex.browser.data.PreferencesRepository
import com.apex.browser.download.ApexDownloadManager
import com.apex.browser.engine.BrowserEngine
import com.apex.browser.shields.ShieldsManager

class ApexApplication : Application() {

    lateinit var preferences: PreferencesRepository
        private set

    var engine: BrowserEngine? = null
        private set

    lateinit var downloads: ApexDownloadManager
        private set

    val shields: ShieldsManager = ShieldsManager()

    override fun onCreate() {
        super.onCreate()
        instance = this

        preferences = PreferencesRepository(this)
        downloads = ApexDownloadManager(this, preferences)

        engine = try {
            BrowserEngine(this)
        } catch (t: Throwable) {
            Log.e(TAG, "GeckoView failed to initialize", t)
            null
        }
    }

    companion object {
        private const val TAG = "ApexApplication"

        lateinit var instance: ApexApplication
    }
}
