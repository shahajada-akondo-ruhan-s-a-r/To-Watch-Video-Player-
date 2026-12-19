package com.example.data.database.dao

import androidx.room.*
import com.example.data.database.entities.*
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    @Query("SELECT * FROM videos WHERE isHidden = 0 AND isTrashed = 0 ORDER BY dateAdded DESC")
    fun getAllVisibleVideos(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isHidden = 0 AND isTrashed = 0 AND playbackPosition > 0 AND (duration = 0 OR playbackPosition < (duration * 0.95)) ORDER BY lastPlayed DESC LIMIT 10")
    fun getContinueWatchingVideos(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isHidden = 0 AND isTrashed = 0 AND isFavorite = 1 ORDER BY dateAdded DESC")
    fun getFavoriteVideos(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isHidden = 0 AND isTrashed = 0 AND isWatchLater = 1 ORDER BY dateAdded DESC")
    fun getWatchLaterVideos(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isHidden = 1 AND isTrashed = 0 ORDER BY dateAdded DESC")
    fun getHiddenVideos(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isHidden = 0 AND isTrashed = 1 ORDER BY trashedAt DESC")
    fun getTrashedVideos(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isHidden = 0 AND isTrashed = 1 ORDER BY trashedAt DESC")
    suspend fun getTrashedVideosSnapshot(): List<VideoEntity>

    @Query("SELECT * FROM videos WHERE isHidden = 0 AND isTrashed = 1 AND trashedAt > 0 AND trashedAt <= :cutoffTimestamp")
    suspend fun getExpiredTrashedVideos(cutoffTimestamp: Long): List<VideoEntity>

    @Query("SELECT * FROM videos WHERE isHidden = 0 AND isTrashed = 0 AND folderName = :folderName ORDER BY title ASC")
    fun getVideosByFolder(folderName: String): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE id = :videoId LIMIT 1")
    suspend fun getVideoById(videoId: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE uri = :uri LIMIT 1")
    suspend fun getVideoByUri(uri: String): VideoEntity?

    @Query("SELECT * FROM videos")
    suspend fun getAllVideosSnapshot(): List<VideoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVideos(videos: List<VideoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVideo(video: VideoEntity)

    @Update
    suspend fun updateVideo(video: VideoEntity)

    @Query("UPDATE videos SET playbackPosition = :position, lastPlayed = :timestamp WHERE id = :videoId")
    suspend fun updatePlaybackPosition(videoId: String, position: Long, timestamp: Long)

    @Query("UPDATE videos SET playbackPosition = 0 WHERE id = :videoId")
    suspend fun clearPlaybackPosition(videoId: String)

    @Query("UPDATE videos SET playbackPosition = 0 WHERE isHidden = 0 AND isTrashed = 0 AND playbackPosition > 0 AND (duration = 0 OR playbackPosition < (duration * 0.95))")
    suspend fun clearAllContinueWatching()

    @Query("UPDATE videos SET isFavorite = :isFavorite WHERE id = :videoId")
    suspend fun setFavorite(videoId: String, isFavorite: Boolean)

    @Query("UPDATE videos SET isWatchLater = :isWatchLater WHERE id = :videoId")
    suspend fun setWatchLater(videoId: String, isWatchLater: Boolean)

    @Query("UPDATE videos SET isHidden = :isHidden WHERE id = :videoId")
    suspend fun setHidden(videoId: String, isHidden: Boolean)

    @Query("UPDATE videos SET isTrashed = 1, trashedAt = :trashedAt WHERE id IN (:ids) AND isHidden = 0")
    suspend fun moveVideosToTrash(ids: List<String>, trashedAt: Long)

    @Query("UPDATE videos SET isTrashed = 0, trashedAt = 0 WHERE id IN (:ids)")
    suspend fun restoreVideosFromTrash(ids: List<String>)

    @Query("DELETE FROM videos WHERE id = :videoId")
    suspend fun deleteVideoById(videoId: String)

    @Query("DELETE FROM videos WHERE uri = :uri")
    suspend fun deleteVideoByUri(uri: String)

    @Query("DELETE FROM videos WHERE id LIKE 'sample_%'")
    suspend fun purgeDemoVideos()

    @Query("SELECT id FROM videos WHERE isHidden = 0 AND id LIKE 'ms_%'")
    suspend fun getSyncedMediaStoreIds(): List<String>

    @Query("DELETE FROM videos WHERE id IN (:ids)")
    suspend fun deleteVideosByIds(ids: List<String>)
}

@Dao
interface PlaybackHistoryDao {
    @Query("SELECT * FROM playback_history ORDER BY lastPlayedAt DESC LIMIT 100")
    fun getRecentHistory(): Flow<List<PlaybackHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: PlaybackHistoryEntity)

    @Query("DELETE FROM playback_history WHERE videoId = :videoId")
    suspend fun deleteHistoryForVideo(videoId: String)

    @Transaction
    suspend fun upsertHistory(history: PlaybackHistoryEntity) {
        deleteHistoryForVideo(history.videoId)
        insertHistory(history)
    }

    @Query("DELETE FROM playback_history")
    suspend fun clearAllHistory()
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun createPlaylist(playlist: PlaylistEntity): Long

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY orderIndex ASC")
    fun getItemsForPlaylist(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItem(item: PlaylistItemEntity)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun removeItemFromPlaylist(playlistId: Long, videoId: String)
}

@Dao
interface SubtitlePreferenceDao {
    @Query("SELECT * FROM subtitle_preferences WHERE videoId = :videoId LIMIT 1")
    suspend fun getPreferencesForVideo(videoId: String): SubtitlePreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePreferences(preferences: SubtitlePreferenceEntity)
}

@Dao
interface NetworkStreamDao {
    @Query(
        "SELECT * FROM network_streams " +
            "ORDER BY isPinned DESC, CASE WHEN lastPlayedAt > 0 THEN 0 ELSE 1 END ASC, lastPlayedAt DESC, createdAt DESC"
    )
    fun observeAllStreams(): Flow<List<NetworkStreamEntity>>

    @Query("SELECT * FROM network_streams WHERE id = :id LIMIT 1")
    suspend fun getStreamById(id: String): NetworkStreamEntity?

    @Query("SELECT * FROM network_streams WHERE url = :url LIMIT 1")
    suspend fun getStreamByUrl(url: String): NetworkStreamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStream(stream: NetworkStreamEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStreams(streams: List<NetworkStreamEntity>)

    @Query("UPDATE network_streams SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean)

    @Query("UPDATE network_streams SET isPinned = :isPinned WHERE id = :id")
    suspend fun setPinned(id: String, isPinned: Boolean)

    @Query(
        "UPDATE network_streams " +
            "SET lastPlayedAt = :timestamp, lastPositionMs = :positionMs, durationMs = :durationMs, isLive = :isLive " +
            "WHERE id = :id"
    )
    suspend fun updatePlaybackState(
        id: String,
        timestamp: Long,
        positionMs: Long,
        durationMs: Long,
        isLive: Boolean
    )

    @Query("DELETE FROM network_streams WHERE id = :id")
    suspend fun deleteStreamById(id: String)

    @Query("DELETE FROM network_streams WHERE id IN (:ids)")
    suspend fun deleteStreamsByIds(ids: List<String>)

    @Query("DELETE FROM network_streams WHERE playlistId = :playlistId")
    suspend fun deleteStreamsByPlaylistId(playlistId: String)

    @Query("UPDATE network_streams SET isFavorite = :isFavorite WHERE id IN (:ids)")
    suspend fun setFavoritesBatch(ids: List<String>, isFavorite: Boolean)

    @Query("UPDATE network_streams SET isPinned = :isPinned WHERE id IN (:ids)")
    suspend fun setPinnedBatch(ids: List<String>, isPinned: Boolean)

    @Query("DELETE FROM network_streams")
    suspend fun clearAllStreams()
}

@Dao
interface StreamPlaylistDao {
    @Query("SELECT * FROM stream_playlists ORDER BY createdAt DESC")
    fun observeAllPlaylists(): Flow<List<StreamPlaylistEntity>>

    @Query("SELECT * FROM stream_playlists WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): StreamPlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(playlist: StreamPlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(playlists: List<StreamPlaylistEntity>)

    @Query("DELETE FROM stream_playlists WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface VideoChapterDao {
    @Query("SELECT * FROM video_chapters WHERE videoId = :videoId ORDER BY timestampMs ASC")
    fun observeForVideo(videoId: String): Flow<List<VideoChapterEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(chapter: VideoChapterEntity): Long

    @Query("DELETE FROM video_chapters WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface EpgEntryDao {
    @Query("SELECT * FROM epg_entries ORDER BY startMs ASC")
    fun observeAllEntries(): Flow<List<EpgEntryEntity>>

    @Query("SELECT * FROM epg_entries WHERE playlistId = :playlistId ORDER BY startMs ASC")
    suspend fun getForPlaylist(playlistId: String): List<EpgEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<EpgEntryEntity>)

    @Query("DELETE FROM epg_entries WHERE playlistId = :playlistId")
    suspend fun deleteForPlaylist(playlistId: String)

    @Transaction
    suspend fun replaceForPlaylist(playlistId: String, entries: List<EpgEntryEntity>) {
        deleteForPlaylist(playlistId)
        if (entries.isNotEmpty()) insertAll(entries)
    }
}


