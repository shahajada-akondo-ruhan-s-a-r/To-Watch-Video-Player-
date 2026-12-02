package com.example.data.datastore

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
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
    val backgroundPlayback: Boolean = false,
    val gesturesEnabled: Boolean = true,
    val brightnessGestureEnabled: Boolean = true,
    val volumeGestureEnabled: Boolean = true,
    val seekGestureEnabled: Boolean = true,
    val pinchZoomEnabled: Boolean = true,
    val swipeDismissEnabled: Boolean = true,
    val gestureSensitivity: String = "balanced", // low, balanced, high
    val volumeBoostEnabled: Boolean = false,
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
    val updateRepoSlug: String = ""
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
        val BACKGROUND_PLAYBACK = booleanPreferencesKey("background_playback")
        val GESTURES_ENABLED = booleanPreferencesKey("gestures_enabled")
        val BRIGHTNESS_GESTURE_ENABLED = booleanPreferencesKey("brightness_gesture_enabled")
        val VOLUME_GESTURE_ENABLED = booleanPreferencesKey("volume_gesture_enabled")
        val SEEK_GESTURE_ENABLED = booleanPreferencesKey("seek_gesture_enabled")
        val PINCH_ZOOM_ENABLED = booleanPreferencesKey("pinch_zoom_enabled")
        val SWIPE_DISMISS_ENABLED = booleanPreferencesKey("swipe_dismiss_enabled")
        val GESTURE_SENSITIVITY = stringPreferencesKey("gesture_sensitivity")
        val VOLUME_BOOST_ENABLED = booleanPreferencesKey("volume_boost_enabled")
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
                backgroundPlayback = preferences[PreferenceKeys.BACKGROUND_PLAYBACK] ?: false,
                gesturesEnabled = preferences[PreferenceKeys.GESTURES_ENABLED] ?: true,
                brightnessGestureEnabled = preferences[PreferenceKeys.BRIGHTNESS_GESTURE_ENABLED] ?: true,
                volumeGestureEnabled = preferences[PreferenceKeys.VOLUME_GESTURE_ENABLED] ?: true,
                seekGestureEnabled = preferences[PreferenceKeys.SEEK_GESTURE_ENABLED] ?: true,
                pinchZoomEnabled = preferences[PreferenceKeys.PINCH_ZOOM_ENABLED] ?: true,
                swipeDismissEnabled = preferences[PreferenceKeys.SWIPE_DISMISS_ENABLED] ?: true,
                gestureSensitivity = preferences[PreferenceKeys.GESTURE_SENSITIVITY] ?: "balanced",
                volumeBoostEnabled = preferences[PreferenceKeys.VOLUME_BOOST_ENABLED] ?: false,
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
                updateRepoSlug = preferences[PreferenceKeys.UPDATE_REPO_SLUG] ?: ""
            )
        }

    suspend fun setThemeMode(mode: String) {
        context.dataStore.edit { it[PreferenceKeys.THEME_MODE] = mode }
    }

    suspend fun setAccentColor(accent: String) {
        context.dataStore.edit {
            it[PreferenceKeys.ACCENT_COLOR] = accent
            it[PreferenceKeys.USE_DYNAMIC_COLOR] = false
        }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setMotionStyle(style: String) {
        val normalized = when (style.lowercase()) {
            "snappy" -> "snappy"
            "reduced" -> "reduced"
            else -> "fluid"
        }
        context.dataStore.edit { it[PreferenceKeys.MOTION_STYLE] = normalized }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        context.dataStore.edit { it[PreferenceKeys.DEFAULT_SPEED] = speed }
    }

    suspend fun setDefaultResizeMode(mode: String) {
        context.dataStore.edit { it[PreferenceKeys.DEFAULT_RESIZE_MODE] = mode }
    }

    suspend fun setDoubleTapSeekSeconds(seconds: Int) {
        context.dataStore.edit { it[PreferenceKeys.DOUBLE_TAP_SEEK_SECONDS] = seconds }
    }

    suspend fun setLongPressSpeed(speed: Float) {
        context.dataStore.edit { it[PreferenceKeys.LONG_PRESS_SPEED] = speed }
    }

    suspend fun setRememberBrightness(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.REMEMBER_BRIGHTNESS] = enabled }
    }

    suspend fun setAutoResume(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.AUTO_RESUME] = enabled }
    }

    suspend fun setBackgroundPlayback(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.BACKGROUND_PLAYBACK] = enabled }
    }

    suspend fun setGesturesEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.GESTURES_ENABLED] = enabled }
    }

    suspend fun setBrightnessGestureEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.BRIGHTNESS_GESTURE_ENABLED] = enabled }
    }

    suspend fun setVolumeGestureEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.VOLUME_GESTURE_ENABLED] = enabled }
    }

    suspend fun setSeekGestureEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.SEEK_GESTURE_ENABLED] = enabled }
    }

    suspend fun setPinchZoomEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.PINCH_ZOOM_ENABLED] = enabled }
    }

    suspend fun setSwipeDismissEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.SWIPE_DISMISS_ENABLED] = enabled }
    }

    suspend fun setGestureSensitivity(sensitivity: String) {
        val normalized = when (sensitivity.lowercase()) {
            "low" -> "low"
            "high" -> "high"
            else -> "balanced"
        }
        context.dataStore.edit { it[PreferenceKeys.GESTURE_SENSITIVITY] = normalized }
    }

    suspend fun setVolumeBoostEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.VOLUME_BOOST_ENABLED] = enabled }
    }

    suspend fun setSubtitleFontSize(sizeSp: Float) {
        context.dataStore.edit { it[PreferenceKeys.SUBTITLE_FONT_SIZE_SP] = sizeSp }
    }

    suspend fun setSubtitleFontColor(hex: String) {
        context.dataStore.edit { it[PreferenceKeys.SUBTITLE_FONT_COLOR] = hex }
    }

    suspend fun setSubtitleBgOpacity(opacity: Float) {
        context.dataStore.edit { it[PreferenceKeys.SUBTITLE_BG_OPACITY] = opacity }
    }

    suspend fun setPrivateVaultPin(pinHash: String, salt: String = "") {
        context.dataStore.edit {
            it[PreferenceKeys.PRIVATE_VAULT_PIN] = pinHash
            if (salt.isNotEmpty()) {
                it[PreferenceKeys.PRIVATE_VAULT_SALT] = salt
            } else {
                it.remove(PreferenceKeys.PRIVATE_VAULT_SALT)
            }
        }
    }

    suspend fun setPrivateVaultBiometric(enabled: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.PRIVATE_VAULT_BIOMETRIC] = enabled }
    }

    suspend fun setPrivateVaultAutoLockSeconds(seconds: Int) {
        val safeSeconds = if (seconds in listOf(30, 60, 120, 300)) seconds else 60
        context.dataStore.edit { it[PreferenceKeys.PRIVATE_VAULT_AUTO_LOCK_SECONDS] = safeSeconds }
    }

    suspend fun setAppLanguage(lang: String) {
        context.dataStore.edit { it[PreferenceKeys.APP_LANGUAGE] = lang }
    }

    suspend fun setGridView(isGrid: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.IS_GRID_VIEW] = isGrid }
    }

    suspend fun toggleGridView() {
        context.dataStore.edit { prefs ->
            val current = prefs[PreferenceKeys.IS_GRID_VIEW] ?: false
            prefs[PreferenceKeys.IS_GRID_VIEW] = !current
        }
    }

    suspend fun setSortOrderKey(sortOrderKey: String) {
        context.dataStore.edit { it[PreferenceKeys.SORT_ORDER_KEY] = sortOrderKey }
    }

    suspend fun setShowThumbnails(show: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.SHOW_THUMBNAILS] = show }
    }

    suspend fun setShowDurationBadge(show: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.SHOW_DURATION_BADGE] = show }
    }

    suspend fun setShowResolutionBadge(show: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.SHOW_RESOLUTION_BADGE] = show }
    }

    suspend fun setShowSizeBadge(show: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.SHOW_SIZE_BADGE] = show }
    }

    suspend fun setShowFormatBadge(show: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.SHOW_FORMAT_BADGE] = show }
    }

    suspend fun setShowFolderLabel(show: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.SHOW_FOLDER_LABEL] = show }
    }

    suspend fun setShowProgressBar(show: Boolean) {
        context.dataStore.edit { it[PreferenceKeys.SHOW_PROGRESS_BAR] = show }
    }

    suspend fun setUpdateRepoSlug(slug: String) {
        context.dataStore.edit { it[PreferenceKeys.UPDATE_REPO_SLUG] = slug.trim() }
    }

    suspend fun resetNonSecuritySettings() {
        context.dataStore.edit { prefs ->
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
