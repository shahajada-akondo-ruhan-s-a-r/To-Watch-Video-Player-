package com.example.utils

import com.example.data.database.entities.NetworkStreamEntity
import com.example.data.database.entities.StreamPlaylistEntity
import com.example.data.datastore.PlayerPreferences
import org.json.JSONArray
import org.json.JSONObject

data class ToWatchBackupPayload(
    val schemaVersion: Int = BACKUP_SCHEMA_VERSION,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val themeMode: String = "system",
    val accentColor: String = "purple",
    val defaultSpeed: Float = 1.0f,
    val defaultResizeMode: String = "fit",
    val autoResume: Boolean = true,
    val autoPlayNextEnabled: Boolean = true,
    val backgroundPlayback: Boolean = false,
    val autoEnterPipEnabled: Boolean = false,
    val preferredDecoderMode: String = "auto",
    val groupEpisodesEnabled: Boolean = false,
    val subtitleFontSizeSp: Float = 18f,
    val subtitleFontColor: String = "#FFFFFF",
    val subtitleBgOpacity: Float = 0.5f,
    val subtitleBold: Boolean = false,
    val subtitleEdgeStyle: String = "shadow",
    val subtitleBottomMarginDp: Int = 24,
    val excludedFolders: Set<String> = emptySet(),
    val playlistNames: List<String> = emptyList(),
    val streamPlaylists: List<StreamPlaylistEntity> = emptyList(),
    val networkStreams: List<NetworkStreamEntity> = emptyList()
) {
    companion object {
        const val BACKUP_SCHEMA_VERSION = 1
    }
}

/**
 * Portable JSON backup serializer/deserializer.
 * Deliberately excludes Private Vault files, PIN hashes, salts, and hardware encryption keys.
 */
object BackupManager {

    fun buildPayload(
        preferences: PlayerPreferences,
        playlistNames: List<String>,
        streamPlaylists: List<StreamPlaylistEntity>,
        networkStreams: List<NetworkStreamEntity>
    ): ToWatchBackupPayload = ToWatchBackupPayload(
        themeMode = preferences.themeMode,
        accentColor = preferences.accentColor,
        defaultSpeed = preferences.defaultSpeed,
        defaultResizeMode = preferences.defaultResizeMode,
        autoResume = preferences.autoResume,
        autoPlayNextEnabled = preferences.autoPlayNextEnabled,
        backgroundPlayback = preferences.backgroundPlayback,
        autoEnterPipEnabled = preferences.autoEnterPipEnabled,
        preferredDecoderMode = preferences.preferredDecoderMode,
        groupEpisodesEnabled = preferences.groupEpisodesEnabled,
        subtitleFontSizeSp = preferences.subtitleFontSizeSp,
        subtitleFontColor = preferences.subtitleFontColor,
        subtitleBgOpacity = preferences.subtitleBgOpacity,
        subtitleBold = preferences.subtitleBold,
        subtitleEdgeStyle = preferences.subtitleEdgeStyle,
        subtitleBottomMarginDp = preferences.subtitleBottomMarginDp,
        excludedFolders = preferences.excludedFolders,
        playlistNames = playlistNames,
        streamPlaylists = streamPlaylists,
        networkStreams = networkStreams
    )

    fun serialize(payload: ToWatchBackupPayload): String {
        val root = JSONObject()
        root.put("app", "To Watch")
        root.put("schemaVersion", payload.schemaVersion)
        root.put("exportedAtMs", payload.exportedAtMs)

        val prefsObj = JSONObject().apply {
            put("themeMode", payload.themeMode)
            put("accentColor", payload.accentColor)
            put("defaultSpeed", payload.defaultSpeed.toDouble())
            put("defaultResizeMode", payload.defaultResizeMode)
            put("autoResume", payload.autoResume)
            put("autoPlayNextEnabled", payload.autoPlayNextEnabled)
            put("backgroundPlayback", payload.backgroundPlayback)
            put("autoEnterPipEnabled", payload.autoEnterPipEnabled)
            put("preferredDecoderMode", payload.preferredDecoderMode)
            put("groupEpisodesEnabled", payload.groupEpisodesEnabled)
            put("subtitleFontSizeSp", payload.subtitleFontSizeSp.toDouble())
            put("subtitleFontColor", payload.subtitleFontColor)
            put("subtitleBgOpacity", payload.subtitleBgOpacity.toDouble())
            put("subtitleBold", payload.subtitleBold)
            put("subtitleEdgeStyle", payload.subtitleEdgeStyle)
            put("subtitleBottomMarginDp", payload.subtitleBottomMarginDp)
        }
        root.put("preferences", prefsObj)

        root.put("excludedFolders", JSONArray(payload.excludedFolders.toList().sorted()))
        root.put("playlistNames", JSONArray(payload.playlistNames))

        val spArray = JSONArray()
        payload.streamPlaylists.forEach { sp ->
            spArray.put(
                JSONObject().apply {
                    put("id", sp.id)
                    put("name", sp.name)
                    put("sourceUrl", sp.sourceUrl ?: "")
                    put("epgUrl", sp.epgUrl ?: "")
                    put("userAgent", sp.userAgent ?: "")
                    put("headersJson", sp.headersJson)
                    put("lastRefreshedAt", sp.lastRefreshedAt)
                    put("createdAt", sp.createdAt)
                }
            )
        }
        root.put("streamPlaylists", spArray)

        val streamsArray = JSONArray()
        payload.networkStreams.forEach { ns ->
            streamsArray.put(
                JSONObject().apply {
                    put("id", ns.id)
                    put("url", ns.url)
                    put("title", ns.title)
                    put("protocol", ns.protocol)
                    put("groupTitle", ns.groupTitle ?: "")
                    put("userAgent", ns.userAgent ?: "")
                    put("headersJson", ns.headersJson)
                    put("isFavorite", ns.isFavorite)
                    put("isPinned", ns.isPinned)
                    put("isLive", ns.isLive)
                    put("playlistId", ns.playlistId ?: "")
                    put("epgChannelId", ns.epgChannelId ?: "")
                    put("createdAt", ns.createdAt)
                }
            )
        }
        root.put("networkStreams", streamsArray)
        return root.toString(2)
    }

    fun deserialize(jsonText: String): Result<ToWatchBackupPayload> = runCatching {
        val root = JSONObject(jsonText)
        val app = root.optString("app", "")
        if (app != "To Watch" && !root.has("networkStreams") && !root.has("preferences")) {
            throw IllegalArgumentException("File is not a valid To Watch backup.")
        }
        val prefs = root.optJSONObject("preferences") ?: JSONObject()

        val excluded = LinkedHashSet<String>()
        root.optJSONArray("excludedFolders")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let { excluded.add(it) }
            }
        }

        val playlistNames = ArrayList<String>()
        root.optJSONArray("playlistNames")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let { playlistNames.add(it) }
            }
        }

        val streamPlaylists = ArrayList<StreamPlaylistEntity>()
        root.optJSONArray("streamPlaylists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    streamPlaylists.add(
                        StreamPlaylistEntity(
                            id = id,
                            name = name,
                            sourceUrl = obj.optString("sourceUrl").takeIf { it.isNotBlank() },
                            epgUrl = obj.optString("epgUrl").takeIf { it.isNotBlank() },
                            userAgent = obj.optString("userAgent").takeIf { it.isNotBlank() },
                            headersJson = obj.optString("headersJson", ""),
                            lastRefreshedAt = obj.optLong("lastRefreshedAt", 0L),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        }

        val networkStreams = ArrayList<NetworkStreamEntity>()
        root.optJSONArray("networkStreams")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val url = obj.optString("url").trim()
                val title = obj.optString("title").trim()
                if (id.isNotEmpty() && url.isNotEmpty()) {
                    networkStreams.add(
                        NetworkStreamEntity(
                            id = id,
                            url = url,
                            title = title.ifEmpty { "Network Stream" },
                            protocol = obj.optString("protocol", "HTTP"),
                            groupTitle = obj.optString("groupTitle").takeIf { it.isNotBlank() },
                            userAgent = obj.optString("userAgent").takeIf { it.isNotBlank() },
                            headersJson = obj.optString("headersJson", ""),
                            isFavorite = obj.optBoolean("isFavorite", false),
                            isPinned = obj.optBoolean("isPinned", false),
                            isLive = obj.optBoolean("isLive", false),
                            playlistId = obj.optString("playlistId").takeIf { it.isNotBlank() },
                            epgChannelId = obj.optString("epgChannelId").takeIf { it.isNotBlank() },
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        }

        ToWatchBackupPayload(
            schemaVersion = root.optInt("schemaVersion", 1),
            exportedAtMs = root.optLong("exportedAtMs", System.currentTimeMillis()),
            themeMode = prefs.optString("themeMode", "system"),
            accentColor = prefs.optString("accentColor", "purple"),
            defaultSpeed = prefs.optDouble("defaultSpeed", 1.0).toFloat().coerceIn(0.25f, 3.0f),
            defaultResizeMode = prefs.optString("defaultResizeMode", "fit"),
            autoResume = prefs.optBoolean("autoResume", true),
            autoPlayNextEnabled = prefs.optBoolean("autoPlayNextEnabled", true),
            backgroundPlayback = prefs.optBoolean("backgroundPlayback", false),
            autoEnterPipEnabled = prefs.optBoolean("autoEnterPipEnabled", false),
            preferredDecoderMode = prefs.optString("preferredDecoderMode", "auto"),
            groupEpisodesEnabled = prefs.optBoolean("groupEpisodesEnabled", false),
            subtitleFontSizeSp = prefs.optDouble("subtitleFontSizeSp", 18.0).toFloat().coerceIn(12f, 36f),
            subtitleFontColor = prefs.optString("subtitleFontColor", "#FFFFFF"),
            subtitleBgOpacity = prefs.optDouble("subtitleBgOpacity", 0.5).toFloat().coerceIn(0f, 1f),
            subtitleBold = prefs.optBoolean("subtitleBold", false),
            subtitleEdgeStyle = prefs.optString("subtitleEdgeStyle", "shadow"),
            subtitleBottomMarginDp = prefs.optInt("subtitleBottomMarginDp", 24).coerceIn(8, 120),
            excludedFolders = excluded,
            playlistNames = playlistNames,
            streamPlaylists = streamPlaylists,
            networkStreams = networkStreams
        )
    }
}
