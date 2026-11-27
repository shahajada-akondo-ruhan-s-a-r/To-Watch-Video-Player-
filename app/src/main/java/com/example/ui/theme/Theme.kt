package com.example.ui.theme

import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.utils.findActivity

data class ThemeModeOption(
    val key: String,
    val label: String
)

val ThemeModeOptions: List<ThemeModeOption> = listOf(
    ThemeModeOption(key = "system", label = "System (Default)"),
    ThemeModeOption(key = "light", label = "Light"),
    ThemeModeOption(key = "dark", label = "Dark"),
    ThemeModeOption(key = "amoled", label = "AMOLED Black")
)

fun resolveThemeModeLabel(themeMode: String): String {
    return ThemeModeOptions.firstOrNull { it.key == themeMode }?.label
        ?: ThemeModeOptions.first().label
}

fun resolveIsDarkTheme(themeMode: String, isSystemDark: Boolean): Boolean {
    return when (themeMode) {
        "light" -> false
        "dark", "amoled" -> true
        "system" -> isSystemDark
        else -> isSystemDark
    }
}

internal val LocalIsDarkTheme = staticCompositionLocalOf { true }
internal val LocalIsAmoledTheme = staticCompositionLocalOf { false }
internal val LocalReducedMotion = staticCompositionLocalOf { false }

private fun readSystemReducedMotion(context: android.content.Context): Boolean {
    return try {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale <= 0f
    } catch (_: Exception) {
        false
    }
}

val ToWatchShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

object ToWatchGlass {
    val TopBarHeight = 60.dp
    val CompactBarHeight = 60.dp
    val FloatingDockHeight = 62.dp
    val FloatingActionButtonSize = 58.dp
    val DockBottomClearance = 104.dp
    val CardShape = RoundedCornerShape(18.dp)
    val RowShape = RoundedCornerShape(16.dp)
    val ThumbShape = RoundedCornerShape(12.dp)
    val InputShape = RoundedCornerShape(16.dp)
    val PillShape = RoundedCornerShape(50)
    val SquircleShape = RoundedCornerShape(18.dp)
    val SheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val DialogShape = RoundedCornerShape(22.dp)

    fun expressiveGroupShape(index: Int, count: Int): RoundedCornerShape {
        return when {
            count <= 1 -> RoundedCornerShape(20.dp)
            index == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
            index == count - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
            else -> RoundedCornerShape(6.dp)
        }
    }

    @Composable
    fun cardColors(emphasized: Boolean = false): CardColors {
        val isAmoled = LocalIsAmoledTheme.current
        val isDark = LocalIsDarkTheme.current
        val container = when {
            isAmoled -> AmoledCard
            !isDark -> LightCard
            emphasized -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainer
        }
        return CardDefaults.cardColors(
            containerColor = container,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    }

    @Composable
    fun outlinedCardColors(emphasized: Boolean = false): CardColors {
        val isAmoled = LocalIsAmoledTheme.current
        val isDark = LocalIsDarkTheme.current
        val container = when {
            isAmoled -> AmoledCard
            !isDark -> LightCard
            emphasized -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainer
        }
        return CardDefaults.outlinedCardColors(
            containerColor = container,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    }

    @Composable
    fun cardElevation(emphasized: Boolean = false): CardElevation {
        val isDark = LocalIsDarkTheme.current
        return CardDefaults.cardElevation(
            defaultElevation = when {
                isDark -> 0.dp
                emphasized -> 2.dp
                else -> 1.dp
            }
        )
    }

    @Composable
    fun cardBorder(selected: Boolean = false, error: Boolean = false): BorderStroke {
        val isAmoled = LocalIsAmoledTheme.current
        val isDark = LocalIsDarkTheme.current
        val defaultAlpha = when {
            isAmoled -> 0.95f
            !isDark -> 0.90f
            else -> 0.65f
        }
        val width = when {
            selected -> 1.5.dp
            isAmoled -> 0.9.dp
            !isDark -> 0.85.dp
            else -> 0.75.dp
        }
        return BorderStroke(
            width = width,
            color = when {
                error -> MaterialTheme.colorScheme.error.copy(alpha = 0.75f)
                selected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = defaultAlpha)
            }
        )
    }

    @Composable
    fun heroBrush(): Brush {
        val isDark = LocalIsDarkTheme.current
        val isAmoled = LocalIsAmoledTheme.current
        return Brush.linearGradient(
            colors = when {
                isAmoled -> listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.04f),
                    Color.Transparent
                )
                !isDark -> listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.03f),
                    LightSurface
                )
                else -> listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.03f),
                    Color.Transparent
                )
            }
        )
    }

    @Composable
    fun subtleDivider(alpha: Float = 0.55f) {
        val isAmoled = LocalIsAmoledTheme.current
        val isDark = LocalIsDarkTheme.current
        val resolvedAlpha = if (isAmoled || !isDark) maxOf(alpha, 0.85f) else alpha
        HorizontalDivider(
            thickness = if (isAmoled || !isDark) 0.75.dp else 0.6.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = resolvedAlpha)
        )
    }

    @Composable
    fun ScrollReactiveDivider(isScrolled: Boolean) {
        val reducedMotion = LocalReducedMotion.current
        val isAmoled = LocalIsAmoledTheme.current
        val isDark = LocalIsDarkTheme.current
        val targetAlpha = when {
            isScrolled && (isAmoled || !isDark) -> 0.96f
            isScrolled -> 0.85f
            isAmoled || !isDark -> 0.45f
            else -> 0.28f
        }
        val animatedAlpha by animateFloatAsState(
            targetValue = targetAlpha,
            animationSpec = MotionSpecs.motionTween(reducedMotion, durationMillis = 180),
            label = "scroll_reactive_divider_alpha"
        )
        HorizontalDivider(
            thickness = if (isScrolled) 0.85.dp else 0.6.dp,
            color = if (isScrolled) {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = animatedAlpha)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = animatedAlpha)
            }
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun topAppBarColors(): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.surface,
        scrolledContainerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        actionIconContentColor = MaterialTheme.colorScheme.onSurface,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface
    )

    @Composable
    fun filterChipColors(): SelectableChipColors {
        val isDark = LocalIsDarkTheme.current
        return FilterChipDefaults.filterChipColors(
            containerColor = if (isDark) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            iconColor = MaterialTheme.colorScheme.primary,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
        )
    }

    @Composable
    fun filterChipBorder(selected: Boolean): BorderStroke {
        val isAmoled = LocalIsAmoledTheme.current
        val isDark = LocalIsDarkTheme.current
        return FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(
                alpha = if (isAmoled || !isDark) 0.95f else 0.60f
            ),
            selectedBorderColor = MaterialTheme.colorScheme.primary,
            borderWidth = if (isAmoled || !isDark) 0.85.dp else 0.75.dp,
            selectedBorderWidth = 1.dp
        )
    }

    @Composable
    fun textFieldColors(): TextFieldColors {
        val isAmoled = LocalIsAmoledTheme.current
        val isDark = LocalIsDarkTheme.current
        val fieldContainer = if (isDark) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface
        return OutlinedTextFieldDefaults.colors(
            focusedContainerColor = fieldContainer,
            unfocusedContainerColor = fieldContainer,
            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.90f),
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(
                alpha = if (isAmoled || !isDark) 0.95f else 0.55f
            ),
            cursorColor = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun ToWatchCompactTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    containerColor: Color = MaterialTheme.colorScheme.background,
    contentColor: Color = MaterialTheme.colorScheme.onBackground
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("compact_top_app_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ToWatchGlass.TopBarHeight)
                .padding(
                    start = if (navigationIcon != null) 6.dp else 16.dp,
                    end = 6.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (navigationIcon != null) {
                CompositionLocalProvider(LocalContentColor provides contentColor) {
                    navigationIcon()
                }
                Spacer(modifier = Modifier.width(6.dp))
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                ProvideTextStyle(
                    value = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                ) {
                    title()
                }
            }
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
        }
    }
}

@Composable
fun ToWatchExpressiveBackButton(
    onClick: () -> Unit,
    contentDescription: String = "Back",
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .size(48.dp)
            .applePressScale(interactionSource, pressedScale = 0.88f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 24.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = ToWatchGlass.cardBorder(),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun ScrollToTopPill(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) MotionSpecs.reducedEnter else {
            fadeIn(tween(170)) +
                scaleIn(initialScale = 0.82f, animationSpec = MotionSpecs.CupertinoBounceSpring) +
                slideInVertically(animationSpec = MotionSpecs.CupertinoOffsetSpring) { it / 2 }
        },
        exit = if (reducedMotion) MotionSpecs.reducedExit else {
            fadeOut(tween(130)) +
                scaleOut(targetScale = 0.84f) +
                slideOutVertically(animationSpec = MotionSpecs.CupertinoOffsetSpring) { it / 2 }
        },
        modifier = modifier
    ) {
        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            interactionSource = interactionSource,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.primary,
            border = ToWatchGlass.cardBorder(),
            shadowElevation = if (LocalIsAmoledTheme.current) 0.dp else 6.dp,
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .applePressScale(interactionSource, pressedScale = 0.90f)
                .testTag("scroll_to_top_pill")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Scroll to top",
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Top",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

val LocalDockBottomPadding = staticCompositionLocalOf { 16.dp }

@Composable
fun ToWatchTheme(
    themeMode: String = "system", // system (default), light, dark, amoled
    accentColor: String = "purple", // purple, cyan, blue, emerald, sunset, ruby, amber
    content: @Composable () -> Unit
) {
    val isSystemDark = isSystemInDarkTheme()
    val isDark = resolveIsDarkTheme(themeMode, isSystemDark)
    val isAmoled = themeMode == "amoled"

    val darkPrimaryAccent = when (accentColor) {
        "cyan" -> NeonCyan
        "blue" -> CyanBlue
        "emerald" -> EmeraldGreen
        "sunset" -> SunsetOrange
        "ruby" -> RubyRed
        "amber" -> VividAmber
        else -> BrightViolet
    }

    val darkSecondaryAccent = when (accentColor) {
        "cyan" -> ElectricBlue
        "blue" -> Color(0xFF0284C7)
        "emerald" -> Color(0xFF059669)
        "sunset" -> Color(0xFFEA580C)
        "ruby" -> CrimsonRose
        "amber" -> Color(0xFFD97706)
        else -> DeepViolet
    }

    val lightPrimaryAccent = when (accentColor) {
        "cyan" -> LightAccentCyan
        "blue" -> LightAccentBlue
        "emerald" -> LightAccentEmerald
        "sunset" -> LightAccentSunset
        "ruby" -> LightAccentRuby
        "amber" -> LightAccentAmber
        else -> LightAccentViolet
    }

    val lightSecondaryAccent = when (accentColor) {
        "cyan" -> LightAccentCyanDeep
        "blue" -> LightAccentBlueDeep
        "emerald" -> LightAccentEmeraldDeep
        "sunset" -> LightAccentSunsetDeep
        "ruby" -> LightAccentRubyDeep
        "amber" -> LightAccentAmberDeep
        else -> LightAccentVioletDeep
    }

    val onPrimaryDark = if (darkPrimaryAccent == NeonCyan || darkPrimaryAccent == VividAmber) {
        Color.Black
    } else {
        Color.White
    }

    val colorScheme = when {
        isAmoled -> {
            val amoledPrimaryContainer = lerp(AmoledBg, darkPrimaryAccent, 0.16f)
            val amoledSecondaryContainer = lerp(AmoledBg, darkSecondaryAccent, 0.14f)
            darkColorScheme(
                primary = darkPrimaryAccent,
                onPrimary = onPrimaryDark,
                primaryContainer = amoledPrimaryContainer,
                onPrimaryContainer = TextPrimaryDark,
                secondary = darkSecondaryAccent,
                onSecondary = Color.White,
                secondaryContainer = amoledSecondaryContainer,
                onSecondaryContainer = lerp(darkSecondaryAccent, Color.White, 0.55f),
                tertiary = SoftViolet,
                onTertiary = Color.Black,
                tertiaryContainer = Color(0xFF1A1526),
                onTertiaryContainer = SoftViolet,
                background = AmoledBg,
                onBackground = TextPrimaryDark,
                surface = AmoledSurface,
                onSurface = TextPrimaryDark,
                surfaceVariant = AmoledSurfaceVariant,
                onSurfaceVariant = TextSecondaryDark,
                surfaceContainerLowest = AmoledBg,
                surfaceContainerLow = AmoledSurfaceLow,
                surfaceContainer = AmoledCard,
                surfaceContainerHigh = AmoledModalSurface,
                surfaceContainerHighest = AmoledSurfaceHigh,
                outline = darkPrimaryAccent.copy(alpha = 0.55f),
                outlineVariant = AmoledBorder,
                error = CrimsonRose,
                onError = Color.White,
                errorContainer = Color(0xFF3B1220),
                onErrorContainer = Color(0xFFFFD9E0)
            )
        }
        isDark -> {
            darkColorScheme(
                primary = darkPrimaryAccent,
                onPrimary = onPrimaryDark,
                primaryContainer = if (accentColor == "purple") CharcoalVioletContainer else lerp(CharcoalCard, darkPrimaryAccent, 0.18f),
                onPrimaryContainer = TextPrimaryDark,
                secondary = darkSecondaryAccent,
                onSecondary = Color.White,
                secondaryContainer = CharcoalSurfaceHigh,
                onSecondaryContainer = SoftViolet,
                tertiary = SoftViolet,
                onTertiary = Color.Black,
                tertiaryContainer = CharcoalVioletContainer,
                onTertiaryContainer = SoftViolet,
                background = CharcoalBg,
                onBackground = TextPrimaryDark,
                surface = CharcoalSurface,
                onSurface = TextPrimaryDark,
                surfaceVariant = CharcoalSurfaceVariant,
                onSurfaceVariant = TextSecondaryDark,
                surfaceContainerLowest = CharcoalBg,
                surfaceContainerLow = CharcoalSurfaceLow,
                surfaceContainer = CharcoalCard,
                surfaceContainerHigh = CharcoalSurfaceElevated,
                surfaceContainerHighest = CharcoalSurfaceHigh,
                outline = darkPrimaryAccent.copy(alpha = 0.48f),
                outlineVariant = CharcoalBorder,
                error = CrimsonRose,
                onError = Color.White,
                errorContainer = Color(0xFF3E1423),
                onErrorContainer = Color(0xFFFFD9E0)
            )
        }
        else -> {
            val tintedPrimaryContainer = lerp(Color.White, lightPrimaryAccent, 0.12f)
            val tintedOnPrimaryContainer = lerp(lightPrimaryAccent, TextPrimaryLight, 0.52f)
            val tintedSecondaryContainer = lerp(Color.White, lightSecondaryAccent, 0.10f)
            val tintedOnSecondaryContainer = lerp(lightSecondaryAccent, TextPrimaryLight, 0.52f)
            lightColorScheme(
                primary = lightPrimaryAccent,
                onPrimary = Color.White,
                primaryContainer = tintedPrimaryContainer,
                onPrimaryContainer = tintedOnPrimaryContainer,
                secondary = lightSecondaryAccent,
                onSecondary = Color.White,
                secondaryContainer = tintedSecondaryContainer,
                onSecondaryContainer = tintedOnSecondaryContainer,
                tertiary = LightAccentViolet,
                onTertiary = Color.White,
                tertiaryContainer = lerp(Color.White, LightAccentViolet, 0.11f),
                onTertiaryContainer = lerp(LightAccentViolet, TextPrimaryLight, 0.52f),
                background = LightBg,
                onBackground = TextPrimaryLight,
                surface = LightSurface,
                onSurface = TextPrimaryLight,
                surfaceVariant = LightSurfaceVariant,
                onSurfaceVariant = TextSecondaryLight,
                surfaceContainerLowest = LightSurface,
                surfaceContainerLow = LightSurfaceLow,
                surfaceContainer = LightCard,
                surfaceContainerHigh = LightSurface,
                surfaceContainerHighest = LightSurfaceHigh,
                outline = lightPrimaryAccent.copy(alpha = 0.45f),
                outlineVariant = LightBorder,
                error = Color(0xFFC81E3A),
                onError = Color.White,
                errorContainer = LightErrorContainer,
                onErrorContainer = LightOnErrorContainer
            )
        }
    }

    val context = LocalContext.current
    var isReducedMotion by remember(context) { mutableStateOf(readSystemReducedMotion(context)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                isReducedMotion = readSystemReducedMotion(context)
            }
        }
        runCatching {
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer
            )
        }
        onDispose {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalIsDarkTheme provides isDark,
        LocalIsAmoledTheme provides isAmoled,
        LocalReducedMotion provides isReducedMotion
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ToWatchShapes,
            content = content
        )
    }
}
