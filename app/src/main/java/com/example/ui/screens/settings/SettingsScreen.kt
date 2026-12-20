package com.example.ui.screens.settings

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwipeVertical
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomOutMap
import com.example.BuildConfig
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.repository.MediaRepository
import com.example.player.PlayerGestureMath
import com.example.ui.components.PermissionRationaleDialog
import com.example.ui.components.PermissionsManagerCard
import com.example.ui.theme.AccentColorOptions
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.AppWidthClass
import com.example.ui.theme.CenteredResponsiveWrapper
import com.example.ui.theme.LocalDeviceProfile
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.MotionStyle
import com.example.ui.theme.MotionStyleOptions
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ThemeModeOptions
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchEditorialHeader
import com.example.ui.theme.ToWatchExpressiveBackButton
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.ToWatchTonalIconBadge
import com.example.ui.theme.elasticOverscrollContainer
import com.example.ui.theme.applePressScale
import com.example.ui.theme.isDynamicColorSupported
import com.example.ui.theme.resolveAccentColorLabel
import com.example.ui.theme.resolveAccentOption
import com.example.ui.theme.tvFocusHighlight
import com.example.ui.theme.resolveMotionStyle
import com.example.ui.theme.resolveThemeModeLabel
import com.example.utils.AppPermissionBadge
import com.example.utils.AppUpdateState
import com.example.utils.LocaleHelper
import com.example.utils.ManagedPermissionItem
import com.example.utils.ManagedPermissionKind
import com.example.utils.MediaAccessLevel
import com.example.utils.PermissionCoordinator
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.launch
import androidx.compose.runtime.derivedStateOf

private enum class SettingsCategory(val title: String) {
    HUB("Settings"),
    APPEARANCE("Appearance"),
    MEDIA_LIBRARY("Media Library"),
    PLAYER("Player"),
    GESTURES("Gestures"),
    AUDIO("Audio"),
    SUBTITLES("Subtitles"),
    NOTIFICATIONS("Notifications"),
    PRIVACY_STORAGE("Privacy & Storage"),
    LANGUAGE_ABOUT("Language & About")
}

private data class SettingsHubEntry(
    val category: SettingsCategory,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val testTag: String,
    val badgeText: String? = null
)

private fun resizeModeLabel(mode: String): String = when (mode.lowercase()) {
    "fill" -> "Fill Screen"
    "zoom" -> "Crop / Zoom"
    "stretch" -> "Stretch"
    else -> "Best Fit"
}

private fun parseSubtitleColorOrWhite(hex: String): Color {
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.White)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: ToWatchViewModel,
    onBack: () -> Unit = {},
    onNavigateToStorageAnalyzer: () -> Unit = {},
    initialCategoryKey: String? = null,
    onConsumeInitialCategory: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val cacheBreakdown by viewModel.cacheBreakdown.collectAsStateWithLifecycle()
    val allFolderSummaries by viewModel.allFolderSummaries.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val lastUpdateCheckedAtMs by viewModel.lastUpdateCheckedAtMs.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val isDarkTheme = LocalIsDarkTheme.current
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(Unit) {
        viewModel.checkForAppUpdates(silent = true)
    }

    var currentCategory by remember { mutableStateOf(SettingsCategory.HUB) }
    val deviceProfile = LocalDeviceProfile.current
    var availableContainerHeightDp by remember { mutableFloatStateOf(720f) }
    var isSplitPaneMode by remember { mutableStateOf(false) }
    LaunchedEffect(initialCategoryKey) {
        if (!initialCategoryKey.isNullOrBlank()) {
            SettingsCategory.entries.firstOrNull { it.name == initialCategoryKey }?.let { matched ->
                currentCategory = matched
            }
            onConsumeInitialCategory()
        }
    }
    val categoryListStates = remember {
        SettingsCategory.entries.associateWith { LazyListState() }
    }
    val activeDetailCategory = if (isSplitPaneMode && currentCategory == SettingsCategory.HUB) {
        SettingsCategory.APPEARANCE
    } else {
        currentCategory
    }
    val activeListState = categoryListStates.getValue(activeDetailCategory)
    val isScrolled by remember(activeDetailCategory) {
        derivedStateOf {
            activeListState.firstVisibleItemIndex > 0 || activeListState.firstVisibleItemScrollOffset > 12
        }
    }
    val showScrollToTop by remember(activeDetailCategory) {
        derivedStateOf { activeListState.firstVisibleItemIndex >= 4 }
    }

    BackHandler {
        if (isSplitPaneMode || currentCategory == SettingsCategory.HUB) {
            onBack()
        } else {
            currentCategory = SettingsCategory.HUB
        }
    }

    var showSpeedDialog by remember { mutableStateOf(false) }
    var showLongPressSpeedDialog by remember { mutableStateOf(false) }
    var showResizeModeDialog by remember { mutableStateOf(false) }
    var showSeekIntervalDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showUpdateResultDialog by remember { mutableStateOf(false) }
    var showPinResetDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showLibraryLocationsDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var currentPinText by remember { mutableStateOf("") }
    var newPinText by remember { mutableStateOf("") }
    var confirmPinText by remember { mutableStateOf("") }
    var pinDialogError by remember { mutableStateOf<String?>(null) }

    var permissionAudit by remember { mutableStateOf(PermissionCoordinator.inspect(context)) }
    var activeRationaleItem by remember { mutableStateOf<ManagedPermissionItem?>(null) }
    val declinedKinds = remember { mutableStateMapOf<ManagedPermissionKind, Boolean>() }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = PermissionCoordinator.inspect(context)
                val becameScannable = permissionAudit.mediaAccessLevel == MediaAccessLevel.DENIED &&
                    updated.canScanMedia
                permissionAudit = updated
                if (becameScannable) {
                    viewModel.refreshLibrary(force = true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var pendingRequestKind by remember { mutableStateOf<ManagedPermissionKind?>(null) }
    val settingsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val updated = PermissionCoordinator.inspect(context)
        val becameScannable = permissionAudit.mediaAccessLevel == MediaAccessLevel.DENIED &&
            updated.canScanMedia
        permissionAudit = updated
        pendingRequestKind?.let { kind ->
            val anyGranted = results.values.any { it }
            if (!anyGranted) {
                declinedKinds[kind] = true
            }
        }
        pendingRequestKind = null
        if (becameScannable) {
            viewModel.refreshLibrary(force = true)
        }
    }

    var cleanThumbnails by remember { mutableStateOf(true) }
    var cleanExoPlayer by remember { mutableStateOf(true) }
    var cleanScreenshots by remember { mutableStateOf(false) }
    var cleanTempShare by remember { mutableStateOf(true) }
    var showExcludedFoldersDialog by remember { mutableStateOf(false) }

    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = viewModel.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open destination file.")
                }.onSuccess {
                    Toast.makeText(context, "Backup exported successfully", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "Export failed: ${err.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val backupRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val readResult = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Unable to read backup file.")
                }
                readResult.onSuccess { text ->
                    viewModel.restoreBackupJson(text) { restoreRes ->
                        restoreRes.onSuccess { summary ->
                            Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                        }.onFailure { err ->
                            Toast.makeText(context, "Restore failed: ${err.message ?: "invalid file"}", Toast.LENGTH_LONG).show()
                        }
                    }
                }.onFailure { err ->
                    Toast.makeText(context, "Read failed: ${err.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val estimatedSavingsBytes = remember(cleanThumbnails, cleanExoPlayer, cleanScreenshots, cleanTempShare, cacheBreakdown) {
        var sum = 0L
        if (cleanThumbnails) sum += cacheBreakdown.thumbnailCacheBytes
        if (cleanExoPlayer) sum += cacheBreakdown.exoPlayerCacheBytes
        if (cleanScreenshots) sum += cacheBreakdown.screenshotCacheBytes
        if (cleanTempShare) sum += cacheBreakdown.tempShareBytes
        sum
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = 16.dp + navBarBottom

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                ToWatchCompactTopBar(
                    navigationIcon = {
                        ToWatchExpressiveBackButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (isSplitPaneMode || currentCategory == SettingsCategory.HUB) {
                                    onBack()
                                } else {
                                    currentCategory = SettingsCategory.HUB
                                }
                            },
                            modifier = Modifier.testTag("settings_back_btn")
                        )
                    },
                    title = {
                        Text(
                            text = if (isSplitPaneMode || currentCategory == SettingsCategory.HUB) {
                                stringResource(R.string.settings_title)
                            } else {
                                currentCategory.title
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                ToWatchGlass.ScrollReactiveDivider(isScrolled = isScrolled)
            }
        },
        modifier = modifier
    ) { paddingValues ->
        AdaptiveContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) { metrics ->
            SideEffect {
                isSplitPaneMode = metrics.supportsSplitPane
            }
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                SideEffect {
                    if (maxHeight.value > 0f) {
                        availableContainerHeightDp = maxHeight.value
                    }
                }
            CenteredResponsiveWrapper(
                maxWidth = if (metrics.supportsSplitPane) metrics.contentMaxWidth else if (metrics.widthClass == AppWidthClass.EXPANDED) 840.dp else 720.dp,
                modifier = Modifier.fillMaxSize()
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (metrics.supportsSplitPane) {
                        val splitSidebarItems = listOf(
                            Triple(SettingsCategory.APPEARANCE, stringResource(R.string.settings_cat_appearance), Icons.Default.Palette),
                            Triple(SettingsCategory.MEDIA_LIBRARY, stringResource(R.string.settings_cat_media_library), Icons.Default.FolderOpen),
                            Triple(SettingsCategory.PLAYER, stringResource(R.string.settings_cat_player), Icons.Default.PlayCircle),
                            Triple(SettingsCategory.GESTURES, if (deviceProfile.showTouchOnlyHints) stringResource(R.string.settings_cat_gestures) else stringResource(R.string.settings_cat_remote), Icons.Default.TouchApp),
                            Triple(SettingsCategory.AUDIO, stringResource(R.string.settings_cat_audio), Icons.AutoMirrored.Filled.VolumeUp),
                            Triple(SettingsCategory.SUBTITLES, stringResource(R.string.settings_cat_subtitles), Icons.Default.Subtitles),
                            Triple(SettingsCategory.NOTIFICATIONS, stringResource(R.string.settings_cat_notifications), Icons.Default.NotificationsActive),
                            Triple(SettingsCategory.PRIVACY_STORAGE, stringResource(R.string.settings_cat_privacy_storage), Icons.Default.Security),
                            Triple(SettingsCategory.LANGUAGE_ABOUT, stringResource(R.string.settings_cat_language_about), Icons.Default.Info)
                        )
                        LazyColumn(
                            modifier = Modifier
                                .width(if (metrics.isTv) 280.dp else 256.dp)
                                .fillMaxHeight()
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .testTag("settings_split_sidebar"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(splitSidebarItems, key = { it.first.name }) { (cat, label, icon) ->
                                val selected = activeDetailCategory == cat
                                Surface(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentCategory = cat
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        Color.Transparent
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .tvFocusHighlight(shape = RoundedCornerShape(14.dp))
                                        .testTag("settings_sidebar_${cat.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        VerticalDivider(
                            thickness = 0.8.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                        )
                    }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(
                    targetState = activeDetailCategory,
                    transitionSpec = {
                        if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else if (targetState == SettingsCategory.HUB) {
                            (slideInHorizontally(MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { -it / 4 } +
                                fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 180)) +
                                scaleIn(initialScale = 0.975f, animationSpec = MotionSpecs.adaptiveFloatSpring(motionStyle, reducedMotion))) togetherWith
                                (slideOutHorizontally(MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it / 4 } +
                                    fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 140)))
                        } else {
                            (slideInHorizontally(MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it / 4 } +
                                fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 180))) togetherWith
                                (slideOutHorizontally(MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { -it / 4 } +
                                    fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 140)) +
                                    scaleOut(targetScale = 0.985f))
                        }
                    },
                    label = "settings_category_transition",
                    modifier = Modifier.fillMaxSize()
                ) { activeCategory ->
                    val categoryState = categoryListStates.getValue(activeCategory)
                    when (activeCategory) {
                        SettingsCategory.HUB -> {
                            val dynamicSupported = remember { isDynamicColorSupported() }
                            val accentSummary = if (preferences.useDynamicColor && dynamicSupported) {
                                "Wallpaper"
                            } else {
                                resolveAccentColorLabel(preferences.accentColor)
                            }
                            val motionSummary = resolveMotionStyle(preferences.motionStyle).label
                            val enabledNotificationCount = listOf(
                                preferences.notifyPlaybackControls,
                                preferences.notifyAppUpdates,
                                preferences.notifyShareTransfers,
                                preferences.notifyNewVideos
                            ).count { it }
                            val titleAppearance = stringResource(R.string.settings_cat_appearance)
                            val titleMediaLibrary = stringResource(R.string.settings_cat_media_library)
                            val titlePlayer = stringResource(R.string.settings_cat_player)
                            val titleGestures = stringResource(R.string.settings_cat_gestures)
                            val titleAudio = stringResource(R.string.settings_cat_audio)
                            val titleSubtitles = stringResource(R.string.settings_cat_subtitles)
                            val titleNotifications = stringResource(R.string.settings_cat_notifications)
                            val titlePrivacyStorage = stringResource(R.string.settings_cat_privacy_storage)
                            val titleLanguageAbout = stringResource(R.string.settings_cat_language_about)
                            val hubEntries = remember(
                                preferences,
                                cacheBreakdown,
                                permissionAudit.mediaAccessLevel,
                                permissionAudit.hasNotificationsPermission,
                                updateState,
                                accentSummary,
                                motionSummary,
                                enabledNotificationCount,
                                titleAppearance,
                                titleMediaLibrary,
                                titlePlayer,
                                titleGestures,
                                titleAudio,
                                titleSubtitles,
                                titleNotifications,
                                titlePrivacyStorage,
                                titleLanguageAbout
                            ) {
                                listOf(
                                    SettingsHubEntry(
                                        category = SettingsCategory.APPEARANCE,
                                        title = titleAppearance,
                                        subtitle = "${resolveThemeModeLabel(preferences.themeMode)} • $accentSummary • $motionSummary",
                                        icon = Icons.Default.Palette,
                                        testTag = "settings_cat_appearance"
                                    ),
                                    SettingsHubEntry(
                                        category = SettingsCategory.MEDIA_LIBRARY,
                                        title = titleMediaLibrary,
                                        subtitle = "Scan locations, rescan & ${permissionAudit.mediaAccessLevel.name.lowercase().replace('_', ' ')} access",
                                        icon = Icons.Default.FolderOpen,
                                        testTag = "settings_cat_media_library"
                                    ),
                                    SettingsHubEntry(
                                        category = SettingsCategory.PLAYER,
                                        title = titlePlayer,
                                        subtitle = "${preferences.defaultSpeed}x speed • ${resizeModeLabel(preferences.defaultResizeMode)} • Auto-play & Glow",
                                        icon = Icons.Default.PlayCircle,
                                        testTag = "settings_cat_player"
                                    ),
                                    SettingsHubEntry(
                                        category = SettingsCategory.GESTURES,
                                        title = titleGestures,
                                        subtitle = if (preferences.gesturesEnabled) {
                                            val sensLabel = when (preferences.gestureSensitivity.lowercase()) {
                                                "low" -> "Low"
                                                "high" -> "High"
                                                else -> "Balanced"
                                            }
                                            "$sensLabel sensitivity • ${preferences.doubleTapSeekSeconds}s tap • ${preferences.longPressSpeed}x hold"
                                        } else {
                                            "Player touch gestures paused"
                                        },
                                        icon = Icons.Default.TouchApp,
                                        testTag = "settings_cat_gestures"
                                    ),
                                    SettingsHubEntry(
                                        category = SettingsCategory.AUDIO,
                                        title = titleAudio,
                                        subtitle = if (preferences.volumeBoostEnabled) {
                                            "Volume boost ${preferences.volumeBoostLevelPercent}% • 10-band EQ"
                                        } else {
                                            "Standard gain • 10-band EQ"
                                        },
                                        icon = Icons.Default.GraphicEq,
                                        testTag = "settings_cat_audio"
                                    ),
                                    SettingsHubEntry(
                                        category = SettingsCategory.SUBTITLES,
                                        title = titleSubtitles,
                                        subtitle = "${preferences.subtitleFontSizeSp.toInt()}sp • ${(preferences.subtitleBgOpacity * 100).toInt()}% backdrop",
                                        icon = Icons.Default.Subtitles,
                                        testTag = "settings_cat_subtitles"
                                    ),
                                    SettingsHubEntry(
                                        category = SettingsCategory.NOTIFICATIONS,
                                        title = titleNotifications,
                                        subtitle = if (permissionAudit.hasNotificationsPermission) {
                                            "$enabledNotificationCount of 4 alert channels active"
                                        } else {
                                            "System notifications paused • Tap to allow"
                                        },
                                        icon = Icons.Default.NotificationsActive,
                                        testTag = "settings_cat_notifications",
                                        badgeText = if (!permissionAudit.hasNotificationsPermission) "Paused" else null
                                    ),
                                    SettingsHubEntry(
                                        category = SettingsCategory.PRIVACY_STORAGE,
                                        title = titlePrivacyStorage,
                                        subtitle = "${if (preferences.privateVaultPin.isEmpty()) "Vault PIN unset" else "Vault protected"} • ${MediaRepository.formatBytes(cacheBreakdown.totalCacheBytes)} cache",
                                        icon = Icons.Default.Security,
                                        testTag = "settings_cat_privacy_storage"
                                    ),
                                    SettingsHubEntry(
                                        category = SettingsCategory.LANGUAGE_ABOUT,
                                        title = titleLanguageAbout,
                                        subtitle = "Language, updates, donate & v${BuildConfig.VERSION_NAME}",
                                        icon = Icons.Default.Translate,
                                        testTag = "settings_cat_language_about",
                                        badgeText = when (val st = updateState) {
                                            is AppUpdateState.UpdateAvailable -> "Update v${st.latestVersion}"
                                            is AppUpdateState.Downloading -> "Downloading..."
                                            is AppUpdateState.ReadyToInstall -> "Install v${st.update.latestVersion}"
                                            else -> null
                                        }
                                    )
                                )
                            }

                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true)
                                    .testTag("settings_lazy_column"),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                item(key = "settings_editorial_intro") {
                                    ToWatchEditorialHeader(
                                        title = stringResource(R.string.settings_preferences_title),
                                        subtitle = stringResource(R.string.settings_preferences_subtitle),
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                    )
                                }

                                item(key = "settings_brand_header") {
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(emphasized = true),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation(emphasized = true),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(ToWatchGlass.heroBrush())
                                                .padding(ToWatchGlass.HeroCardPadding),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ToWatchTonalIconBadge(
                                                icon = Icons.Default.PlayCircle,
                                                size = 48.dp,
                                                iconSize = 26.dp,
                                                shape = CircleShape,
                                                onTonalCard = true
                                            )
                                            Spacer(modifier = Modifier.width(14.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "To Watch",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = "${resolveThemeModeLabel(preferences.themeMode)} • $accentSummary • $motionSummary",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            val actionableUpdateVersion = when (val st = updateState) {
                                                is AppUpdateState.UpdateAvailable -> "Update v${st.latestVersion}"
                                                is AppUpdateState.Downloading -> "Downloading..."
                                                is AppUpdateState.ReadyToInstall -> "Install v${st.update.latestVersion}"
                                                else -> null
                                            }
                                            if (actionableUpdateVersion != null) {
                                                Surface(
                                                    shape = ToWatchGlass.PillShape,
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    modifier = Modifier
                                                        .clip(ToWatchGlass.PillShape)
                                                        .clickable {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            currentCategory = SettingsCategory.LANGUAGE_ABOUT
                                                        }
                                                        .testTag("settings_hub_update_badge")
                                                ) {
                                                    Text(
                                                        text = actionableUpdateVersion,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }
                                            } else {
                                                Surface(
                                                    shape = ToWatchGlass.PillShape,
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = "v${BuildConfig.VERSION_NAME}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier
                                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                                            .testTag("settings_version_badge")
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                itemsIndexed(
                                    items = hubEntries,
                                    key = { _, entry -> entry.category.name }
                                ) { index, entry ->
                                    val shape = ToWatchGlass.expressiveGroupShape(index, hubEntries.size)
                                    SettingsCategoryHubRow(
                                        entry = entry,
                                        shape = shape,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            currentCategory = entry.category
                                        }
                                    )
                                }

                                item(key = "settings_reset_footer") {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    OutlinedButton(
                                        onClick = { showResetConfirmDialog = true },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                            .testTag("settings_reset_btn")
                                    ) {
                                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Reset Preferences to Defaults")
                                    }
                                }
                            }
                        }

                        SettingsCategory.APPEARANCE -> {
                            val dynamicSupported = remember { isDynamicColorSupported() }
                            val dynamicActive = preferences.useDynamicColor && dynamicSupported
                            val activeAccentOption = remember(preferences.accentColor) {
                                resolveAccentOption(preferences.accentColor)
                            }
                            val activeMotionOption = remember(preferences.motionStyle) {
                                resolveMotionStyle(preferences.motionStyle)
                            }
                            val systemReducedActive = reducedMotion && activeMotionOption != MotionStyle.REDUCED
                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true)
                                    .testTag("settings_appearance_column"),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "appearance_live_preview") {
                                    LiveAppearanceStudioCard(
                                        themeModeLabel = resolveThemeModeLabel(preferences.themeMode),
                                        accentLabel = if (dynamicActive) "Wallpaper Colors" else activeAccentOption.label,
                                        motionLabel = activeMotionOption.label
                                    )
                                }

                                item(key = "appearance_theme") {
                                    SettingsSectionHeader(stringResource(R.string.theme_visual_style))
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column {
                                            SettingsItem(
                                                title = stringResource(R.string.theme_mode),
                                                subtitle = resolveThemeModeLabel(preferences.themeMode),
                                                icon = Icons.Default.Palette,
                                                onClick = { showThemeDialog = true },
                                                modifier = Modifier.testTag("settings_theme_mode_item")
                                            )
                                            ToWatchGlass.subtleDivider()

                                            SettingsSwitchItem(
                                                title = "Wallpaper Colors (Material You)",
                                                subtitle = when {
                                                    !dynamicSupported -> "Requires Android 12 or newer"
                                                    dynamicActive -> "Active — synced to your wallpaper palette"
                                                    else -> "Pull primary & tonal colors from your wallpaper"
                                                },
                                                icon = Icons.Default.AutoAwesome,
                                                checked = dynamicActive,
                                                enabled = dynamicSupported,
                                                onCheckedChange = { enabled ->
                                                    if (dynamicSupported) {
                                                        viewModel.setUseDynamicColor(enabled)
                                                    }
                                                },
                                                modifier = Modifier.testTag("settings_dynamic_color_switch")
                                            )
                                            ToWatchGlass.subtleDivider()

                                            Column(modifier = Modifier.padding(ToWatchGlass.CardPadding)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.accent_color),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Surface(
                                                        shape = ToWatchGlass.PillShape,
                                                        color = if (dynamicActive) {
                                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                                        } else {
                                                            MaterialTheme.colorScheme.primaryContainer
                                                        }
                                                    ) {
                                                        Text(
                                                            text = if (dynamicActive) "Wallpaper Active" else activeAccentOption.label,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (dynamicActive) {
                                                                MaterialTheme.colorScheme.onSurfaceVariant
                                                            } else {
                                                                MaterialTheme.colorScheme.onPrimaryContainer
                                                            },
                                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                                if (dynamicActive) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        text = "Tap any curated swatch below to switch back to custom accent colors.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(10.dp))
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    AccentColorOptions.forEach { option ->
                                                        val isSelected = !dynamicActive && preferences.accentColor == option.key
                                                        val primaryColor = if (isDarkTheme) option.darkPrimary else option.lightPrimary
                                                        val secondaryColor = if (isDarkTheme) option.darkSecondary else option.lightSecondary
                                                        val swatchInteraction = remember { MutableInteractionSource() }
                                                        val swatchScale by animateFloatAsState(
                                                            targetValue = when {
                                                                isSelected && !reducedMotion && motionStyle != MotionStyle.REDUCED -> 1.12f
                                                                else -> 1f
                                                            },
                                                            animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion),
                                                            label = "accent_color_scale_${option.key}"
                                                        )
                                                        val ringAlpha by animateFloatAsState(
                                                            targetValue = if (isSelected) 1f else 0f,
                                                            animationSpec = MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 200),
                                                            label = "accent_ring_alpha_${option.key}"
                                                        )
                                                        Column(
                                                            horizontalAlignment = Alignment.CenterHorizontally,
                                                            modifier = Modifier.graphicsLayer {
                                                                alpha = if (dynamicActive && !isSelected) 0.62f else 1f
                                                            }
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(50.dp)
                                                                    .clip(CircleShape)
                                                                    .applePressScale(swatchInteraction, pressedScale = 0.88f)
                                                                    .clickable(
                                                                        interactionSource = swatchInteraction,
                                                                        indication = LocalIndication.current
                                                                    ) {
                                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                        viewModel.setAccentColor(option.key)
                                                                    }
                                                                    .testTag("accent_swatch_${option.key}"),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                // Expressive outer halo ring when active
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(44.dp)
                                                                        .graphicsLayer {
                                                                            scaleX = swatchScale
                                                                            scaleY = swatchScale
                                                                            alpha = ringAlpha
                                                                        }
                                                                        .border(
                                                                            width = 2.dp,
                                                                            color = primaryColor,
                                                                            shape = CircleShape
                                                                        )
                                                                )
                                                                // Dual-tone accent orb (primary + secondary triad gradient)
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(36.dp)
                                                                        .graphicsLayer {
                                                                            scaleX = swatchScale
                                                                            scaleY = swatchScale
                                                                        }
                                                                        .clip(CircleShape)
                                                                        .background(
                                                                            Brush.linearGradient(
                                                                                colors = listOf(primaryColor, secondaryColor)
                                                                            )
                                                                        )
                                                                        .border(
                                                                            width = if (isSelected) 1.5.dp else 1.dp,
                                                                            color = if (isSelected) {
                                                                                MaterialTheme.colorScheme.surface
                                                                            } else {
                                                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                                                            },
                                                                            shape = CircleShape
                                                                        ),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    androidx.compose.animation.AnimatedVisibility(
                                                                        visible = isSelected,
                                                                        enter = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedEnter else {
                                                                            fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 140)) +
                                                                                scaleIn(initialScale = 0.45f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))
                                                                        },
                                                                        exit = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedExit else {
                                                                            fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 100)) + scaleOut(targetScale = 0.5f)
                                                                        }
                                                                    ) {
                                                                        Icon(
                                                                            Icons.Default.Check,
                                                                            contentDescription = "${option.label} selected",
                                                                            tint = if (primaryColor.luminance() > 0.45f) Color.Black else Color.White,
                                                                            modifier = Modifier.size(19.dp)
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                            Spacer(modifier = Modifier.height(3.dp))
                                                            Text(
                                                                text = option.label,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                                color = if (isSelected) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                softWrap = false
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "appearance_motion") {
                                    SettingsSectionHeader("Motion & Animations")
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation(),
                                        modifier = Modifier.testTag("settings_motion_style_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(ToWatchGlass.CardPadding),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                ToWatchTonalIconBadge(
                                                    icon = Icons.Default.Animation,
                                                    size = 38.dp,
                                                    iconSize = 20.dp,
                                                    shape = CircleShape,
                                                    onTonalCard = true
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Motion Style",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Text(
                                                        text = if (systemReducedActive) {
                                                            "System Reduced Motion is active and overrides app animations"
                                                        } else {
                                                            "Controls springs, dock physics, and theme color morphing"
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            MotionStyleOptions.forEach { option ->
                                                val isSelected = activeMotionOption == option
                                                val optionInteraction = remember { MutableInteractionSource() }
                                                val rowBg by animateColorAsState(
                                                    targetValue = if (isSelected) {
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.52f)
                                                    },
                                                    animationSpec = MotionSpecs.colorMorphSpec(motionStyle, reducedMotion),
                                                    label = "motion_row_bg_${option.key}"
                                                )
                                                val rowBorderColor by animateColorAsState(
                                                    targetValue = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                                    },
                                                    animationSpec = MotionSpecs.colorMorphSpec(motionStyle, reducedMotion),
                                                    label = "motion_row_border_${option.key}"
                                                )
                                                Surface(
                                                    shape = ToWatchGlass.RowShape,
                                                    color = rowBg,
                                                    border = BorderStroke(if (isSelected) 1.5.dp else 0.75.dp, rowBorderColor),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .defaultMinSize(minHeight = 56.dp)
                                                        .applePressScale(optionInteraction, pressedScale = 0.975f)
                                                        .clip(ToWatchGlass.RowShape)
                                                        .clickable(
                                                            interactionSource = optionInteraction,
                                                            indication = LocalIndication.current
                                                        ) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            viewModel.setMotionStyle(option.key)
                                                        }
                                                        .testTag("motion_option_${option.key}")
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = option.label,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Text(
                                                                text = option.subtitle,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        AnimatedVisibility(
                                                            visible = isSelected,
                                                            enter = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedEnter else {
                                                                fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 140)) +
                                                                    scaleIn(initialScale = 0.5f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))
                                                            },
                                                            exit = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedExit else {
                                                                fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 100)) + scaleOut(targetScale = 0.5f)
                                                            }
                                                        ) {
                                                            Surface(
                                                                shape = CircleShape,
                                                                color = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(24.dp)
                                                            ) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.Check,
                                                                        contentDescription = "${option.label} active",
                                                                        tint = MaterialTheme.colorScheme.onPrimary,
                                                                        modifier = Modifier.size(15.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "appearance_video_defaults") {
                                    SettingsSectionHeader("Video List Defaults")
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column {
                                            SettingsSwitchItem(
                                                title = "Show Thumbnails",
                                                subtitle = "Display video preview artwork in lists & grids",
                                                icon = Icons.Default.Image,
                                                checked = preferences.showThumbnails,
                                                onCheckedChange = { viewModel.setShowThumbnails(it) }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = "Show Progress Bar",
                                                subtitle = "Show watched progress strip across thumbnails",
                                                icon = Icons.Default.LinearScale,
                                                checked = preferences.showProgressBar,
                                                onCheckedChange = { viewModel.setShowProgressBar(it) }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = "Show Folder Label",
                                                subtitle = "Display source folder name on video rows",
                                                icon = Icons.Default.Folder,
                                                checked = preferences.showFolderLabel,
                                                onCheckedChange = { viewModel.setShowFolderLabel(it) }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = "Default Grid View",
                                                subtitle = "Show multi-column cards instead of list rows",
                                                icon = Icons.Default.GridView,
                                                checked = preferences.isGridView,
                                                onCheckedChange = { viewModel.setGridView(it) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.MEDIA_LIBRARY -> {
                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "library_locations") {
                                    SettingsSectionHeader("Media Scanning")
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column {
                                            SettingsItem(
                                                title = stringResource(R.string.library_locations),
                                                subtitle = "Scanned device directories & refresh",
                                                icon = Icons.Default.FolderOpen,
                                                onClick = { showLibraryLocationsDialog = true }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsItem(
                                                title = stringResource(R.string.rescan_library),
                                                subtitle = "Index new videos & updated metadata now",
                                                icon = Icons.Default.Refresh,
                                                onClick = {
                                                    viewModel.refreshLibrary(force = true)
                                                    Toast.makeText(context, "Scanning storage library...", Toast.LENGTH_SHORT).show()
                                                }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsItem(
                                                title = stringResource(R.string.excluded_folders),
                                                subtitle = if (preferences.excludedFolders.isEmpty()) {
                                                    stringResource(R.string.excluded_folders_empty)
                                                } else {
                                                    "${preferences.excludedFolders.size} folder(s) hidden"
                                                },
                                                icon = Icons.Default.FolderOff,
                                                onClick = { showExcludedFoldersDialog = true }
                                            )
                                        }
                                    }
                                }

                                item(key = "library_permissions") {
                                    SettingsSectionHeader(stringResource(R.string.permissions_section_title))
                                    PermissionsManagerCard(
                                        audit = permissionAudit,
                                        onPermissionActionClick = { item ->
                                            if (item.badge == AppPermissionBadge.GRANTED || item.runtimePermissions.isEmpty()) {
                                                PermissionCoordinator.openAppSettings(context)
                                            } else {
                                                activeRationaleItem = item
                                            }
                                        },
                                        onOpenAppSettings = {
                                            PermissionCoordinator.openAppSettings(context)
                                        }
                                    )
                                }
                            }
                        }

                        SettingsCategory.PLAYER -> {
                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "player_engine") {
                                    SettingsSectionHeader(stringResource(R.string.playback_engine))
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column {
                                            SettingsItem(
                                                title = stringResource(R.string.default_playback_speed),
                                                subtitle = "${preferences.defaultSpeed}x",
                                                icon = Icons.Default.Speed,
                                                onClick = { showSpeedDialog = true }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsItem(
                                                title = "Default Aspect Ratio",
                                                subtitle = resizeModeLabel(preferences.defaultResizeMode),
                                                icon = Icons.Default.AspectRatio,
                                                onClick = { showResizeModeDialog = true }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = stringResource(R.string.resume_last_position),
                                                subtitle = stringResource(R.string.resume_last_position_subtitle),
                                                icon = Icons.Default.History,
                                                checked = preferences.autoResume,
                                                onCheckedChange = { scope.launch { viewModel.preferencesManager.setAutoResume(it) } }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = stringResource(R.string.background_playback),
                                                subtitle = stringResource(R.string.background_playback_subtitle),
                                                icon = Icons.Default.PictureInPicture,
                                                checked = preferences.backgroundPlayback,
                                                onCheckedChange = { enabled ->
                                                    scope.launch { viewModel.preferencesManager.setBackgroundPlayback(enabled) }
                                                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissionAudit.hasNotificationsPermission) {
                                                        activeRationaleItem = permissionAudit.items.firstOrNull {
                                                            it.kind == ManagedPermissionKind.NOTIFICATIONS
                                                        }
                                                    }
                                                }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = stringResource(R.string.auto_enter_pip),
                                                subtitle = stringResource(R.string.auto_enter_pip_subtitle),
                                                icon = Icons.Default.PictureInPictureAlt,
                                                checked = preferences.autoEnterPipEnabled,
                                                onCheckedChange = { enabled ->
                                                    viewModel.setAutoEnterPipEnabled(enabled)
                                                },
                                                modifier = Modifier.testTag("settings_auto_enter_pip_switch")
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = stringResource(R.string.auto_play_next),
                                                subtitle = stringResource(R.string.auto_play_next_subtitle),
                                                icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                                checked = preferences.autoPlayNextEnabled,
                                                onCheckedChange = { viewModel.setAutoPlayNextEnabled(it) },
                                                modifier = Modifier.testTag("settings_autoplay_next_switch")
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = stringResource(R.string.ambient_mode),
                                                subtitle = stringResource(R.string.ambient_mode_subtitle),
                                                icon = Icons.Default.AutoAwesome,
                                                checked = preferences.ambientModeEnabled,
                                                onCheckedChange = { viewModel.setAmbientModeEnabled(it) },
                                                modifier = Modifier.testTag("settings_ambient_mode_switch")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.GESTURES -> {
                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true)
                                    .testTag("settings_gestures_column"),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (!deviceProfile.showTouchOnlyHints) {
                                    item(key = "tv_remote_guide") {
                                        SettingsSectionHeader("TV Remote & Keyboard Controls")
                                        Card(
                                            shape = ToWatchGlass.CardShape,
                                            colors = ToWatchGlass.cardColors(),
                                            border = ToWatchGlass.optionalCardBorder(),
                                            elevation = ToWatchGlass.cardElevation()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "D-Pad Left / Right: Seek ±10 seconds",
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                                Text(
                                                    text = "OK / Enter / Space: Show controls or Play / Pause",
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                                Text(
                                                    text = "D-Pad Up / Down: Show controls or adjust volume",
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                                Text(
                                                    text = "Media Keys (RW / FF / Next / Prev / Mute): Direct control",
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                                Text(
                                                    text = "Back: Close open menu first, then exit player",
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    item(key = "gestures_zone_map") {
                                        PlayerGestureStudioCard(preferences = preferences)
                                    }
                                }

                                item(key = "gestures_section") {
                                    SettingsSectionHeader("Touch & Hold Controls")
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column {
                                            SettingsSwitchItem(
                                                title = stringResource(R.string.player_gestures),
                                                subtitle = stringResource(R.string.player_gestures_subtitle),
                                                icon = Icons.Default.TouchApp,
                                                checked = preferences.gesturesEnabled,
                                                onCheckedChange = { viewModel.setGesturesEnabled(it) },
                                                modifier = Modifier.testTag("settings_gestures_master_switch")
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsItem(
                                                title = stringResource(R.string.double_tap_seek_interval),
                                                subtitle = "${preferences.doubleTapSeekSeconds} ${stringResource(R.string.seconds_suffix)}",
                                                icon = Icons.Default.FastForward,
                                                onClick = { showSeekIntervalDialog = true }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsItem(
                                                title = "Long-Press Boost Speed",
                                                subtitle = "${preferences.longPressSpeed}x base • slide left/right while holding to step",
                                                icon = Icons.Default.Speed,
                                                onClick = { showLongPressSpeedDialog = true }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = "Remember Screen Brightness",
                                                subtitle = "Restore your adjusted player brightness between videos",
                                                icon = Icons.Default.BrightnessMedium,
                                                checked = preferences.rememberBrightness,
                                                onCheckedChange = { scope.launch { viewModel.preferencesManager.setRememberBrightness(it) } }
                                            )
                                        }
                                    }
                                }

                                item(key = "gestures_granular_controls") {
                                    SettingsSectionHeader("Per-Gesture Controls")
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column {
                                            SettingsSwitchItem(
                                                title = "Left-Edge Brightness Swipe",
                                                subtitle = "Slide vertically on the left side to adjust screen brightness",
                                                icon = Icons.Default.BrightnessMedium,
                                                checked = preferences.brightnessGestureEnabled,
                                                enabled = preferences.gesturesEnabled,
                                                onCheckedChange = { viewModel.setBrightnessGestureEnabled(it) },
                                                modifier = Modifier.testTag("settings_gesture_brightness_switch")
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = "Right-Edge Volume Swipe",
                                                subtitle = "Slide vertically on the right side to control media volume",
                                                icon = Icons.AutoMirrored.Filled.VolumeUp,
                                                checked = preferences.volumeGestureEnabled,
                                                enabled = preferences.gesturesEnabled,
                                                onCheckedChange = { viewModel.setVolumeGestureEnabled(it) },
                                                modifier = Modifier.testTag("settings_gesture_volume_switch")
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = "Horizontal Seek Scrubbing",
                                                subtitle = "Swipe left or right anywhere across the video to scrub frames",
                                                icon = Icons.Default.SwapHoriz,
                                                checked = preferences.seekGestureEnabled,
                                                enabled = preferences.gesturesEnabled,
                                                onCheckedChange = { viewModel.setSeekGestureEnabled(it) },
                                                modifier = Modifier.testTag("settings_gesture_seek_switch")
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = "Pinch-to-Zoom & 1-Finger Pan",
                                                subtitle = "Pinch with two fingers up to 4x and drag to pan around",
                                                icon = Icons.Default.ZoomOutMap,
                                                checked = preferences.pinchZoomEnabled,
                                                enabled = preferences.gesturesEnabled,
                                                onCheckedChange = { viewModel.setPinchZoomEnabled(it) },
                                                modifier = Modifier.testTag("settings_gesture_pinch_switch")
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsSwitchItem(
                                                title = "Swipe Down Dismiss & Up Queue",
                                                subtitle = "Swipe center down to exit player or swipe up to open queue",
                                                icon = Icons.Default.SwipeVertical,
                                                checked = preferences.swipeDismissEnabled,
                                                enabled = preferences.gesturesEnabled,
                                                onCheckedChange = { viewModel.setSwipeDismissEnabled(it) },
                                                modifier = Modifier.testTag("settings_gesture_dismiss_switch")
                                            )
                                        }
                                    }
                                }

                                item(key = "gestures_sensitivity") {
                                    SettingsSectionHeader("Drag Sensitivity")
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation(),
                                        modifier = Modifier.testTag("settings_gesture_sensitivity_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(ToWatchGlass.CardPadding),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                ToWatchTonalIconBadge(
                                                    icon = Icons.Default.Tune,
                                                    size = 38.dp,
                                                    iconSize = 20.dp,
                                                    shape = CircleShape,
                                                    onTonalCard = true
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Swipe & Scrub Response",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Text(
                                                        text = "Tunes seek, brightness, and volume travel speed",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            val sensitivityOptions = listOf(
                                                Triple("low", "Low (Precision)", "0.72x travel for fine frame & brightness control"),
                                                Triple("balanced", "Balanced (Default)", "1.0x calibrated travel for everyday playback"),
                                                Triple("high", "High (Quick Sweep)", "1.40x travel for fast single-thumb sweeps")
                                            )
                                            sensitivityOptions.forEach { (key, label, subtitle) ->
                                                val isSelected = preferences.gestureSensitivity.equals(key, ignoreCase = true) ||
                                                    (key == "balanced" && preferences.gestureSensitivity !in listOf("low", "high"))
                                                val optionInteraction = remember { MutableInteractionSource() }
                                                val rowBg by animateColorAsState(
                                                    targetValue = if (isSelected) {
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.52f)
                                                    },
                                                    animationSpec = MotionSpecs.colorMorphSpec(motionStyle, reducedMotion),
                                                    label = "sensitivity_bg_$key"
                                                )
                                                val rowBorder by animateColorAsState(
                                                    targetValue = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                                    },
                                                    animationSpec = MotionSpecs.colorMorphSpec(motionStyle, reducedMotion),
                                                    label = "sensitivity_border_$key"
                                                )
                                                Surface(
                                                    shape = ToWatchGlass.RowShape,
                                                    color = rowBg,
                                                    border = BorderStroke(if (isSelected) 1.5.dp else 0.75.dp, rowBorder),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .defaultMinSize(minHeight = 52.dp)
                                                        .applePressScale(optionInteraction, pressedScale = 0.975f)
                                                        .clip(ToWatchGlass.RowShape)
                                                        .clickable(
                                                            interactionSource = optionInteraction,
                                                            indication = LocalIndication.current
                                                        ) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            viewModel.setGestureSensitivity(key)
                                                        }
                                                        .testTag("gesture_sensitivity_$key")
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = label,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Text(
                                                                text = subtitle,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        AnimatedVisibility(
                                                            visible = isSelected,
                                                            enter = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedEnter else {
                                                                fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 140)) +
                                                                    scaleIn(initialScale = 0.5f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))
                                                            },
                                                            exit = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedExit else {
                                                                fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 100)) + scaleOut(targetScale = 0.5f)
                                                            }
                                                        ) {
                                                            Surface(
                                                                shape = CircleShape,
                                                                color = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(24.dp)
                                                            ) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.Check,
                                                                        contentDescription = "$label selected",
                                                                        tint = MaterialTheme.colorScheme.onPrimary,
                                                                        modifier = Modifier.size(15.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.AUDIO -> {
                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "audio_section") {
                                    SettingsSectionHeader(stringResource(R.string.audio_effects))
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column {
                                            SettingsSwitchItem(
                                                title = stringResource(R.string.volume_boost_title),
                                                subtitle = "Unlocks 101%–200% boost via right-side swipe, Audio settings & EQ",
                                                icon = Icons.AutoMirrored.Filled.VolumeUp,
                                                checked = preferences.volumeBoostEnabled,
                                                onCheckedChange = { enabled ->
                                                    viewModel.setVolumeBoostEnabled(enabled)
                                                },
                                                modifier = Modifier.testTag("settings_volume_boost_switch")
                                            )
                                            AnimatedVisibility(visible = preferences.volumeBoostEnabled) {
                                                var sliderBoost by remember(preferences.volumeBoostLevelPercent) {
                                                    mutableIntStateOf(preferences.volumeBoostLevelPercent.coerceIn(100, 200))
                                                }
                                                var lastBoostBucket by remember(preferences.volumeBoostLevelPercent) {
                                                    mutableIntStateOf(
                                                        PlayerGestureMath.computeSliderDetentBucket(
                                                            preferences.volumeBoostLevelPercent.toFloat(),
                                                            100f,
                                                            200f,
                                                            10
                                                        )
                                                    )
                                                }
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                                                ) {
                                                    ToWatchGlass.subtleDivider()
                                                    Spacer(modifier = Modifier.height(10.dp))
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Boost Level",
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        Text(
                                                            text = "$sliderBoost% (+${PlayerGestureMath.computeVolumeBoostGainMilliBel(sliderBoost) / 100} dB)",
                                                            style = MaterialTheme.typography.labelMedium.merge(
                                                                TextStyle(fontFeatureSettings = "tnum")
                                                            ),
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                    Slider(
                                                        value = sliderBoost.toFloat(),
                                                        onValueChange = { raw ->
                                                            val next = raw.toInt().coerceIn(100, 200)
                                                            sliderBoost = next
                                                            val bucket = PlayerGestureMath.computeSliderDetentBucket(raw, 100f, 200f, 10)
                                                            if (bucket != lastBoostBucket) {
                                                                lastBoostBucket = bucket
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                        },
                                                        onValueChangeFinished = {
                                                            viewModel.setVolumeBoostLevelPercent(sliderBoost)
                                                        },
                                                        valueRange = 100f..200f,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("settings_volume_boost_slider")
                                                    )
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        listOf(125, 150, 175, 200).forEach { preset ->
                                                            val isSelected = sliderBoost == preset
                                                            Surface(
                                                                selected = isSelected,
                                                                onClick = {
                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    sliderBoost = preset
                                                                    viewModel.setVolumeBoostLevelPercent(preset)
                                                                },
                                                                shape = CircleShape,
                                                                color = if (isSelected) {
                                                                    MaterialTheme.colorScheme.primaryContainer
                                                                } else {
                                                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                                                },
                                                                border = BorderStroke(
                                                                    width = 1.dp,
                                                                    color = if (isSelected) {
                                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                                                    } else {
                                                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                                                    }
                                                                ),
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .defaultMinSize(minHeight = 48.dp)
                                                                    .testTag("settings_volume_boost_preset_$preset")
                                                            ) {
                                                                Box(
                                                                    contentAlignment = Alignment.Center,
                                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "$preset%",
                                                                        style = MaterialTheme.typography.labelMedium.merge(
                                                                            TextStyle(fontFeatureSettings = "tnum")
                                                                        ),
                                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                                        color = if (isSelected) {
                                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                                        } else {
                                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                                        },
                                                                        maxLines = 1,
                                                                        softWrap = false
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "audio_dsp_info") {
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(emphasized = true),
                                        border = ToWatchGlass.optionalCardBorder()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(ToWatchGlass.CardPadding),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.GraphicEq,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(
                                                text = "Open Equalizer & Sound inside the video player overflow menu for 10-band EQ presets, Bass Boost, and 3D Surround.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.SUBTITLES -> {
                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "subtitle_preview") {
                                    SettingsSectionHeader("Live Preview")
                                    SubtitleLivePreviewCard(
                                        fontSizeSp = preferences.subtitleFontSizeSp,
                                        bgOpacity = preferences.subtitleBgOpacity,
                                        fontColor = parseSubtitleColorOrWhite(preferences.subtitleFontColor)
                                    )
                                }

                                item(key = "subtitle_style") {
                                    SettingsSectionHeader(stringResource(R.string.subtitle_appearance))
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column(modifier = Modifier.padding(ToWatchGlass.CardPadding)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(stringResource(R.string.font_size), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text("${preferences.subtitleFontSizeSp.toInt()} sp", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                                    IconButton(
                                                        onClick = { scope.launch { viewModel.preferencesManager.setSubtitleFontSize(18f) } },
                                                        modifier = Modifier.size(48.dp)
                                                    ) {
                                                        Icon(Icons.Default.RestartAlt, contentDescription = "Reset font size", modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                            var lastFontSp by remember(preferences.subtitleFontSizeSp) {
                                                mutableIntStateOf(preferences.subtitleFontSizeSp.toInt())
                                            }
                                            Slider(
                                                value = preferences.subtitleFontSizeSp,
                                                onValueChange = {
                                                    val nextSp = it.toInt()
                                                    if (nextSp != lastFontSp) {
                                                        lastFontSp = nextSp
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                    scope.launch { viewModel.preferencesManager.setSubtitleFontSize(it) }
                                                },
                                                valueRange = 14f..30f,
                                                steps = 7
                                            )

                                            Spacer(modifier = Modifier.height(6.dp))

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Background Opacity", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text("${(preferences.subtitleBgOpacity * 100).toInt()}%", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                                    IconButton(
                                                        onClick = { scope.launch { viewModel.preferencesManager.setSubtitleBgOpacity(0.5f) } },
                                                        modifier = Modifier.size(48.dp)
                                                    ) {
                                                        Icon(Icons.Default.RestartAlt, contentDescription = "Reset background opacity", modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                            Slider(
                                                value = preferences.subtitleBgOpacity,
                                                onValueChange = {
                                                    scope.launch { viewModel.preferencesManager.setSubtitleBgOpacity(it) }
                                                },
                                                valueRange = 0f..1f
                                            )

                                            Spacer(modifier = Modifier.height(8.dp))

                                            Text(stringResource(R.string.text_color), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                val colors = listOf(
                                                    Pair("#FFFFFF", Color.White),
                                                    Pair("#FFEB3B", Color(0xFFFFEB3B)),
                                                    Pair("#00E5FF", NeonCyan),
                                                    Pair("#69F0AE", Color(0xFF69F0AE))
                                                )
                                                for ((hex, color) in colors) {
                                                    val isSelected = preferences.subtitleFontColor.equals(hex, ignoreCase = true)
                                                    val swatchInteraction = remember { MutableInteractionSource() }
                                                    val swatchScale by animateFloatAsState(
                                                        targetValue = if (isSelected) 1.08f else 1f,
                                                        animationSpec = MotionSpecs.motionSpring(reducedMotion, dampingRatio = 0.72f, stiffness = 460f),
                                                        label = "subtitle_color_scale_$hex"
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .clip(CircleShape)
                                                            .applePressScale(swatchInteraction, pressedScale = 0.90f)
                                                            .clickable(interactionSource = swatchInteraction, indication = LocalIndication.current) {
                                                                scope.launch { viewModel.preferencesManager.setSubtitleFontColor(hex) }
                                                            },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(34.dp)
                                                                .graphicsLayer {
                                                                    scaleX = swatchScale
                                                                    scaleY = swatchScale
                                                                }
                                                                .clip(CircleShape)
                                                                .background(color)
                                                                .border(
                                                                    width = if (isSelected) 2.dp else 1.dp,
                                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                                    shape = CircleShape
                                                                ),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            if (isSelected) {
                                                                Icon(
                                                                    Icons.Default.Check,
                                                                    contentDescription = null,
                                                                    tint = if (color.luminance() > 0.45f) Color.Black else Color.White,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.NOTIFICATIONS -> {
                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true)
                                    .testTag("settings_notifications_column"),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                notificationsSettingsItems(
                                    preferences = preferences,
                                    hasNotificationPermission = permissionAudit.hasNotificationsPermission,
                                    onRequestNotificationPermission = {
                                        activeRationaleItem = permissionAudit.items.firstOrNull {
                                            it.kind == ManagedPermissionKind.NOTIFICATIONS
                                        }
                                    },
                                    onTogglePlaybackControls = { enabled ->
                                        viewModel.setNotifyPlaybackControls(enabled)
                                    },
                                    onToggleAppUpdates = { enabled ->
                                        viewModel.setNotifyAppUpdates(enabled)
                                    },
                                    onToggleShareTransfers = { enabled ->
                                        viewModel.setNotifyShareTransfers(enabled)
                                    },
                                    onToggleNewVideos = { enabled ->
                                        viewModel.setNotifyNewVideos(enabled)
                                    }
                                )
                            }
                        }

                        SettingsCategory.PRIVACY_STORAGE -> {
                            val isBiometricSupported = remember { viewModel.vaultManager.isBiometricSupported() }
                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "privacy_vault") {
                                    SettingsSectionHeader(stringResource(R.string.security_privacy))
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column {
                                            SettingsItem(
                                                title = if (preferences.privateVaultPin.isEmpty()) stringResource(R.string.setup_vault_pin) else stringResource(R.string.change_vault_pin),
                                                subtitle = stringResource(R.string.vault_pin_subtitle),
                                                icon = Icons.Default.Security,
                                                onClick = {
                                                    currentPinText = ""
                                                    newPinText = ""
                                                    confirmPinText = ""
                                                    pinDialogError = null
                                                    showPinResetDialog = true
                                                }
                                            )
                                            if (isBiometricSupported || preferences.privateVaultBiometric) {
                                                ToWatchGlass.subtleDivider()
                                                SettingsSwitchItem(
                                                    title = "Biometric Vault Unlock",
                                                    subtitle = "Use fingerprint or device biometrics for Private Vault",
                                                    icon = Icons.Default.Fingerprint,
                                                    checked = preferences.privateVaultBiometric,
                                                    onCheckedChange = { scope.launch { viewModel.preferencesManager.setPrivateVaultBiometric(it) } }
                                                )
                                            }
                                            ToWatchGlass.subtleDivider()
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    ToWatchTonalIconBadge(
                                                        icon = Icons.Default.Speed,
                                                        size = 40.dp,
                                                        iconSize = 21.dp,
                                                        shape = CircleShape,
                                                        onTonalCard = true
                                                    )
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "Vault Auto-Lock Timeout",
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        Text(
                                                            text = "Automatically lock vault after ${preferences.privateVaultAutoLockSeconds}s of inactivity",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(10.dp))
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    listOf(30, 60, 120, 300).forEach { seconds ->
                                                        val selected = preferences.privateVaultAutoLockSeconds == seconds
                                                        val label = if (seconds >= 60) "${seconds / 60}m" else "${seconds}s"
                                                        androidx.compose.material3.FilterChip(
                                                            selected = selected,
                                                            onClick = { viewModel.setPrivateVaultAutoLockSeconds(seconds) },
                                                            label = { Text(label) },
                                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "storage_cache") {
                                    SettingsSectionHeader(stringResource(R.string.storage_cache_title))
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Column {
                                            SettingsItem(
                                                title = stringResource(R.string.storage_analyzer),
                                                subtitle = stringResource(R.string.storage_analyzer_subtitle),
                                                icon = Icons.Default.PieChart,
                                                onClick = onNavigateToStorageAnalyzer
                                            )
                                            ToWatchGlass.subtleDivider()

                                            Column(
                                                modifier = Modifier
                                                    .animateContentSize(animationSpec = MotionSpecs.motionSpring(reducedMotion))
                                                    .padding(ToWatchGlass.CardPadding)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(Icons.Default.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        Text(
                                                            text = stringResource(R.string.cache_management),
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = MaterialTheme.colorScheme.primaryContainer
                                                    ) {
                                                        Text(
                                                            text = "Total: ${MediaRepository.formatBytes(cacheBreakdown.totalCacheBytes)}",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(10.dp))
                                                CacheBreakdownVisualization(
                                                    breakdown = cacheBreakdown,
                                                    autoCleanEnabled = preferences.autoCleanCacheEnabled,
                                                    autoCleanThresholdMb = preferences.autoCleanThresholdMb,
                                                    onAutoCleanToggle = { viewModel.setAutoCleanCacheEnabled(it) },
                                                    onSelectThresholdMb = { viewModel.setAutoCleanThresholdMb(it) }
                                                )
                                                Spacer(modifier = Modifier.height(10.dp))
                                                ToWatchGlass.subtleDivider()
                                                Spacer(modifier = Modifier.height(10.dp))
                                                Text(
                                                    text = "Select data categories to clean with live space savings preview:",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )

                                                Spacer(modifier = Modifier.height(8.dp))

                                                CacheToggleRow(
                                                    title = "Thumbnail Cache",
                                                    subtitle = "Keyframes & scrubber preview cards",
                                                    sizeBytes = cacheBreakdown.thumbnailCacheBytes,
                                                    checked = cleanThumbnails,
                                                    onCheckedChange = { cleanThumbnails = it }
                                                )
                                                CacheToggleRow(
                                                    title = "Player Media Buffer",
                                                    subtitle = "Cached video chunks & audio streams",
                                                    sizeBytes = cacheBreakdown.exoPlayerCacheBytes,
                                                    checked = cleanExoPlayer,
                                                    onCheckedChange = { cleanExoPlayer = it }
                                                )
                                                CacheToggleRow(
                                                    title = "Video Screenshots",
                                                    subtitle = "Captured frames in player",
                                                    sizeBytes = cacheBreakdown.screenshotCacheBytes,
                                                    checked = cleanScreenshots,
                                                    onCheckedChange = { cleanScreenshots = it }
                                                )
                                                CacheToggleRow(
                                                    title = "Temporary Share Transfers",
                                                    subtitle = "Staged offline transfer buffers",
                                                    sizeBytes = cacheBreakdown.tempShareBytes,
                                                    checked = cleanTempShare,
                                                    onCheckedChange = { cleanTempShare = it }
                                                )

                                                Spacer(modifier = Modifier.height(10.dp))

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column {
                                                        Text(
                                                            text = "Estimated Space Savings:",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        Text(
                                                            text = MediaRepository.formatBytes(estimatedSavingsBytes),
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (estimatedSavingsBytes > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }

                                                    Button(
                                                        onClick = {
                                                            viewModel.clearSelectedCaches(
                                                                thumbnails = cleanThumbnails,
                                                                exoPlayer = cleanExoPlayer,
                                                                screenshots = cleanScreenshots,
                                                                tempShare = cleanTempShare
                                                            ) { freed ->
                                                                Toast.makeText(
                                                                    context,
                                                                    "Cleaned cache: ${MediaRepository.formatBytes(freed)} freed",
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                            }
                                                        },
                                                        enabled = estimatedSavingsBytes > 0,
                                                        modifier = Modifier
                                                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                                            .testTag("clean_selected_cache_btn")
                                                    ) {
                                                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text("Clean Selected")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "backup_and_restore") {
                                    SettingsSectionHeader(stringResource(R.string.backup_and_restore))
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        elevation = ToWatchGlass.cardElevation(),
                                        modifier = Modifier.testTag("settings_backup_restore_card")
                                    ) {
                                        Column {
                                            SettingsItem(
                                                title = stringResource(R.string.export_backup_json),
                                                subtitle = "Save settings, excluded folders, playlists & streams",
                                                icon = Icons.Default.CloudUpload,
                                                onClick = {
                                                    backupExportLauncher.launch("towatch-backup.json")
                                                }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            SettingsItem(
                                                title = stringResource(R.string.restore_backup_json),
                                                subtitle = "Import a previous backup file safely",
                                                icon = Icons.Default.CloudDownload,
                                                onClick = {
                                                    backupRestoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                                }
                                            )
                                            ToWatchGlass.subtleDivider()
                                            Text(
                                                text = stringResource(R.string.backup_vault_note),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.LANGUAGE_ABOUT -> {
                            LaunchedEffect(Unit) {
                                viewModel.checkForAppUpdates(silent = true)
                            }
                            LazyColumn(
                                state = categoryState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .elasticOverscrollContainer(isVertical = true)
                                    .testTag("language_about_lazy_column"),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding,
                                    top = 12.dp,
                                    bottom = listBottomPadding
                                ),
                                verticalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                languageAboutItems(
                                    appLanguage = preferences.appLanguage,
                                    updateState = updateState,
                                    lastCheckedAtMs = lastUpdateCheckedAtMs,
                                    onOpenLanguageDialog = { showLanguageDialog = true },
                                    onCheckForUpdates = {
                                        showUpdateResultDialog = true
                                        when (val st = updateState) {
                                            is AppUpdateState.UpdateAvailable,
                                            is AppUpdateState.Downloading,
                                            is AppUpdateState.ReadyToInstall -> {
                                                // Dialog opens directly to view release notes, download progress, or install
                                            }
                                            is AppUpdateState.Error -> viewModel.retryUpdateAction()
                                            else -> viewModel.checkForAppUpdates(silent = false)
                                        }
                                    },
                                    onAutoCheckUpdates = {
                                        viewModel.checkForAppUpdates(silent = true)
                                    }
                                )
                            }
                        }
                    }
                }

                ScrollToTopPill(
                    visible = showScrollToTop,
                    onClick = {
                        scope.launch {
                            if (reducedMotion) {
                                activeListState.scrollToItem(0)
                            } else {
                                activeListState.animateScrollToItem(0)
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = listBottomPadding)
                )
                }
                }
                }
            }
        }
    }

    val maxDialogHeightDp = PlayerGestureMath.clampDialogScrollMaxHeightDp(
        availableContainerHeightDp
    ).dp

    if (showSpeedDialog) {
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Default Playback Speed") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeightDp)
                        .verticalScroll(rememberScrollState())
                        .testTag("settings_speed_dialog_list")
                ) {
                    speeds.forEach { speed ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .clickable {
                                    scope.launch { viewModel.preferencesManager.setDefaultSpeed(speed) }
                                    showSpeedDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = preferences.defaultSpeed == speed, onClick = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("${speed}x", fontWeight = if (preferences.defaultSpeed == speed) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showSpeedDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) { Text("Close") }
            }
        )
    }

    if (showLongPressSpeedDialog) {
        val speeds = listOf(1.5f, 2.0f, 2.5f, 3.0f)
        AlertDialog(
            onDismissRequest = { showLongPressSpeedDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Long-Press Boost Speed") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeightDp)
                        .verticalScroll(rememberScrollState())
                ) {
                    speeds.forEach { speed ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .clickable {
                                    scope.launch { viewModel.preferencesManager.setLongPressSpeed(speed) }
                                    showLongPressSpeedDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = preferences.longPressSpeed == speed, onClick = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("${speed}x", fontWeight = if (preferences.longPressSpeed == speed) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showLongPressSpeedDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) { Text("Close") }
            }
        )
    }

    if (showResizeModeDialog) {
        val modes = listOf("fit", "fill", "zoom", "stretch")
        AlertDialog(
            onDismissRequest = { showResizeModeDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Default Aspect Ratio") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeightDp)
                        .verticalScroll(rememberScrollState())
                ) {
                    modes.forEach { modeKey ->
                        val selected = preferences.defaultResizeMode.equals(modeKey, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .clickable {
                                    scope.launch { viewModel.preferencesManager.setDefaultResizeMode(modeKey) }
                                    showResizeModeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(resizeModeLabel(modeKey), fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showResizeModeDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) { Text("Close") }
            }
        )
    }

    if (showSeekIntervalDialog) {
        val intervals = listOf(5, 10, 15, 30)
        AlertDialog(
            onDismissRequest = { showSeekIntervalDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Double-Tap Seek Duration") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeightDp)
                        .verticalScroll(rememberScrollState())
                ) {
                    intervals.forEach { sec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .clickable {
                                    scope.launch { viewModel.preferencesManager.setDoubleTapSeekSeconds(sec) }
                                    showSeekIntervalDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = preferences.doubleTapSeekSeconds == sec, onClick = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("$sec seconds", fontWeight = if (preferences.doubleTapSeekSeconds == sec) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showSeekIntervalDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) { Text("Close") }
            }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Select Theme") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeightDp)
                        .verticalScroll(rememberScrollState())
                ) {
                    ThemeModeOptions.forEach { option ->
                        val isSelected = preferences.themeMode == option.key
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .clip(ToWatchGlass.RowShape)
                                .clickable {
                                    scope.launch { viewModel.preferencesManager.setThemeMode(option.key) }
                                    showThemeDialog = false
                                }
                                .padding(horizontal = 4.dp, vertical = 10.dp)
                                .testTag("theme_option_${option.key}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = isSelected, onClick = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = option.label,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showThemeDialog = false },
                    modifier = Modifier
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .testTag("theme_dialog_close_btn")
                ) {
                    Text("Close")
                }
            }
        )
    }

    if (showPinResetDialog) {
        val hasExistingPin = preferences.privateVaultPin.isNotEmpty()
        AlertDialog(
            onDismissRequest = { showPinResetDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(if (hasExistingPin) "Change Vault PIN" else "Set 4-Digit Vault PIN") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeightDp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (hasExistingPin) {
                            "Verify your current PIN before setting a new 4-digit PIN."
                        } else {
                            "Enter and confirm a 4-digit PIN for your Private Vault:"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (hasExistingPin) {
                        OutlinedTextField(
                            value = currentPinText,
                            onValueChange = {
                                if (it.length <= 4 && it.all { c -> c.isDigit() }) {
                                    currentPinText = it
                                    pinDialogError = null
                                }
                            },
                            label = { Text("Current 4-digit PIN") },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            shape = ToWatchGlass.InputShape,
                            colors = ToWatchGlass.textFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = newPinText,
                        onValueChange = {
                            if (it.length <= 4 && it.all { c -> c.isDigit() }) {
                                newPinText = it
                                pinDialogError = null
                            }
                        },
                        label = { Text(if (hasExistingPin) "New 4-digit PIN" else "4-digit PIN") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = ToWatchGlass.InputShape,
                        colors = ToWatchGlass.textFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPinText,
                        onValueChange = {
                            if (it.length <= 4 && it.all { c -> c.isDigit() }) {
                                confirmPinText = it
                                pinDialogError = null
                            }
                        },
                        label = { Text("Confirm 4-digit PIN") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = ToWatchGlass.InputShape,
                        colors = ToWatchGlass.textFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    pinDialogError?.let { err ->
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                val ready = (!hasExistingPin || currentPinText.length == 4) &&
                    newPinText.length == 4 &&
                    confirmPinText.length == 4
                Button(
                    onClick = {
                        if (newPinText != confirmPinText) {
                            pinDialogError = "New PINs do not match"
                            return@Button
                        }
                        if (hasExistingPin) {
                            viewModel.changePrivateVaultPin(currentPinText, newPinText) { changed ->
                                if (changed) {
                                    showPinResetDialog = false
                                    Toast.makeText(context, "Vault PIN updated", Toast.LENGTH_SHORT).show()
                                } else {
                                    pinDialogError = "Current PIN is incorrect"
                                }
                            }
                        } else {
                            viewModel.setupPrivateVaultPin(newPinText, unlockAfterSave = false) {
                                showPinResetDialog = false
                                Toast.makeText(context, "Vault PIN configured", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = ready,
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Save PIN")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPinResetDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showUpdateResultDialog && updateState !is AppUpdateState.Checking && updateState !is AppUpdateState.Idle) {
        UpdateStatusResultDialog(
            updateState = updateState,
            onDismiss = { showUpdateResultDialog = false },
            onRetry = { viewModel.retryUpdateAction() },
            onStartDownload = { update -> viewModel.startApkDownload(update) },
            onCancelDownload = { viewModel.cancelApkDownload() }
        )
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.application_language)) },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = maxDialogHeightDp)
                ) {
                    items(
                        items = LocaleHelper.supportedLanguages,
                        key = { it.code },
                        contentType = { "language_row" }
                    ) { lang ->
                        val isSelected = preferences.appLanguage == lang.code
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .clickable {
                                    scope.launch {
                                        viewModel.preferencesManager.setAppLanguage(lang.code)
                                        LocaleHelper.syncSystemLocale(context, lang.code)
                                    }
                                    showLanguageDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = isSelected, onClick = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(lang.displayName, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                Text(lang.nativeName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showLanguageDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) { Text(stringResource(R.string.close)) }
            }
        )
    }

    if (showLibraryLocationsDialog) {
        val locations = remember { viewModel.getLibraryLocations() }
        AlertDialog(
            onDismissRequest = { showLibraryLocationsDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = { Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(stringResource(R.string.library_locations)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeightDp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "To Watch scans and indexes videos across device directories:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    locations.forEach { loc ->
                        Card(
                            colors = ToWatchGlass.cardColors(),
                            border = ToWatchGlass.optionalCardBorder(),
                            shape = ToWatchGlass.RowShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = loc,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.refreshLibrary()
                        showLibraryLocationsDialog = false
                        Toast.makeText(context, "Scanning storage library...", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.rescan_library))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLibraryLocationsDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = { Icon(Icons.Default.RestartAlt, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Reset All Preferences?") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeightDp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text("Restores theme, accent, playback, gesture, and subtitle settings back to defaults. Your Private Vault PIN and videos remain untouched.")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetSettingsToDefaults()
                        showResetConfirmDialog = false
                        Toast.makeText(context, "Preferences restored to defaults", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetConfirmDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showExcludedFoldersDialog) {
        val folderNames = remember(allFolderSummaries, preferences.excludedFolders) {
            (allFolderSummaries.map { it.folderName } + preferences.excludedFolders)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .sortedBy { it.lowercase() }
        }
        AlertDialog(
            onDismissRequest = { showExcludedFoldersDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = { Icon(Icons.Default.FolderOff, contentDescription = null) },
            title = { Text(stringResource(R.string.excluded_folders)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeightDp)
                        .verticalScroll(rememberScrollState())
                        .testTag("excluded_folders_dialog_list"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.excluded_folders_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    if (folderNames.isEmpty()) {
                        Text(
                            text = "No folders detected yet. Scan your library first.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        folderNames.forEach { folderName ->
                            val isExcluded = preferences.excludedFolders.any { it.equals(folderName, ignoreCase = true) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                                    .clickable { viewModel.toggleExcludedFolder(folderName) }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isExcluded,
                                    onCheckedChange = null
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = folderName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showExcludedFoldersDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text(stringResource(R.string.done_action))
                }
            },
            dismissButton = {
                if (preferences.excludedFolders.isNotEmpty()) {
                    TextButton(
                        onClick = { viewModel.setExcludedFolders(emptySet()) },
                        modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    ) {
                        Text(stringResource(R.string.restore_all))
                    }
                }
            }
        )
    }

    activeRationaleItem?.let { item ->
        PermissionRationaleDialog(
            permissionTitle = item.title,
            rationaleDetail = item.rationaleDetail,
            showSettingsFallback = declinedKinds[item.kind] == true && item.kind != ManagedPermissionKind.VIDEO_LIBRARY,
            onDismiss = { activeRationaleItem = null },
            onContinueRequest = {
                activeRationaleItem = null
                if (item.runtimePermissions.isNotEmpty()) {
                    pendingRequestKind = item.kind
                    settingsPermissionLauncher.launch(item.runtimePermissions.toTypedArray())
                } else {
                    PermissionCoordinator.openAppSettings(context)
                }
            },
            onOpenSettings = {
                activeRationaleItem = null
                PermissionCoordinator.openAppSettings(context)
            }
        )
    }
}

@Composable
private fun SettingsCategoryHubRow(
    entry: SettingsHubEntry,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        shape = shape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation(),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusHighlight(shape = shape)
            .applePressScale(interactionSource, pressedScale = 0.985f)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .testTag(entry.testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 72.dp)
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToWatchTonalIconBadge(
                icon = entry.icon,
                size = ToWatchGlass.BadgeSize,
                iconSize = ToWatchGlass.BadgeIconSize,
                shape = CircleShape,
                onTonalCard = true
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (entry.badgeText != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = ToWatchGlass.PillShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.testTag("${entry.testTag}_badge")
                ) {
                    Text(
                        text = entry.badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CacheToggleRow(
    title: String,
    subtitle: String,
    sizeBytes: Long,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            MediaRepository.formatBytes(sizeBytes),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
internal fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
    )
}

@Composable
private fun SettingsItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .applePressScale(interactionSource, pressedScale = 0.985f)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToWatchTonalIconBadge(
            icon = icon,
            size = 40.dp,
            iconSize = 21.dp,
            shape = CircleShape,
            onTonalCard = true
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun SettingsSwitchItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val badgeBg by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
            checked -> MaterialTheme.colorScheme.primaryContainer
            !LocalIsDarkTheme.current -> MaterialTheme.colorScheme.surface
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MotionSpecs.colorMorphSpec(motionStyle, reducedMotion),
        label = "switch_badge_bg"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToWatchTonalIconBadge(
            icon = icon,
            size = 40.dp,
            iconSize = 21.dp,
            shape = CircleShape,
            onTonalCard = true,
            containerColor = badgeBg,
            iconTint = if (checked && enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = if (enabled) onCheckedChange else null,
            enabled = enabled
        )
    }
}
