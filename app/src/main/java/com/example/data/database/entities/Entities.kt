package com.example.data.database.entities

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

@Immutable
@Entity(tableName = "videos")
data class VideoEntity(
    @PrimaryKey
    val id: String, // Unique identifier (mediaStore ID or URI hash)
    val uri: String,
    val title: String,
    val filename: String,
    val folderPath: String,
    val folderName: String,
    val fileSize: Long,
    val duration: Long, // in milliseconds
    val width: Int,
    val height: Int,
    val resolution: String,
    val format: String,
    val mimeType: String,
    val dateAdded: Long,
    val lastPlayed: Long = 0L,
    val playbackPosition: Long = 0L,
    val isFavorite: Boolean = false,
    val isWatchLater: Boolean = false,
    val isHidden: Boolean = false,
    val category: String = "Other",
    val customThumbnailUri: String? = null,
    val isTrashed: Boolean = false,
    val trashedAt: Long = 0L
)

@Immutable
@Entity(tableName = "playback_history")
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val videoId: String,
    val position: Long,
    val duration: Long,
    val lastPlayedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "playlist_items")
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val playlistId: Long,
    val videoId: String,
    val orderIndex: Int
)

@Immutable
@Entity(tableName = "subtitle_preferences")
data class SubtitlePreferenceEntity(
    @PrimaryKey
    val videoId: String,
    val language: String = "Default",
    val fontSizeSp: Float = 18f,
    val fontColorHex: String = "#FFFFFF",
    val backgroundColorHex: String = "#80000000",
    val syncDelayMs: Long = 0L
)

@Immutable
@Entity(tableName = "network_streams")
data class NetworkStreamEntity(
    @PrimaryKey
    val id: String,
    val url: String,
    val title: String,
    val protocol: String = "HTTP",
    val groupTitle: String? = null,
    val userAgent: String? = null,
    val headersJson: String = "",
    val isFavorite: Boolean = false,
    val isPinned: Boolean = false,
    val isLive: Boolean = false,
    val lastPlayedAt: Long = 0L,
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val playlistId: String? = null,
    val epgChannelId: String? = null
)

@Immutable
@Entity(tableName = "stream_playlists")
data class StreamPlaylistEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val sourceUrl: String? = null,
    val epgUrl: String? = null,
    val userAgent: String? = null,
    val headersJson: String = "",
    val lastRefreshedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "video_chapters")
data class VideoChapterEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val videoId: String,
    val title: String,
    val timestampMs: Long,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "epg_entries")
data class EpgEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val playlistId: String,
    val channelId: String,
    val title: String,
    val description: String = "",
    val startMs: Long,
    val stopMs: Long
)


