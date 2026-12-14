package com.example.ui.theme

import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

data class AccentColorOption(
    val key: String,
    val label: String,
    val darkPrimary: Color,
    val darkSecondary: Color,
    val darkTertiary: Color,
    val lightPrimary: Color,
    val lightSecondary: Color,
    val lightTertiary: Color
)

val AccentColorOptions: List<AccentColorOption> = listOf(
    AccentColorOption(
        key = "purple",
        label = "Violet",
        darkPrimary = BrightViolet,
        darkSecondary = DeepViolet,
        darkTertiary = SkyBlue,
        lightPrimary = LightAccentViolet,
        lightSecondary = LightAccentVioletDeep,
        lightTertiary = LightAccentBlueDeep
    ),
    AccentColorOption(
        key = "cyan",
        label = "Cyan",
        darkPrimary = NeonCyan,
        darkSecondary = TealMint,
        darkTertiary = BrightViolet,
        lightPrimary = LightAccentCyan,
        lightSecondary = LightAccentCyanDeep,
        lightTertiary = LightAccentViolet
    ),
    AccentColorOption(
        key = "blue",
        label = "Cobalt",
        darkPrimary = RoyalBlueAccent,
        darkSecondary = CyanBlue,
        darkTertiary = SoftViolet,
        lightPrimary = LightAccentBlue,
        lightSecondary = LightAccentBlueDeep,
        lightTertiary = LightAccentViolet
    ),
    AccentColorOption(
        key = "emerald",
        label = "Emerald",
        darkPrimary = EmeraldGreen,
        darkSecondary = JadeTeal,
        darkTertiary = WarmGold,
        lightPrimary = LightAccentEmerald,
        lightSecondary = LightAccentEmeraldDeep,
        lightTertiary = LightAccentAmber
    ),
    AccentColorOption(
        key = "sunset",
        label = "Sunset",
        darkPrimary = SunsetOrange,
        darkSecondary = CoralRose,
        darkTertiary = VividAmber,
        lightPrimary = LightAccentSunset,
        lightSecondary = LightAccentSunsetDeep,
        lightTertiary = LightAccentAmber
    ),
    AccentColorOption(
        key = "ruby",
        label = "Ruby",
        darkPrimary = RubyRed,
        darkSecondary = OrchidPink,
        darkTertiary = SunsetOrange,
        lightPrimary = LightAccentRuby,
        lightSecondary = LightAccentRubyDeep,
        lightTertiary = LightAccentSunset
    ),
    AccentColorOption(
        key = "amber",
        label = "Amber",
        darkPrimary = VividAmber,
        darkSecondary = SunsetOrange,
        darkTertiary = EmeraldGreen,
        lightPrimary = LightAccentAmber,
        lightSecondary = LightAccentAmberDeep,
        lightTertiary = LightAccentEmerald
    )
)

fun resolveAccentOption(accentColor: String): AccentColorOption {
    return AccentColorOptions.firstOrNull { it.key == accentColor } ?: AccentColorOptions.first()
}

fun resolveAccentColorLabel(accentColor: String): String {
    return resolveAccentOption(accentColor).label
}

fun isDynamicColorSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
    return sdkInt >= Build.VERSION_CODES.S
}

internal val LocalIsDarkTheme = staticCompositionLocalOf { true }
internal val LocalIsAmoledTheme = staticCompositionLocalOf { false }
internal val LocalReducedMotion = staticCompositionLocalOf { false }
internal val LocalMotionStyle = staticCompositionLocalOf { MotionStyle.FLUID }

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
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

object ToWatchGlass {
    val TopBarHeight = 64.dp
    val CompactBarHeight = 64.dp
    val FloatingDockHeight = 68.dp
    val FloatingActionButtonSize = 64.dp
    val DockBottomClearance = 114.dp
    val ActionCircleSize = 40.dp
    val BadgeSize = 44.dp
    val BadgeIconSize = 22.dp
    val ButtonMinHeight = 52.dp
    val SearchCapsuleHeight = 50.dp
    val CardPadding = 16.dp
    val HeroCardPadding = 18.dp
    val SectionSpacing = 12.dp
    val ListThumbnailWidth = 136.dp
    val ListThumbnailHeight = 76.dp
    val FolderThumbnailWidth = 112.dp
    val FolderThumbnailHeight = 64.dp
    val CarouselThumbnailHeight = 128.dp
    val CardShape = RoundedCornerShape(24.dp)
    val RowShape = RoundedCornerShape(20.dp)
    val ThumbShape = RoundedCornerShape(14.dp)
    val InputShape = RoundedCornerShape(22.dp)
    val PillShape = RoundedCornerShape(50)
    val SquircleShape = RoundedCornerShape(22.dp)
    val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val DialogShape = RoundedCornerShape(28.dp)

    fun expressiveGroupShape(index: Int, count: Int): RoundedCornerShape {
        return when {
            count <= 1 -> RoundedCornerShape(24.dp)
            index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
            index == count - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
            else -> RoundedCornerShape(6.dp)
        }
    }

    @Composable
    fun cardColors(emphasized: Boolean = false): CardColors {
        val isAmoled = LocalIsAmoledTheme.current
        val isDark = LocalIsDarkTheme.current
        val container = when {
            isAmoled -> AmoledCard
            !isDark && emphasized -> lerp(LightCard, MaterialTheme.colorScheme.primary, 0.045f)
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
            !isDark && emphasized -> lerp(LightCard, MaterialTheme.colorScheme.primary, 0.045f)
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
        return CardDefaults.cardElevation(defaultElevation = 0.dp)
    }

    @Composable
    fun optionalCardBorder(selected: Boolean = false, error: Boolean = false): BorderStroke? {
        val isAmoled = LocalIsAmoledTheme.current
        return when {
            error -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.72f))
            selected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            isAmoled -> BorderStroke(0.85.dp, AmoledBorder)
            else -> null
        }
    }

    @Composable
    fun cardBorder(selected: Boolean = false, error: Boolean = false): BorderStroke {
        return optionalCardBorder(selected = selected, error = error)
            ?: BorderStroke(0.dp, Color.Transparent)
    }

    @Composable
    fun heroBrush(): Brush {
        val isDark = LocalIsDarkTheme.current
        val isAmoled = LocalIsAmoledTheme.current
        return Brush.linearGradient(
            colors = when {
                isAmoled -> listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.03f),
                    Color.Transparent
                )
                !isDark -> listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.02f),
                    Color.Transparent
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
    fun subtleDivider(alpha: Float = 0.45f) {
        val isAmoled = LocalIsAmoledTheme.current
        val resolvedAlpha = if (isAmoled) maxOf(alpha, 0.85f) else alpha
        HorizontalDivider(
            thickness = if (isAmoled) 0.75.dp else 0.6.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = resolvedAlpha)
        )
    }

    @Composable
    fun ScrollReactiveDivider(isScrolled: Boolean) {
        val reducedMotion = LocalReducedMotion.current
        val isAmoled = LocalIsAmoledTheme.current
        val targetAlpha = when {
            isScrolled && isAmoled -> 0.92f
            isScrolled -> 0.55f
            isAmoled -> 0.35f
            else -> 0.0f
        }
        val animatedAlpha by animateFloatAsState(
            targetValue = targetAlpha,
            animationSpec = MotionSpecs.motionTween(reducedMotion, durationMillis = 180),
            label = "scroll_reactive_divider_alpha"
        )
        HorizontalDivider(
            thickness = if (isScrolled) 0.75.dp else 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = animatedAlpha)
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun topAppBarColors(): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.background,
        scrolledContainerColor = MaterialTheme.colorScheme.background,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        actionIconContentColor = MaterialTheme.colorScheme.onBackground,
        navigationIconContentColor = MaterialTheme.colorScheme.onBackground
    )

    @Composable
    fun filterChipColors(): SelectableChipColors {
        return FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            iconColor = MaterialTheme.colorScheme.primary,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
        )
    }

    @Composable
    fun filterChipBorder(selected: Boolean): BorderStroke? {
        val isAmoled = LocalIsAmoledTheme.current
        return when {
            selected -> null
            isAmoled -> BorderStroke(0.85.dp, AmoledBorder)
            else -> null
        }
    }

    @Composable
    fun textFieldColors(): TextFieldColors {
        val isAmoled = LocalIsAmoledTheme.current
        val fieldContainer = MaterialTheme.colorScheme.surfaceContainer
        return OutlinedTextFieldDefaults.colors(
            focusedContainerColor = fieldContainer,
            unfocusedContainerColor = fieldContainer,
            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
            unfocusedBorderColor = if (isAmoled) {
                AmoledBorder
            } else {
                Color.Transparent
            },
            cursorColor = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun ToWatchEditorialHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(lineHeight = 30.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailingContent != null) {
            Spacer(modifier = Modifier.width(10.dp))
            trailingContent()
        }
    }
}

@Composable
fun ToWatchTonalIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = ToWatchGlass.BadgeSize,
    iconSize: Dp = ToWatchGlass.BadgeIconSize,
    shape: Shape = CircleShape,
    onTonalCard: Boolean = false,
    containerColor: Color? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary
) {
    val isDark = LocalIsDarkTheme.current
    val resolvedContainer = containerColor ?: when {
        onTonalCard && !isDark -> LightSurface
        onTonalCard && isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    Surface(
        shape = shape,
        color = resolvedContainer,
        border = if (LocalIsAmoledTheme.current) BorderStroke(0.75.dp, AmoledBorder) else null,
        modifier = modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun ToWatchPastelQuickTile(
    label: String,
    icon: ImageVector,
    lightBg: Color,
    lightFg: Color,
    darkBg: Color,
    darkFg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0
) {
    val isDark = LocalIsDarkTheme.current
    val isAmoled = LocalIsAmoledTheme.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor = if (isDark) darkBg else lightBg
    val fgColor = if (isDark) darkFg else lightFg

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(20.dp))
            .applePressScale(interactionSource, pressedScale = 0.93f)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple()
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(vertical = 6.dp)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = bgColor,
                border = if (isAmoled) BorderStroke(0.75.dp, fgColor.copy(alpha = 0.35f)) else null,
                modifier = Modifier.size(62.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = fgColor,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            if (badgeCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = fgColor,
                    modifier = Modifier.padding(top = 2.dp, end = 2.dp)
                ) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color.Black else Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
                    start = if (navigationIcon != null) 8.dp else 16.dp,
                    end = 10.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (navigationIcon != null) {
                CompositionLocalProvider(LocalContentColor provides contentColor) {
                    navigationIcon()
                }
                Spacer(modifier = Modifier.width(8.dp))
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
    val isDark = LocalIsDarkTheme.current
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
            color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = ToWatchGlass.optionalCardBorder(),
            modifier = Modifier.size(ToWatchGlass.ActionCircleSize)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(21.dp)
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
    val motionStyle = LocalMotionStyle.current
    val isDark = LocalIsDarkTheme.current
    val isAmoled = LocalIsAmoledTheme.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedEnter else {
            fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 170)) +
                scaleIn(initialScale = 0.78f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion)) +
                slideInVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it / 2 }
        },
        exit = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedExit else {
            fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 130)) +
                scaleOut(targetScale = 0.84f) +
                slideOutVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it / 2 }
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
            color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            border = ToWatchGlass.optionalCardBorder(),
            shadowElevation = if (isAmoled) 0.dp else 8.dp,
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .applePressScale(interactionSource, pressedScale = 0.90f)
                .testTag("scroll_to_top_pill")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Scroll to top",
                    modifier = Modifier.size(21.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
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

fun buildDynamicToWatchColorScheme(
    context: android.content.Context,
    isDark: Boolean,
    isAmoled: Boolean
): ColorScheme? {
    if (!isDynamicColorSupported()) return null
    val base = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    return when {
        isAmoled -> base.copy(
            primaryContainer = lerp(AmoledBg, base.primary, 0.20f),
            onPrimaryContainer = TextPrimaryDark,
            secondaryContainer = lerp(AmoledBg, base.secondary, 0.16f),
            onSecondaryContainer = lerp(base.secondary, Color.White, 0.58f),
            tertiaryContainer = lerp(AmoledBg, base.tertiary, 0.16f),
            onTertiaryContainer = lerp(base.tertiary, Color.White, 0.62f),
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
            outline = base.primary.copy(alpha = 0.56f),
            outlineVariant = AmoledBorder
        )
        isDark -> base.copy(
            background = lerp(CharcoalBg, base.primary, 0.025f),
            surface = lerp(CharcoalSurface, base.primary, 0.025f),
            surfaceContainerLowest = CharcoalBg,
            surfaceContainerLow = lerp(CharcoalSurfaceLow, base.primary, 0.035f),
            surfaceContainer = lerp(CharcoalCard, base.primary, 0.055f),
            surfaceContainerHigh = lerp(CharcoalSurfaceElevated, base.primary, 0.065f),
            surfaceContainerHighest = lerp(CharcoalSurfaceHigh, base.primary, 0.08f),
            outline = base.primary.copy(alpha = 0.48f),
            outlineVariant = lerp(CharcoalBorder, base.primary, 0.08f)
        )
        else -> base.copy(
            background = lerp(LightBg, base.primary, 0.025f),
            surface = LightSurface,
            surfaceContainerLowest = LightSurface,
            surfaceContainerLow = lerp(LightSurfaceLow, base.primary, 0.03f),
            surfaceContainer = lerp(LightCard, base.primary, 0.05f),
            surfaceContainerHigh = LightSurface,
            surfaceContainerHighest = lerp(LightSurfaceHigh, base.primary, 0.065f),
            outline = base.primary.copy(alpha = 0.44f),
            outlineVariant = lerp(LightBorder, base.primary, 0.10f)
        )
    }
}

fun buildAccentToWatchColorScheme(
    accentColor: String,
    isDark: Boolean,
    isAmoled: Boolean
): ColorScheme {
    val option = resolveAccentOption(accentColor)
    val darkPrimaryAccent = option.darkPrimary
    val darkSecondaryAccent = option.darkSecondary
    val darkTertiaryAccent = option.darkTertiary
    val lightPrimaryAccent = option.lightPrimary
    val lightSecondaryAccent = option.lightSecondary
    val lightTertiaryAccent = option.lightTertiary

    val onPrimaryDark = if (darkPrimaryAccent == NeonCyan || darkPrimaryAccent == VividAmber) {
        Color.Black
    } else {
        Color.White
    }
    val onSecondaryDark = if (darkSecondaryAccent == TealMint || darkSecondaryAccent == CoralRose) {
        Color.Black
    } else {
        Color.White
    }

    return when {
        isAmoled -> {
            val amoledPrimaryContainer = lerp(AmoledBg, darkPrimaryAccent, 0.18f)
            val amoledSecondaryContainer = lerp(AmoledBg, darkSecondaryAccent, 0.15f)
            val amoledTertiaryContainer = lerp(AmoledBg, darkTertiaryAccent, 0.15f)
            darkColorScheme(
                primary = darkPrimaryAccent,
                onPrimary = onPrimaryDark,
                primaryContainer = amoledPrimaryContainer,
                onPrimaryContainer = TextPrimaryDark,
                secondary = darkSecondaryAccent,
                onSecondary = onSecondaryDark,
                secondaryContainer = amoledSecondaryContainer,
                onSecondaryContainer = lerp(darkSecondaryAccent, Color.White, 0.58f),
                tertiary = darkTertiaryAccent,
                onTertiary = Color.Black,
                tertiaryContainer = amoledTertiaryContainer,
                onTertiaryContainer = lerp(darkTertiaryAccent, Color.White, 0.60f),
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
                outline = darkPrimaryAccent.copy(alpha = 0.56f),
                outlineVariant = AmoledBorder,
                error = CrimsonRose,
                onError = Color.White,
                errorContainer = Color(0xFF3B1220),
                onErrorContainer = Color(0xFFFFD9E0)
            )
        }
        isDark -> {
            val primaryContainer = if (option.key == "purple") {
                CharcoalVioletContainer
            } else {
                lerp(CharcoalCard, darkPrimaryAccent, 0.22f)
            }
            val secondaryContainer = lerp(CharcoalSurfaceHigh, darkSecondaryAccent, 0.24f)
            val tertiaryContainer = lerp(CharcoalCard, darkTertiaryAccent, 0.18f)
            darkColorScheme(
                primary = darkPrimaryAccent,
                onPrimary = onPrimaryDark,
                primaryContainer = primaryContainer,
                onPrimaryContainer = TextPrimaryDark,
                secondary = darkSecondaryAccent,
                onSecondary = onSecondaryDark,
                secondaryContainer = secondaryContainer,
                onSecondaryContainer = lerp(darkSecondaryAccent, Color.White, 0.65f),
                tertiary = darkTertiaryAccent,
                onTertiary = Color.Black,
                tertiaryContainer = tertiaryContainer,
                onTertiaryContainer = lerp(darkTertiaryAccent, Color.White, 0.65f),
                background = lerp(CharcoalBg, darkPrimaryAccent, 0.02f),
                onBackground = TextPrimaryDark,
                surface = lerp(CharcoalSurface, darkPrimaryAccent, 0.02f),
                onSurface = TextPrimaryDark,
                surfaceVariant = lerp(CharcoalSurfaceVariant, darkPrimaryAccent, 0.04f),
                onSurfaceVariant = TextSecondaryDark,
                surfaceContainerLowest = CharcoalBg,
                surfaceContainerLow = lerp(CharcoalSurfaceLow, darkPrimaryAccent, 0.03f),
                surfaceContainer = lerp(CharcoalCard, darkPrimaryAccent, 0.045f),
                surfaceContainerHigh = lerp(CharcoalSurfaceElevated, darkPrimaryAccent, 0.055f),
                surfaceContainerHighest = lerp(CharcoalSurfaceHigh, darkPrimaryAccent, 0.07f),
                outline = darkPrimaryAccent.copy(alpha = 0.48f),
                outlineVariant = lerp(CharcoalBorder, darkPrimaryAccent, 0.08f),
                error = CrimsonRose,
                onError = Color.White,
                errorContainer = Color(0xFF3E1423),
                onErrorContainer = Color(0xFFFFD9E0)
            )
        }
        else -> {
            val tintedPrimaryContainer = lerp(Color.White, lightPrimaryAccent, 0.15f)
            val tintedOnPrimaryContainer = lerp(lightPrimaryAccent, TextPrimaryLight, 0.48f)
            val tintedSecondaryContainer = lerp(Color.White, lightSecondaryAccent, 0.13f)
            val tintedOnSecondaryContainer = lerp(lightSecondaryAccent, TextPrimaryLight, 0.48f)
            val tintedTertiaryContainer = lerp(Color.White, lightTertiaryAccent, 0.13f)
            val tintedOnTertiaryContainer = lerp(lightTertiaryAccent, TextPrimaryLight, 0.48f)
            lightColorScheme(
                primary = lightPrimaryAccent,
                onPrimary = Color.White,
                primaryContainer = tintedPrimaryContainer,
                onPrimaryContainer = tintedOnPrimaryContainer,
                secondary = lightSecondaryAccent,
                onSecondary = Color.White,
                secondaryContainer = tintedSecondaryContainer,
                onSecondaryContainer = tintedOnSecondaryContainer,
                tertiary = lightTertiaryAccent,
                onTertiary = Color.White,
                tertiaryContainer = tintedTertiaryContainer,
                onTertiaryContainer = tintedOnTertiaryContainer,
                background = lerp(LightBg, lightPrimaryAccent, 0.02f),
                onBackground = TextPrimaryLight,
                surface = LightSurface,
                onSurface = TextPrimaryLight,
                surfaceVariant = lerp(LightSurfaceVariant, lightPrimaryAccent, 0.045f),
                onSurfaceVariant = TextSecondaryLight,
                surfaceContainerLowest = LightSurface,
                surfaceContainerLow = lerp(LightSurfaceLow, lightPrimaryAccent, 0.025f),
                surfaceContainer = lerp(LightCard, lightPrimaryAccent, 0.045f),
                surfaceContainerHigh = LightSurface,
                surfaceContainerHighest = lerp(LightSurfaceHigh, lightPrimaryAccent, 0.06f),
                outline = lightPrimaryAccent.copy(alpha = 0.44f),
                outlineVariant = lerp(LightBorder, lightPrimaryAccent, 0.10f),
                error = Color(0xFFC81E3A),
                onError = Color.White,
                errorContainer = LightErrorContainer,
                onErrorContainer = LightOnErrorContainer
            )
        }
    }
}

@Composable
private fun animateToWatchColorScheme(
    target: ColorScheme,
    motionStyle: MotionStyle,
    reducedMotion: Boolean
): ColorScheme {
    if (reducedMotion || motionStyle == MotionStyle.REDUCED) return target
    val spec = MotionSpecs.colorMorphSpec<Color>(motionStyle, reducedMotion)
    val primary by animateColorAsState(target.primary, spec, label = "theme_primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "theme_on_primary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "theme_primary_container")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "theme_on_primary_container")
    val secondary by animateColorAsState(target.secondary, spec, label = "theme_secondary")
    val onSecondary by animateColorAsState(target.onSecondary, spec, label = "theme_on_secondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "theme_secondary_container")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "theme_on_secondary_container")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "theme_tertiary")
    val onTertiary by animateColorAsState(target.onTertiary, spec, label = "theme_on_tertiary")
    val tertiaryContainer by animateColorAsState(target.tertiaryContainer, spec, label = "theme_tertiary_container")
    val onTertiaryContainer by animateColorAsState(target.onTertiaryContainer, spec, label = "theme_on_tertiary_container")
    val background by animateColorAsState(target.background, spec, label = "theme_background")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "theme_on_background")
    val surface by animateColorAsState(target.surface, spec, label = "theme_surface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "theme_on_surface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "theme_surface_variant")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "theme_on_surface_variant")
    val surfaceContainerLowest by animateColorAsState(target.surfaceContainerLowest, spec, label = "theme_sc_lowest")
    val surfaceContainerLow by animateColorAsState(target.surfaceContainerLow, spec, label = "theme_sc_low")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "theme_sc")
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "theme_sc_high")
    val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "theme_sc_highest")
    val outline by animateColorAsState(target.outline, spec, label = "theme_outline")
    val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "theme_outline_variant")
    val error by animateColorAsState(target.error, spec, label = "theme_error")
    val onError by animateColorAsState(target.onError, spec, label = "theme_on_error")
    val errorContainer by animateColorAsState(target.errorContainer, spec, label = "theme_error_container")
    val onErrorContainer by animateColorAsState(target.onErrorContainer, spec, label = "theme_on_error_container")

    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = outlineVariant,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer
    )
}

@Composable
fun ToWatchTheme(
    themeMode: String = "system", // system (default), light, dark, amoled
    accentColor: String = "purple", // purple, cyan, blue, emerald, sunset, ruby, amber
    useDynamicColor: Boolean = false,
    motionStyle: String = "fluid",
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isSystemDark = isSystemInDarkTheme()
    val isDark = resolveIsDarkTheme(themeMode, isSystemDark)
    val isAmoled = themeMode == "amoled"

    var isSystemReducedMotion by remember(context) { mutableStateOf(readSystemReducedMotion(context)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                isSystemReducedMotion = readSystemReducedMotion(context)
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

    val resolvedMotionStyle = resolveMotionStyle(motionStyle)
    val effectiveReducedMotion = isSystemReducedMotion || resolvedMotionStyle == MotionStyle.REDUCED

    val targetColorScheme = remember(context, isDark, isAmoled, accentColor, useDynamicColor) {
        if (useDynamicColor) {
            buildDynamicToWatchColorScheme(context = context, isDark = isDark, isAmoled = isAmoled)
                ?: buildAccentToWatchColorScheme(accentColor = accentColor, isDark = isDark, isAmoled = isAmoled)
        } else {
            buildAccentToWatchColorScheme(accentColor = accentColor, isDark = isDark, isAmoled = isAmoled)
        }
    }

    val animatedColorScheme = animateToWatchColorScheme(
        target = targetColorScheme,
        motionStyle = resolvedMotionStyle,
        reducedMotion = effectiveReducedMotion
    )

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
        LocalReducedMotion provides effectiveReducedMotion,
        LocalMotionStyle provides resolvedMotionStyle
    ) {
        MaterialTheme(
            colorScheme = animatedColorScheme,
            typography = Typography,
            shapes = ToWatchShapes,
            content = content
        )
    }
}
