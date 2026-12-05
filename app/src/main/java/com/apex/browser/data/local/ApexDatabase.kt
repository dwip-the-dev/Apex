package com.apex.browser.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BookmarkEntity::class,
        BookmarkFolderEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
        TabEntity::class,
        TabSessionEntity::class,
        FilterListEntity::class,
        FilterListMetadataEntity::class,
        SitePermissionEntity::class,
        SiteSettingsEntity::class,
        SearchEngineEntity::class,
        ReadingListEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class ApexDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun bookmarkFolderDao(): BookmarkFolderDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun tabDao(): TabDao
    abstract fun tabSessionDao(): TabSessionDao
    abstract fun filterListDao(): FilterListDao
    abstract fun filterListMetadataDao(): FilterListMetadataDao
    abstract fun sitePermissionDao(): SitePermissionDao
    abstract fun siteSettingsDao(): SiteSettingsDao
    abstract fun searchEngineDao(): SearchEngineDao
    abstract fun readingListDao(): ReadingListDao

    companion object {
        @Volatile private var INSTANCE: ApexDatabase? = null

        fun getInstance(context: Context): ApexDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ApexDatabase::class.java,
                    "apex.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Future migrations will go here
            }
        }
    }
}

class Converters {
    @TypeConverters
    companion object {
        // No custom converters needed for now - all types are supported natively
    }
}