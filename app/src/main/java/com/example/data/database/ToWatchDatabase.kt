package com.example.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.database.dao.*
import com.example.data.database.entities.*

@Database(
    entities = [
        VideoEntity::class,
        PlaybackHistoryEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        SubtitlePreferenceEntity::class,
        NetworkStreamEntity::class,
        StreamPlaylistEntity::class,
        VideoChapterEntity::class,
        EpgEntryEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class ToWatchDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun historyDao(): PlaybackHistoryDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun subtitlePreferenceDao(): SubtitlePreferenceDao
    abstract fun networkStreamDao(): NetworkStreamDao
    abstract fun streamPlaylistDao(): StreamPlaylistDao
    abstract fun videoChapterDao(): VideoChapterDao
    abstract fun epgEntryDao(): EpgEntryDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE videos ADD COLUMN isTrashed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE videos ADD COLUMN trashedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `network_streams` (
                        `id` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `groupTitle` TEXT,
                        `userAgent` TEXT,
                        `headersJson` TEXT NOT NULL,
                        `isFavorite` INTEGER NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        `isLive` INTEGER NOT NULL,
                        `lastPlayedAt` INTEGER NOT NULL,
                        `lastPositionMs` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `network_streams` ADD COLUMN `playlistId` TEXT")
                db.execSQL("ALTER TABLE `network_streams` ADD COLUMN `epgChannelId` TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `stream_playlists` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `sourceUrl` TEXT,
                        `epgUrl` TEXT,
                        `userAgent` TEXT,
                        `headersJson` TEXT NOT NULL,
                        `lastRefreshedAt` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `video_chapters` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `videoId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `epg_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `playlistId` TEXT NOT NULL,
                        `channelId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `startMs` INTEGER NOT NULL,
                        `stopMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: ToWatchDatabase? = null

        fun getInstance(context: Context): ToWatchDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ToWatchDatabase::class.java,
                    "to_watch_player.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
