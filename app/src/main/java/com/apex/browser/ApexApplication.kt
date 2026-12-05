package com.apex.browser

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.PreferencesDataStoreFactory
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.room.Room
import com.apex.browser.data.local.ApexDatabase
import com.apex.browser.data.preferences.PreferencesRepository
import com.apex.browser.data.repository.RepositoryInitializer
import com.apex.browser.engine.GeckoViewManager
import com.apex.browser.shields.ShieldsManager
import com.apex.browser.download.DownloadManager
import com.apex.browser.util.AppExecutors
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoView
import timber.log.Timber

class ApexApplication : Application() {

    companion object {
        @Volatile private var INSTANCE: ApexApplication? = null
        fun getInstance(): ApexApplication = INSTANCE!!
    }

    // Core components
    private lateinit var geckoViewManager: GeckoViewManager
    private lateinit var shieldsManager: ShieldsManager
    private lateinit var downloadManager: DownloadManager
    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var database: ApexDatabase
    private lateinit var appExecutors: AppExecutors

    override fun onCreate() {
        super.onCreate()
        INSTANCE = this

        // Initialize Timber for logging
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }

        // Initialize core components in order
        initializeComponents()
    }

    private fun initializeComponents() {
        // Executors
        appExecutors = AppExecutors()

        // DataStore for preferences
        val dataStore = preferencesDataStore("apex_preferences")
        preferencesRepository = PreferencesRepository(dataStore, appExecutors.ioDispatcher)

        // Room Database
        database = Room.databaseBuilder(
            this,
            ApexDatabase::class.java,
            "apex.db"
        ).addCallback(object : RoomDatabase.Callback() {
            override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                super.onCreate(db)
                Timber.d("Apex database created")
            }
        }).build()

        // Initialize built-in data (search engines, filter lists, bookmark folders)
        RepositoryInitializer(this, database, appExecutors).initialize()

        // GeckoView Runtime (must be initialized early)
        initializeGeckoRuntime()

        // Shields Manager (privacy protection)
        shieldsManager = ShieldsManager(this, preferencesRepository, appExecutors)

        // Download Manager
        downloadManager = DownloadManager(this, database, appExecutors)

        // Register lifecycle observer for background/foreground handling
        ProcessLifecycleOwner.get().lifecycle.addObserver(AppLifecycleObserver())
    }

    private fun initializeGeckoRuntime() {
        val settings = GeckoRuntimeSettings.Builder()
            .enableWebRender(true)
            .enableJit(true)
            .useGeckoBinaries(false)
            .build()

        GeckoRuntime.create(this, settings) { runtime ->
            geckoViewManager = GeckoViewManager(runtime, this, shieldsManager, appExecutors)
            Timber.d("GeckoRuntime initialized successfully")
        } onFailure: { error ->
            Timber.e(error, "Failed to initialize GeckoRuntime")
        }
    }

    // Getters for components
    fun getGeckoViewManager(): GeckoViewManager = geckoViewManager
    fun getShieldsManager(): ShieldsManager = shieldsManager
    fun getDownloadManager(): DownloadManager = downloadManager
    fun getPreferencesRepository(): PreferencesRepository = preferencesRepository
    fun getDatabase(): ApexDatabase = database
    fun getAppExecutors(): AppExecutors = appExecutors

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        geckoViewManager?.onTrimMemory(level)
        shieldsManager?.onTrimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        geckoViewManager?.onLowMemory()
    }
}