package com.example.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.database.dao.*
import com.example.data.database.entities.*

@Database(
    entities = [
        VideoEntity::class,
        PlaybackHistoryEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        SubtitlePreferenceEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ToWatchDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun historyDao(): PlaybackHistoryDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun subtitlePreferenceDao(): SubtitlePreferenceDao

    companion object {
        @Volatile
        private var INSTANCE: ToWatchDatabase? = null

        fun getInstance(context: Context): ToWatchDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ToWatchDatabase::class.java,
                    "to_watch_player.db"
                ).fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
