package com.example.data.datastore

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "to_watch_preferences")

@Immutable
data class PlayerPreferences(
    val themeMode: String = "system", // system (default), light, dark, amoled
    val accentColor: String = "purple", // purple, cyan, blue, emerald, sunset, ruby, amber
    val useDynamicColor: Boolean = false, // Android 12+ Material You wallpaper palette
    val motionStyle: String = "fluid", // fluid, snappy, reduced
    val defaultSpeed: Float = 1.0f,
    val defaultResizeMode: String = "fit", // fit, fill, zoom, stretch
    val doubleTapSeekSeconds: Int = 10,
    val longPressSpeed: Float = 2.0f,
    val rememberBrightness: Boolean = false,
    val autoResume: Boolean = true,
    val autoPlayNextEnabled: Boolean = true,
    val ambientModeEnabled: Boolean = false,
    val backgroundPlayback: Boolean = false,
    val autoEnterPipEnabled: Boolean = false,
    val gesturesEnabled: Boolean = true,
    val brightnessGestureEnabled: Boolean = true,
    val volumeGestureEnabled: Boolean = true,
    val seekGestureEnabled: Boolean = true,
    val pinchZoomEnabled: Boolean = true,
    val swipeDismissEnabled: Boolean = true,
    val gestureSensitivity: String = "balanced", // low, balanced, high
    val volumeBoostEnabled: Boolean = false,
    val volumeBoostLevelPercent: Int = 135,
    val subtitleFontSizeSp: Float = 18f,
    val subtitleFontColor: String = "#FFFFFF",
    val subtitleBgOpacity: Float = 0.5f,
    val privateVaultPin: String = "", // Salted hash of PIN
    val privateVaultSalt: String = "",
    val privateVaultBiometric: Boolean = false,
    val privateVaultAutoLockSeconds: Int = 60,
    val appLanguage: String = "en",
    val isGridView: Boolean = false,
    val sortOrderKey: String = "DATE_DESC",
    val showThumbnails: Boolean = true,
    val showDurationBadge: Boolean = true,
    val showResolutionBadge: Boolean = true,
    val showSizeBadge: Boolean = true,
    val showFormatBadge: Boolean = true,
    val showFolderLabel: Boolean = true,
    val showProgressBar: Boolean = true,
    val updateRepoSlug: String = "",
    val notifyPlaybackControls: Boolean = true,
    val notifyAppUpdates: Boolean = true,
    val notifyShareTransfers: Boolean = true,
    val notifyNewVideos: Boolean = true,
    val lastNotifiedUpdateVersion: String = "",
    val knownVideoBaselineInitialized: Boolean = false,
    val autoCleanCacheEnabled: Boolean = false,
    val autoCleanThresholdMb: Int = 250,
    val preferredDecoderMode: String = "auto", // auto, hw, sw
    val groupEpisodesEnabled: Boolean = false,
    val subtitleBold: Boolean = false,
    val subtitleEdgeStyle: String = "shadow", // none, shadow, outline
    val subtitleBottomMarginDp: Int = 24,
    val excludedFolders: Set<String> = emptySet(),
    val lastPlayerBrightness: Float = -1f,
    val gestureLockMode: String = "FULL",
    val lastStreamId: String = "",
    val autoReconnectStream: Boolean = true,
    val playbackProfilesJson: String = "{}",
    val compactTvGridStreams: Boolean = false
)

class PreferencesManager(private val context: Context) {

    private object PreferenceKeys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val MOTION_STYLE = stringPreferencesKey("motion_style")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val DEFAULT_RESIZE_MODE = stringPreferencesKey("default_resize_mode")
        val DOUBLE_TAP_SEEK_SECONDS = intPreferencesKey("double_tap_seek_seconds")
        val LONG_PRESS_SPEED = floatPreferencesKey("long_press_speed")
        val REMEMBER_BRIGHTNESS = booleanPreferencesKey("remember_brightness")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume")
        val AUTO_PLAY_NEXT_ENABLED = booleanPreferencesKey("auto_play_next_enabled")
        val AMBIENT_MODE_ENABLED = booleanPreferencesKey("ambient_mode_enabled")
        val BACKGROUND_PLAYBACK = booleanPreferencesKey("background_playback")
        val AUTO_ENTER_PIP_ENABLED = booleanPreferencesKey("auto_enter_pip_enabled")
        val GESTURES_ENABLED = booleanPreferencesKey("gestures_enabled")
        val BRIGHTNESS_GESTURE_ENABLED = booleanPreferencesKey("brightness_gesture_enabled")
        val VOLUME_GESTURE_ENABLED = booleanPreferencesKey("volume_gesture_enabled")
        val SEEK_GESTURE_ENABLED = booleanPreferencesKey("seek_gesture_enabled")
        val PINCH_ZOOM_ENABLED = booleanPreferencesKey("pinch_zoom_enabled")
        val SWIPE_DISMISS_ENABLED = booleanPreferencesKey("swipe_dismiss_enabled")
        val GESTURE_SENSITIVITY = stringPreferencesKey("gesture_sensitivity")
        val VOLUME_BOOST_ENABLED = booleanPreferencesKey("volume_boost_enabled")
        val VOLUME_BOOST_LEVEL_PERCENT = intPreferencesKey("volume_boost_level_percent")
        val SUBTITLE_FONT_SIZE_SP = floatPreferencesKey("subtitle_font_size_sp")
        val SUBTITLE_FONT_COLOR = stringPreferencesKey("subtitle_font_color")
        val SUBTITLE_BG_OPACITY = floatPreferencesKey("subtitle_bg_opacity")
        val PRIVATE_VAULT_PIN = stringPreferencesKey("private_vault_pin")
        val PRIVATE_VAULT_SALT = stringPreferencesKey("private_vault_salt")
        val PRIVATE_VAULT_BIOMETRIC = booleanPreferencesKey("private_vault_biometric")
        val PRIVATE_VAULT_AUTO_LOCK_SECONDS = intPreferencesKey("private_vault_auto_lock_seconds")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val IS_GRID_VIEW = booleanPreferencesKey("is_grid_view")
        val SORT_ORDER_KEY = stringPreferencesKey("sort_order_key")
        val SHOW_THUMBNAILS = booleanPreferencesKey("show_thumbnails")
        val SHOW_DURATION_BADGE = booleanPreferencesKey("show_duration_badge")
        val SHOW_RESOLUTION_BADGE = booleanPreferencesKey("show_resolution_badge")
        val SHOW_SIZE_BADGE = booleanPreferencesKey("show_size_badge")
        val SHOW_FORMAT_BADGE = booleanPreferencesKey("show_format_badge")
        val SHOW_FOLDER_LABEL = booleanPreferencesKey("show_folder_label")
        val SHOW_PROGRESS_BAR = booleanPreferencesKey("show_progress_bar")
        val UPDATE_REPO_SLUG = stringPreferencesKey("update_repo_slug")
        val NOTIFY_PLAYBACK_CONTROLS = booleanPreferencesKey("notify_playback_controls")
        val NOTIFY_APP_UPDATES = booleanPreferencesKey("notify_app_updates")
        val NOTIFY_SHARE_TRANSFERS = booleanPreferencesKey("notify_share_transfers")
        val NOTIFY_NEW_VIDEOS = booleanPreferencesKey("notify_new_videos")
        val LAST_NOTIFIED_UPDATE_VERSION = stringPreferencesKey("last_notified_update_version")
        val KNOWN_VIDEO_BASELINE_INITIALIZED = booleanPreferencesKey("known_video_baseline_initialized")
        val AUTO_CLEAN_CACHE_ENABLED = booleanPreferencesKey("auto_clean_cache_enabled")
        val AUTO_CLEAN_THRESHOLD_MB = intPreferencesKey("auto_clean_threshold_mb")
        val PREFERRED_DECODER_MODE = stringPreferencesKey("preferred_decoder_mode")
        val GROUP_EPISODES_ENABLED = booleanPreferencesKey("group_episodes_enabled")
        val SUBTITLE_BOLD = booleanPreferencesKey("subtitle_bold")
        val SUBTITLE_EDGE_STYLE = stringPreferencesKey("subtitle_edge_style")
        val SUBTITLE_BOTTOM_MARGIN_DP = intPreferencesKey("subtitle_bottom_margin_dp")
        val EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folders")
        val LAST_PLAYER_BRIGHTNESS = floatPreferencesKey("last_player_brightness")
        val GESTURE_LOCK_MODE = stringPreferencesKey("gesture_lock_mode")
        val LAST_STREAM_ID = stringPreferencesKey("last_stream_id")
        val AUTO_RECONNECT_STREAM = booleanPreferencesKey("auto_reconnect_stream")
        val PLAYBACK_PROFILES_JSON = stringPreferencesKey("playback_profiles_json")
        val COMPACT_TV_GRID_STREAMS = booleanPreferencesKey("compact_tv_grid_streams")
    }

    val preferencesFlow: Flow<PlayerPreferences> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            PlayerPreferences(
                themeMode = preferences[PreferenceKeys.THEME_MODE] ?: "system",
                accentColor = preferences[PreferenceKeys.ACCENT_COLOR] ?: "purple",
                useDynamicColor = preferences[PreferenceKeys.USE_DYNAMIC_COLOR] ?: false,
                motionStyle = preferences[PreferenceKeys.MOTION_STYLE] ?: "fluid",
                defaultSpeed = preferences[PreferenceKeys.DEFAULT_SPEED] ?: 1.0f,
                defaultResizeMode = preferences[PreferenceKeys.DEFAULT_RESIZE_MODE] ?: "fit",
                doubleTapSeekSeconds = preferences[PreferenceKeys.DOUBLE_TAP_SEEK_SECONDS] ?: 10,
                longPressSpeed = preferences[PreferenceKeys.LONG_PRESS_SPEED] ?: 2.0f,
                rememberBrightness = preferences[PreferenceKeys.REMEMBER_BRIGHTNESS] ?: false,
                autoResume = preferences[PreferenceKeys.AUTO_RESUME] ?: true,
                autoPlayNextEnabled = preferences[PreferenceKeys.AUTO_PLAY_NEXT_ENABLED] ?: true,
                ambientModeEnabled = preferences[PreferenceKeys.AMBIENT_MODE_ENABLED] ?: false,
                backgroundPlayback = preferences[PreferenceKeys.BACKGROUND_PLAYBACK] ?: false,
                autoEnterPipEnabled = preferences[PreferenceKeys.AUTO_ENTER_PIP_ENABLED] ?: false,
                gesturesEnabled = preferences[PreferenceKeys.GESTURES_ENABLED] ?: true,
                brightnessGestureEnabled = preferences[PreferenceKeys.BRIGHTNESS_GESTURE_ENABLED] ?: true,
                volumeGestureEnabled = preferences[PreferenceKeys.VOLUME_GESTURE_ENABLED] ?: true,
                seekGestureEnabled = preferences[PreferenceKeys.SEEK_GESTURE_ENABLED] ?: true,
                pinchZoomEnabled = preferences[PreferenceKeys.PINCH_ZOOM_ENABLED] ?: true,
                swipeDismissEnabled = preferences[PreferenceKeys.SWIPE_DISMISS_ENABLED] ?: true,
                gestureSensitivity = preferences[PreferenceKeys.GESTURE_SENSITIVITY] ?: "balanced",
                volumeBoostEnabled = preferences[PreferenceKeys.VOLUME_BOOST_ENABLED] ?: false,
                volumeBoostLevelPercent = (preferences[PreferenceKeys.VOLUME_BOOST_LEVEL_PERCENT] ?: 135)
                    .coerceIn(100, 200),
                subtitleFontSizeSp = preferences[PreferenceKeys.SUBTITLE_FONT_SIZE_SP] ?: 18f,
                subtitleFontColor = preferences[PreferenceKeys.SUBTITLE_FONT_COLOR] ?: "#FFFFFF",
                subtitleBgOpacity = preferences[PreferenceKeys.SUBTITLE_BG_OPACITY] ?: 0.5f,
                privateVaultPin = preferences[PreferenceKeys.PRIVATE_VAULT_PIN] ?: "",
                privateVaultSalt = preferences[PreferenceKeys.PRIVATE_VAULT_SALT] ?: "",
                privateVaultBiometric = preferences[PreferenceKeys.PRIVATE_VAULT_BIOMETRIC] ?: false,
                privateVaultAutoLockSeconds = (preferences[PreferenceKeys.PRIVATE_VAULT_AUTO_LOCK_SECONDS] ?: 60)
                    .let { if (it in listOf(30, 60, 120, 300)) it else 60 },
                appLanguage = preferences[PreferenceKeys.APP_LANGUAGE] ?: "en",
                isGridView = preferences[PreferenceKeys.IS_GRID_VIEW] ?: false,
                sortOrderKey = preferences[PreferenceKeys.SORT_ORDER_KEY] ?: "DATE_DESC",
                showThumbnails = preferences[PreferenceKeys.SHOW_THUMBNAILS] ?: true,
                showDurationBadge = preferences[PreferenceKeys.SHOW_DURATION_BADGE] ?: true,
                showResolutionBadge = preferences[PreferenceKeys.SHOW_RESOLUTION_BADGE] ?: true,
                showSizeBadge = preferences[PreferenceKeys.SHOW_SIZE_BADGE] ?: true,
                showFormatBadge = preferences[PreferenceKeys.SHOW_FORMAT_BADGE] ?: true,
                showFolderLabel = preferences[PreferenceKeys.SHOW_FOLDER_LABEL] ?: true,
                showProgressBar = preferences[PreferenceKeys.SHOW_PROGRESS_BAR] ?: true,
                updateRepoSlug = preferences[PreferenceKeys.UPDATE_REPO_SLUG] ?: "",
                notifyPlaybackControls = preferences[PreferenceKeys.NOTIFY_PLAYBACK_CONTROLS] ?: true,
                notifyAppUpdates = preferences[PreferenceKeys.NOTIFY_APP_UPDATES] ?: true,
                notifyShareTransfers = preferences[PreferenceKeys.NOTIFY_SHARE_TRANSFERS] ?: true,
                notifyNewVideos = preferences[PreferenceKeys.NOTIFY_NEW_VIDEOS] ?: true,
                lastNotifiedUpdateVersion = preferences[PreferenceKeys.LAST_NOTIFIED_UPDATE_VERSION] ?: "",
                knownVideoBaselineInitialized = preferences[PreferenceKeys.KNOWN_VIDEO_BASELINE_INITIALIZED] ?: false,
                autoCleanCacheEnabled = preferences[PreferenceKeys.AUTO_CLEAN_CACHE_ENABLED] ?: false,
                autoCleanThresholdMb = (preferences[PreferenceKeys.AUTO_CLEAN_THRESHOLD_MB] ?: 250)
                    .let { if (it in listOf(100, 250, 500, 1024)) it else 250 },
                preferredDecoderMode = preferences[PreferenceKeys.PREFERRED_DECODER_MODE] ?: "auto",
                groupEpisodesEnabled = preferences[PreferenceKeys.GROUP_EPISODES_ENABLED] ?: false,
                subtitleBold = preferences[PreferenceKeys.SUBTITLE_BOLD] ?: false,
                subtitleEdgeStyle = preferences[PreferenceKeys.SUBTITLE_EDGE_STYLE] ?: "shadow",
                subtitleBottomMarginDp = (preferences[PreferenceKeys.SUBTITLE_BOTTOM_MARGIN_DP] ?: 24).coerceIn(8, 120),
                excludedFolders = preferences[PreferenceKeys.EXCLUDED_FOLDERS] ?: emptySet(),
                lastPlayerBrightness = preferences[PreferenceKeys.LAST_PLAYER_BRIGHTNESS] ?: -1f,
                gestureLockMode = preferences[PreferenceKeys.GESTURE_LOCK_MODE] ?: "FULL",
                lastStreamId = preferences[PreferenceKeys.LAST_STREAM_ID] ?: "",
                autoReconnectStream = preferences[PreferenceKeys.AUTO_RECONNECT_STREAM] ?: true,
                playbackProfilesJson = preferences[PreferenceKeys.PLAYBACK_PROFILES_JSON] ?: "{}",
                compactTvGridStreams = preferences[PreferenceKeys.COMPACT_TV_GRID_STREAMS] ?: false
            )
        }

    private suspend inline fun editPreferences(crossinline block: (MutablePreferences) -> Unit) {
        withContext(Dispatchers.IO) {
            context.dataStore.edit { prefs -> block(prefs) }
        }
    }

    suspend fun setThemeMode(mode: String) {
        editPreferences { it[PreferenceKeys.THEME_MODE] = mode }
        com.example.widget.ToWatchMiniPlayerWidgetProvider.notifyStateChanged(context)
    }

    suspend fun setAccentColor(accent: String) {
        editPreferences {
            it[PreferenceKeys.ACCENT_COLOR] = accent
            it[PreferenceKeys.USE_DYNAMIC_COLOR] = false
        }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setMotionStyle(style: String) {
        val normalized = when (style.lowercase()) {
            "snappy" -> "snappy"
            "reduced" -> "reduced"
            else -> "fluid"
        }
        editPreferences { it[PreferenceKeys.MOTION_STYLE] = normalized }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        editPreferences { it[PreferenceKeys.DEFAULT_SPEED] = speed }
    }

    suspend fun setDefaultResizeMode(mode: String) {
        editPreferences { it[PreferenceKeys.DEFAULT_RESIZE_MODE] = mode }
    }

    suspend fun setDoubleTapSeekSeconds(seconds: Int) {
        editPreferences { it[PreferenceKeys.DOUBLE_TAP_SEEK_SECONDS] = seconds }
    }

    suspend fun setLongPressSpeed(speed: Float) {
        editPreferences { it[PreferenceKeys.LONG_PRESS_SPEED] = speed }
    }

    suspend fun setRememberBrightness(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.REMEMBER_BRIGHTNESS] = enabled }
    }

    suspend fun setAutoResume(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.AUTO_RESUME] = enabled }
    }

    suspend fun setAutoPlayNextEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.AUTO_PLAY_NEXT_ENABLED] = enabled }
    }

    suspend fun setAmbientModeEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.AMBIENT_MODE_ENABLED] = enabled }
    }

    suspend fun setBackgroundPlayback(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.BACKGROUND_PLAYBACK] = enabled }
    }

    suspend fun setAutoEnterPipEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.AUTO_ENTER_PIP_ENABLED] = enabled }
    }

    suspend fun setGesturesEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.GESTURES_ENABLED] = enabled }
    }

    suspend fun setBrightnessGestureEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.BRIGHTNESS_GESTURE_ENABLED] = enabled }
    }

    suspend fun setVolumeGestureEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.VOLUME_GESTURE_ENABLED] = enabled }
    }

    suspend fun setSeekGestureEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.SEEK_GESTURE_ENABLED] = enabled }
    }

    suspend fun setPinchZoomEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.PINCH_ZOOM_ENABLED] = enabled }
    }

    suspend fun setSwipeDismissEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.SWIPE_DISMISS_ENABLED] = enabled }
    }

    suspend fun setGestureSensitivity(sensitivity: String) {
        val normalized = when (sensitivity.lowercase()) {
            "low" -> "low"
            "high" -> "high"
            else -> "balanced"
        }
        editPreferences { it[PreferenceKeys.GESTURE_SENSITIVITY] = normalized }
    }

    suspend fun setVolumeBoostEnabled(enabled: Boolean) {
        editPreferences {
            it[PreferenceKeys.VOLUME_BOOST_ENABLED] = enabled
            if (enabled) {
                val cur = it[PreferenceKeys.VOLUME_BOOST_LEVEL_PERCENT] ?: 135
                if (cur <= 100) {
                    it[PreferenceKeys.VOLUME_BOOST_LEVEL_PERCENT] = 135
                }
            }
        }
    }

    suspend fun setVolumeBoostLevelPercent(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        editPreferences {
            it[PreferenceKeys.VOLUME_BOOST_LEVEL_PERCENT] = clamped
            if (clamped > 100) {
                it[PreferenceKeys.VOLUME_BOOST_ENABLED] = true
            }
        }
    }

    suspend fun setSubtitleFontSize(sizeSp: Float) {
        editPreferences { it[PreferenceKeys.SUBTITLE_FONT_SIZE_SP] = sizeSp }
    }

    suspend fun setSubtitleFontColor(hex: String) {
        editPreferences { it[PreferenceKeys.SUBTITLE_FONT_COLOR] = hex }
    }

    suspend fun setSubtitleBgOpacity(opacity: Float) {
        editPreferences { it[PreferenceKeys.SUBTITLE_BG_OPACITY] = opacity }
    }

    suspend fun setPrivateVaultPin(pinHash: String, salt: String = "") {
        editPreferences {
            it[PreferenceKeys.PRIVATE_VAULT_PIN] = pinHash
            if (salt.isNotEmpty()) {
                it[PreferenceKeys.PRIVATE_VAULT_SALT] = salt
            } else {
                it.remove(PreferenceKeys.PRIVATE_VAULT_SALT)
            }
        }
    }

    suspend fun setPrivateVaultBiometric(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.PRIVATE_VAULT_BIOMETRIC] = enabled }
    }

    suspend fun setPrivateVaultAutoLockSeconds(seconds: Int) {
        val safeSeconds = if (seconds in listOf(30, 60, 120, 300)) seconds else 60
        editPreferences { it[PreferenceKeys.PRIVATE_VAULT_AUTO_LOCK_SECONDS] = safeSeconds }
    }

    suspend fun setAppLanguage(lang: String) {
        editPreferences { it[PreferenceKeys.APP_LANGUAGE] = lang }
    }

    suspend fun setGridView(isGrid: Boolean) {
        editPreferences { it[PreferenceKeys.IS_GRID_VIEW] = isGrid }
    }

    suspend fun toggleGridView() {
        editPreferences { prefs ->
            val current = prefs[PreferenceKeys.IS_GRID_VIEW] ?: false
            prefs[PreferenceKeys.IS_GRID_VIEW] = !current
        }
    }

    suspend fun setSortOrderKey(sortOrderKey: String) {
        editPreferences { it[PreferenceKeys.SORT_ORDER_KEY] = sortOrderKey }
    }

    suspend fun setShowThumbnails(show: Boolean) {
        editPreferences { it[PreferenceKeys.SHOW_THUMBNAILS] = show }
    }

    suspend fun setShowDurationBadge(show: Boolean) {
        editPreferences { it[PreferenceKeys.SHOW_DURATION_BADGE] = show }
    }

    suspend fun setShowResolutionBadge(show: Boolean) {
        editPreferences { it[PreferenceKeys.SHOW_RESOLUTION_BADGE] = show }
    }

    suspend fun setShowSizeBadge(show: Boolean) {
        editPreferences { it[PreferenceKeys.SHOW_SIZE_BADGE] = show }
    }

    suspend fun setShowFormatBadge(show: Boolean) {
        editPreferences { it[PreferenceKeys.SHOW_FORMAT_BADGE] = show }
    }

    suspend fun setShowFolderLabel(show: Boolean) {
        editPreferences { it[PreferenceKeys.SHOW_FOLDER_LABEL] = show }
    }

    suspend fun setShowProgressBar(show: Boolean) {
        editPreferences { it[PreferenceKeys.SHOW_PROGRESS_BAR] = show }
    }

    suspend fun setUpdateRepoSlug(slug: String) {
        editPreferences { it[PreferenceKeys.UPDATE_REPO_SLUG] = slug.trim() }
    }

    suspend fun setNotifyPlaybackControls(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.NOTIFY_PLAYBACK_CONTROLS] = enabled }
    }

    suspend fun setNotifyAppUpdates(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.NOTIFY_APP_UPDATES] = enabled }
    }

    suspend fun setNotifyShareTransfers(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.NOTIFY_SHARE_TRANSFERS] = enabled }
    }

    suspend fun setNotifyNewVideos(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.NOTIFY_NEW_VIDEOS] = enabled }
    }

    suspend fun setLastNotifiedUpdateVersion(version: String) {
        editPreferences { it[PreferenceKeys.LAST_NOTIFIED_UPDATE_VERSION] = version.trim() }
    }

    suspend fun setKnownVideoBaselineInitialized(initialized: Boolean) {
        editPreferences { it[PreferenceKeys.KNOWN_VIDEO_BASELINE_INITIALIZED] = initialized }
    }

    suspend fun setAutoCleanCacheEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.AUTO_CLEAN_CACHE_ENABLED] = enabled }
    }

    suspend fun setAutoCleanThresholdMb(thresholdMb: Int) {
        val safeMb = if (thresholdMb in listOf(100, 250, 500, 1024)) thresholdMb else 250
        editPreferences { it[PreferenceKeys.AUTO_CLEAN_THRESHOLD_MB] = safeMb }
    }

    suspend fun setPreferredDecoderMode(mode: String) {
        val safe = when (mode.lowercase()) {
            "hw" -> "hw"
            "sw" -> "sw"
            else -> "auto"
        }
        editPreferences { it[PreferenceKeys.PREFERRED_DECODER_MODE] = safe }
    }

    suspend fun setGroupEpisodesEnabled(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.GROUP_EPISODES_ENABLED] = enabled }
    }

    suspend fun setSubtitleBold(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.SUBTITLE_BOLD] = enabled }
    }

    suspend fun setSubtitleEdgeStyle(style: String) {
        val safe = when (style.lowercase()) {
            "none" -> "none"
            "outline" -> "outline"
            else -> "shadow"
        }
        editPreferences { it[PreferenceKeys.SUBTITLE_EDGE_STYLE] = safe }
    }

    suspend fun setSubtitleBottomMarginDp(marginDp: Int) {
        editPreferences { it[PreferenceKeys.SUBTITLE_BOTTOM_MARGIN_DP] = marginDp.coerceIn(8, 120) }
    }

    suspend fun setExcludedFolders(folders: Set<String>) {
        val normalized = folders.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        editPreferences { it[PreferenceKeys.EXCLUDED_FOLDERS] = normalized }
    }

    suspend fun toggleExcludedFolder(folderName: String) {
        val target = folderName.trim()
        if (target.isEmpty()) return
        editPreferences { prefs ->
            val current = prefs[PreferenceKeys.EXCLUDED_FOLDERS]?.toMutableSet() ?: mutableSetOf()
            val match = current.firstOrNull { it.equals(target, ignoreCase = true) }
            if (match != null) current.remove(match) else current.add(target)
            prefs[PreferenceKeys.EXCLUDED_FOLDERS] = current
        }
    }

    suspend fun setLastPlayerBrightness(level: Float) {
        val safe = if (level < 0f) -1f else level.coerceIn(0.01f, 1.0f)
        editPreferences { it[PreferenceKeys.LAST_PLAYER_BRIGHTNESS] = safe }
    }

    suspend fun setGestureLockMode(mode: String) {
        val safe = if (mode.equals("GESTURES_ONLY", ignoreCase = true)) "GESTURES_ONLY" else "FULL"
        editPreferences { it[PreferenceKeys.GESTURE_LOCK_MODE] = safe }
    }

    suspend fun setLastStreamId(streamId: String) {
        editPreferences { it[PreferenceKeys.LAST_STREAM_ID] = streamId.trim() }
    }

    suspend fun setAutoReconnectStream(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.AUTO_RECONNECT_STREAM] = enabled }
    }

    suspend fun setPlaybackProfilesJson(json: String) {
        editPreferences { it[PreferenceKeys.PLAYBACK_PROFILES_JSON] = json }
    }

    suspend fun setCompactTvGridStreams(enabled: Boolean) {
        editPreferences { it[PreferenceKeys.COMPACT_TV_GRID_STREAMS] = enabled }
    }

    suspend fun resetNonSecuritySettings() {
        editPreferences { prefs ->
            val vaultPin = prefs[PreferenceKeys.PRIVATE_VAULT_PIN]
            val vaultSalt = prefs[PreferenceKeys.PRIVATE_VAULT_SALT]
            val vaultBio = prefs[PreferenceKeys.PRIVATE_VAULT_BIOMETRIC]
            val vaultAutoLock = prefs[PreferenceKeys.PRIVATE_VAULT_AUTO_LOCK_SECONDS]
            prefs.clear()
            if (!vaultPin.isNullOrEmpty()) prefs[PreferenceKeys.PRIVATE_VAULT_PIN] = vaultPin
            if (!vaultSalt.isNullOrEmpty()) prefs[PreferenceKeys.PRIVATE_VAULT_SALT] = vaultSalt
            if (vaultBio != null) prefs[PreferenceKeys.PRIVATE_VAULT_BIOMETRIC] = vaultBio
            if (vaultAutoLock != null) prefs[PreferenceKeys.PRIVATE_VAULT_AUTO_LOCK_SECONDS] = vaultAutoLock
        }
    }
}
