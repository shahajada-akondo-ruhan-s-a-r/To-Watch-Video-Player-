package com.example.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

enum class AppWidthClass {
    COMPACT,  // < 600.dp (Phones portrait)
    MEDIUM,   // 600.dp .. 839.dp (Foldables, small tablets, phones landscape)
    EXPANDED, // >= 840.dp (Tablets, desktop/freeform)
    TV_10FT   // Android TV / Google TV 10-foot experience
}

data class DeviceFormFactorProfile(
    val isTvDevice: Boolean = false,
    val hasTouchScreen: Boolean = true,
    val hasCamera: Boolean = true,
    val supportsPip: Boolean = true,
    val overscanHorizontal: Dp = 0.dp,
    val overscanVertical: Dp = 0.dp
) {
    val showTouchOnlyHints: Boolean
        get() = !isTvDevice && hasTouchScreen

    val showCameraQrScanner: Boolean
        get() = !isTvDevice && hasCamera

    val showQrQuickAction: Boolean
        get() = !isTvDevice
}

fun resolveDeviceFormFactorProfile(
    isTelevisionUiMode: Boolean,
    hasTouchFeature: Boolean,
    hasCameraFeature: Boolean,
    supportsPipFeature: Boolean
): DeviceFormFactorProfile {
    return DeviceFormFactorProfile(
        isTvDevice = isTelevisionUiMode,
        hasTouchScreen = hasTouchFeature,
        hasCamera = hasCameraFeature,
        supportsPip = supportsPipFeature,
        overscanHorizontal = if (isTelevisionUiMode) 28.dp else 0.dp,
        overscanVertical = if (isTelevisionUiMode) 18.dp else 0.dp
    )
}

fun detectDeviceFormFactorProfile(context: Context): DeviceFormFactorProfile {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTvByManager = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val isTvByConfig = (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
        Configuration.UI_MODE_TYPE_TELEVISION
    val pm = context.packageManager
    val isTvByFeature = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    val hasTouch = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    val hasCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    val supportsPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        pm.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    return resolveDeviceFormFactorProfile(
        isTelevisionUiMode = isTvByManager || isTvByConfig || (isTvByFeature && !hasTouch),
        hasTouchFeature = hasTouch,
        hasCameraFeature = hasCamera,
        supportsPipFeature = supportsPip
    )
}

val LocalDeviceProfile = staticCompositionLocalOf { DeviceFormFactorProfile() }

data class AdaptiveMetrics(
    val widthClass: AppWidthClass,
    val isLandscape: Boolean,
    val isShortHeight: Boolean,
    val isNarrowPhone: Boolean,
    val gridColumns: Int,
    val listColumns: Int,
    val folderColumns: Int,
    val toolColumns: Int,
    val contentMaxWidth: Dp,
    val horizontalPadding: Dp,
    val carouselCardWidth: Dp,
    val isTv: Boolean = false,
    val supportsSplitPane: Boolean = false,
    val overscanHorizontal: Dp = 0.dp,
    val overscanVertical: Dp = 0.dp,
    val focusScale: Float = 1.02f
) {
    val useNavigationRail: Boolean
        get() = isTv || widthClass != AppWidthClass.COMPACT || isLandscape
}

val LocalAdaptiveMetrics = staticCompositionLocalOf {
    computeAdaptiveMetrics(412.dp, 915.dp, isTvDevice = false)
}

val LocalResponsiveWindowHeightDp = staticCompositionLocalOf { 0f }

fun computeAdaptiveMetrics(
    maxWidth: Dp,
    maxHeight: Dp,
    isTvDevice: Boolean = false
): AdaptiveMetrics {
    val isLandscape = maxWidth > maxHeight
    val isShortHeight = maxHeight < 520.dp
    val isNarrowPhone = !isTvDevice && maxWidth < 380.dp

    if (isTvDevice) {
        return AdaptiveMetrics(
            widthClass = AppWidthClass.TV_10FT,
            isLandscape = isLandscape,
            isShortHeight = isShortHeight,
            isNarrowPhone = false,
            gridColumns = if (maxWidth >= 1150.dp) 5 else 4,
            listColumns = if (maxWidth >= 1000.dp) 2 else 1,
            folderColumns = if (maxWidth >= 1150.dp) 4 else 3,
            toolColumns = 4,
            contentMaxWidth = 1480.dp,
            horizontalPadding = 28.dp,
            carouselCardWidth = 248.dp,
            isTv = true,
            supportsSplitPane = maxWidth >= 840.dp && maxHeight >= 460.dp,
            overscanHorizontal = 28.dp,
            overscanVertical = 18.dp,
            focusScale = 1.045f
        )
    }

    val widthClass = when {
        maxWidth >= 840.dp -> AppWidthClass.EXPANDED
        maxWidth >= 600.dp -> AppWidthClass.MEDIUM
        else -> AppWidthClass.COMPACT
    }

    return when (widthClass) {
        AppWidthClass.EXPANDED, AppWidthClass.TV_10FT -> AdaptiveMetrics(
            widthClass = widthClass,
            isLandscape = isLandscape,
            isShortHeight = isShortHeight,
            isNarrowPhone = false,
            gridColumns = if (maxWidth >= 1100.dp) 5 else 4,
            listColumns = 2,
            folderColumns = 3,
            toolColumns = 4,
            contentMaxWidth = 1280.dp,
            horizontalPadding = 24.dp,
            carouselCardWidth = 232.dp,
            isTv = false,
            supportsSplitPane = maxWidth >= 840.dp && maxHeight >= 480.dp,
            focusScale = 1.025f
        )
        AppWidthClass.MEDIUM -> AdaptiveMetrics(
            widthClass = widthClass,
            isLandscape = isLandscape,
            isShortHeight = isShortHeight,
            isNarrowPhone = false,
            gridColumns = 3,
            listColumns = 2,
            folderColumns = 2,
            toolColumns = 4,
            contentMaxWidth = 860.dp,
            horizontalPadding = 20.dp,
            carouselCardWidth = 216.dp,
            isTv = false,
            supportsSplitPane = maxWidth >= 760.dp && isLandscape && maxHeight >= 480.dp,
            focusScale = 1.02f
        )
        AppWidthClass.COMPACT -> AdaptiveMetrics(
            widthClass = widthClass,
            isLandscape = isLandscape,
            isShortHeight = isShortHeight,
            isNarrowPhone = isNarrowPhone,
            gridColumns = when {
                isLandscape -> 3
                maxWidth < 310.dp -> 1
                else -> 2
            },
            listColumns = if (isLandscape) 2 else 1,
            folderColumns = if (isLandscape) 2 else 1,
            toolColumns = if (isLandscape) 4 else 2,
            contentMaxWidth = Dp.Unspecified,
            horizontalPadding = 16.dp,
            carouselCardWidth = if (isLandscape) 208.dp else (maxWidth * 0.56f).coerceIn(184.dp, 232.dp),
            isTv = false,
            supportsSplitPane = false,
            focusScale = 1.015f
        )
    }
}

/**
 * Adds a high-contrast violet D-pad / keyboard focus ring and subtle spring lift
 * for Android TV, desktop keyboards, and pointer remotes while leaving touch UX crisp.
 */
fun Modifier.tvFocusHighlight(
    shape: Shape = RoundedCornerShape(16.dp),
    borderWidth: Dp? = null,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled) return@composed this
    val profile = LocalDeviceProfile.current
    val reducedMotion = LocalReducedMotion.current
    var isFocused by remember { mutableStateOf(false) }
    val targetScale = if (isFocused) (if (profile.isTvDevice) 1.045f else 1.02f) else 1f
    val scale by animateFloatAsState(
        targetValue = if (reducedMotion) 1f else targetScale,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "tv_focus_scale"
    )
    val resolvedBorderWidth = borderWidth ?: if (profile.isTvDevice) 2.5.dp else 2.dp
    val focusColor = MaterialTheme.colorScheme.primary
    val outerGlowColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (profile.isTvDevice) 0.55f else 0.35f)

    this
        .zIndex(if (isFocused) 1f else 0f)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .onFocusChanged { state ->
            isFocused = state.isFocused || state.hasFocus
        }
        .then(
            if (isFocused) {
                Modifier
                    .border(width = resolvedBorderWidth + 2.dp, color = outerGlowColor, shape = shape)
                    .border(width = resolvedBorderWidth, color = focusColor, shape = shape)
            } else {
                Modifier
            }
        )
}

@Composable
fun AdaptiveContainer(
    modifier: Modifier = Modifier,
    content: @Composable (AdaptiveMetrics) -> Unit
) {
    val deviceProfile = LocalDeviceProfile.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val metrics = remember(maxWidth, maxHeight, deviceProfile.isTvDevice) {
            computeAdaptiveMetrics(maxWidth, maxHeight, isTvDevice = deviceProfile.isTvDevice)
        }
        androidx.compose.runtime.CompositionLocalProvider(
            LocalResponsiveWindowHeightDp provides maxHeight.value.coerceAtLeast(0f)
        ) {
            content(metrics)
        }
    }
}

@Composable
fun rememberCurrentDeviceProfile(): DeviceFormFactorProfile {
    val context = LocalContext.current
    return remember(context) { detectDeviceFormFactorProfile(context) }
}

/**
 * Returns the real current window height in dp measured from the root container bounds
 * (falling back safely on API < 30 or detached previews), adapting accurately during
 * split-screen, foldables, desktop freeform resizing, and TV windows.
 */
@Composable
fun rememberResponsiveContainerHeightDp(): Float {
    val provided = LocalResponsiveWindowHeightDp.current
    if (provided > 0f) return provided
    val view = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rootPx = view.rootView?.height ?: 0
    return if (rootPx > 0) {
        with(density) { rootPx.toDp().value }
    } else {
        720f
    }
}

@Composable
fun CenteredResponsiveWrapper(
    maxWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        val innerModifier = if (maxWidth != Dp.Unspecified) {
            Modifier.fillMaxWidth().widthIn(max = maxWidth)
        } else {
            Modifier.fillMaxWidth()
        }
        Box(modifier = innerModifier) {
            content()
        }
    }
}
