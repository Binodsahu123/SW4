package com.swift.browser.data

import com.swift.browser.historyengine.HistoryItem
import com.swift.browser.historyengine.HistoryDao
import com.swift.browser.historyengine.HistoryVisitItem
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase


import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [HistoryItem::class, HistoryVisitItem::class, TopSite::class, ArticleCacheEntity::class, DownloadItem::class, TabSessionEntity::class], version = 5, exportSchema = false)
abstract class BrowserDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
    abstract fun topSiteDao(): TopSiteDao
    abstract fun articleDao(): ArticleDao
    abstract fun downloadDao(): DownloadDao
    abstract fun tabSessionDao(): TabSessionDao

    companion object {
        /** Non-destructive schema extension: existing browser history is retained. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `history_visits` (" +
                        "`visitId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`historyItemId` INTEGER NOT NULL, " +
                        "`url` TEXT NOT NULL, " +
                        "`visitTime` INTEGER NOT NULL, " +
                        "`referringVisitId` TEXT NOT NULL, " +
                        "`transition` TEXT NOT NULL, " +
                        "`isLocal` INTEGER NOT NULL)"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_history_visits_url` ON `history_visits` (`url`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_history_visits_visitTime` ON `history_visits` (`visitTime`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_history_visits_historyItemId` ON `history_visits` (`historyItemId`)")
            }
        }

        @Volatile
        private var INSTANCE: BrowserDatabase? = null

        fun getDatabase(context: Context): BrowserDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    BrowserDatabase::class.java,
                    "swift_browser_database"
                )
                .addMigrations(MIGRATION_4_5)
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
