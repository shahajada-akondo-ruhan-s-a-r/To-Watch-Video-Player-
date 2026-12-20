package com.example

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.example.player.PipParamsHelper
import com.example.player.PlayerGestureMath
import com.example.ui.components.MiniAudioPlayerBar
import com.example.ui.components.MiniFloatingVideoPlayer
import com.example.ui.navigation.Screen
import com.example.ui.screens.folders.FolderDetailScreen
import com.example.ui.screens.folders.FoldersScreen
import com.example.ui.screens.hidden.PrivateVaultScreen
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.home.SearchScreen
import com.example.ui.screens.library.DuplicatesScreen
import com.example.ui.screens.library.LibraryScreen
import com.example.ui.screens.library.PlaylistDetailScreen
import com.example.ui.screens.library.PlaylistsScreen
import com.example.ui.screens.library.StorageAnalyzerScreen
import com.example.ui.screens.player.PlayerScreen
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.share.ShareHubScreen
import com.example.ui.screens.streams.NetworkStreamsScreen
import com.example.ui.screens.videos.VideosScreen
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.LocalAdaptiveMetrics
import com.example.ui.theme.LocalDeviceProfile
import com.example.ui.theme.LocalDockBottomPadding
import com.example.ui.theme.LocalIsAmoledTheme
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.LocalScrollToTopFlow
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.MotionStyle
import com.example.ui.theme.detectDeviceFormFactorProfile
import com.example.ui.theme.tvFocusHighlight
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.ToWatchTheme
import com.example.ui.theme.applePressScale
import com.example.utils.LocaleHelper
import com.example.utils.PermissionCoordinator
import com.example.utils.ToWatchNotificationManager
import com.example.utils.findActivity
import com.example.viewmodel.ToWatchViewModel
import com.example.widget.ToWatchMiniPlayerWidgetProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : FragmentActivity() {

    private val viewModel: ToWatchViewModel by viewModels()

    private val _isInPipMode = mutableStateOf(false)
    private val _pendingShortcutIntent = mutableStateOf<Intent?>(null)
    private var isPlayerDestinationActive: Boolean = false
    private var pipReceiverRegistered: Boolean = false

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != PipParamsHelper.ACTION_PIP_CONTROL) return
            when (intent.getStringExtra(PipParamsHelper.EXTRA_PIP_COMMAND)) {
                PipParamsHelper.CMD_REWIND -> {
                    val seekMs = viewModel.preferences.value.doubleTapSeekSeconds * 1000L
                    viewModel.playerManager.seekDelta(-seekMs)
                }
                PipParamsHelper.CMD_PLAY_PAUSE -> {
                    viewModel.playerManager.togglePlayPause()
                }
                PipParamsHelper.CMD_NEXT -> {
                    viewModel.playNext()
                }
                PipParamsHelper.CMD_FORWARD -> {
                    val seekMs = viewModel.preferences.value.doubleTapSeekSeconds * 1000L
                    viewModel.playerManager.seekDelta(seekMs)
                }
            }
            updateAutoPipState()
        }
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        val savedLang = LocaleHelper.readPersistedLanguageCode(newBase)
        super.attachBaseContext(LocaleHelper.applyLanguage(newBase, savedLang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        if (!pipReceiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                pipActionReceiver,
                IntentFilter(PipParamsHelper.ACTION_PIP_CONTROL),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            pipReceiverRegistered = true
        }

        if (hasMediaPermission()) {
            viewModel.refreshLibrary(force = false)
        }

        handleIncomingIntent(intent)

        setContent {
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            val currentConfig = LocalConfiguration.current
            val localizedConfig = remember(preferences.appLanguage, currentConfig) {
                LocaleHelper.buildLocalizedConfiguration(currentConfig, preferences.appLanguage)
            }
            val localizedContext = remember(preferences.appLanguage, localizedConfig) {
                LocaleHelper.persistLanguageCode(this@MainActivity, preferences.appLanguage)
                LocaleHelper.applyLanguage(this@MainActivity, preferences.appLanguage, localizedConfig)
            }
            val isRtl = preferences.appLanguage == "ar"
            val layoutDirection = if (isRtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
            val isInPipMode by _isInPipMode
            val pendingShortcutIntent by _pendingShortcutIntent
            val deviceProfile = remember(currentConfig) { detectDeviceFormFactorProfile(this@MainActivity) }

            CompositionLocalProvider(
                LocalConfiguration provides localizedConfig,
                androidx.compose.ui.platform.LocalContext provides localizedContext,
                androidx.compose.ui.platform.LocalLayoutDirection provides layoutDirection,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalDeviceProfile provides deviceProfile
            ) {
                ToWatchTheme(
                    themeMode = preferences.themeMode,
                    accentColor = preferences.accentColor,
                    useDynamicColor = preferences.useDynamicColor,
                    motionStyle = preferences.motionStyle
                ) {
                    MainAppContent(
                            viewModel = viewModel,
                            isInPipMode = isInPipMode,
                            hasInitialMediaPermission = hasMediaPermission(),
                            pendingShortcutIntent = pendingShortcutIntent,
                            onConsumeShortcutIntent = { _pendingShortcutIntent.value = null },
                            onSyncPipParams = { updateAutoPipState() },
                            onPlayerRouteActiveChanged = { isActive ->
                                isPlayerDestinationActive = isActive
                                updateAutoPipState()
                            },
                            onRequestPipMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                                packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
                            ) {
                                { enterPipForActiveVideo() }
                            } else {
                                null
                            },
                            onOpenAppSettings = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", packageName, null)
                                )
                                startActivity(intent)
                            }
                        )
                    }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (pipReceiverRegistered) {
            try {
                unregisterReceiver(pipActionReceiver)
            } catch (_: Exception) {}
            pipReceiverRegistered = false
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.clearVaultAutoLockSuppression()
        if (viewModel.isPrivateVaultUnlocked.value) {
            viewModel.resetInactivityTimer()
        }
        if (hasMediaPermission()) {
            viewModel.refreshLibrary(force = false)
        }
        updateAutoPipState()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            viewModel.handleAppBackgrounded(
                isInPipMode = isInPictureInPictureMode,
                isPlayerScreenActive = isPlayerDestinationActive
            )
        }
        // Seal and lock the Private Vault when backgrounded (unless in PiP watching a non-vault video or an external picker/consent flow)
        val isCurrentPrivate = viewModel.playerManager.uiState.value.currentVideo?.let {
            it.isHidden || it.id.startsWith("vault_")
        } == true
        if (!isChangingConfigurations && viewModel.shouldLockVaultOnStop(isInPictureInPictureMode, isCurrentPrivate)) {
            viewModel.lockPrivateVault()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // On Android 8–11 (API 26–30), setAutoEnterEnabled doesn't exist yet, so honor the toggle here.
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O..Build.VERSION_CODES.R &&
            viewModel.preferences.value.autoEnterPipEnabled &&
            isPlayerDestinationActive
        ) {
            enterPipForActiveVideo(requirePlayingVideoMode = true)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        _isInPipMode.value = isInPictureInPictureMode
        // If PiP closed directly (user tapped X or swiped away) instead of expanding back into the foreground Activity
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) {
            viewModel.handlePipDismissed()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun enterPipForActiveVideo(requirePlayingVideoMode: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) return
        val state = viewModel.playerManager.uiState.value
        val vid = state.currentVideo ?: return
        if (vid.isHidden || vid.id.startsWith("vault_")) return
        if (requirePlayingVideoMode && (state.isAudioOnly || !state.isPlaying)) return
        try {
            val params = PipParamsHelper.buildPipParams(
                context = this,
                videoWidth = vid.width,
                videoHeight = vid.height,
                isPlaying = state.isPlaying,
                hasNext = state.hasNext,
                autoEnterPipEnabled = viewModel.preferences.value.autoEnterPipEnabled && isPlayerDestinationActive && !state.isAudioOnly
            )
            enterPictureInPictureMode(params)
        } catch (_: Exception) {}
    }

    private fun updateAutoPipState() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            try {
                val state = viewModel.playerManager.uiState.value
                val vid = state.currentVideo
                if (vid?.isHidden == true || vid?.id?.startsWith("vault_") == true) {
                    val safeParams = PipParamsHelper.buildPipParams(
                        context = this,
                        videoWidth = 0,
                        videoHeight = 0,
                        isPlaying = false,
                        hasNext = false,
                        autoEnterPipEnabled = false
                    )
                    setPictureInPictureParams(safeParams)
                    return
                }
                val allowAutoEnter = viewModel.preferences.value.autoEnterPipEnabled &&
                    isPlayerDestinationActive &&
                    !state.isAudioOnly
                val params = PipParamsHelper.buildPipParams(
                    context = this,
                    videoWidth = vid?.width ?: 0,
                    videoHeight = vid?.height ?: 0,
                    isPlaying = state.isPlaying,
                    hasNext = state.hasNext,
                    autoEnterPipEnabled = allowAutoEnter
                )
                setPictureInPictureParams(params)
            } catch (_: Exception) {}
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { uri ->
                    try {
                        if ((intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
                            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    } catch (_: Exception) {}
                    viewModel.importExternalUri(uri)
                }
            }
            ToWatchMiniPlayerWidgetProvider.ACTION_RESUME_PLAYBACK,
            ToWatchMiniPlayerWidgetProvider.ACTION_OPEN_DIRECTORIES,
            ToWatchMiniPlayerWidgetProvider.ACTION_OPEN_SHARE,
            ToWatchMiniPlayerWidgetProvider.ACTION_OPEN_SAVED,
            ToWatchNotificationManager.ACTION_OPEN_DESTINATION -> {
                _pendingShortcutIntent.value = intent
            }
        }
    }

    fun hasMediaPermission(): Boolean {
        return PermissionCoordinator.inspect(this).canScanMedia
    }
}

@Composable
fun MainAppContent(
    viewModel: ToWatchViewModel,
    isInPipMode: Boolean = false,
    hasInitialMediaPermission: Boolean = true,
    pendingShortcutIntent: Intent? = null,
    onConsumeShortcutIntent: () -> Unit = {},
    onSyncPipParams: () -> Unit = {},
    onPlayerRouteActiveChanged: (Boolean) -> Unit = {},
    onRequestPipMode: (() -> Unit)? = null,
    onOpenAppSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val orderedTopRoutes = remember { Screen.bottomNavItems.map { it.route } }
    val topLevelRoutes = remember(orderedTopRoutes) { orderedTopRoutes.toSet() }
    val scrollToTopFlow = remember { MutableSharedFlow<String>(extraBufferCapacity = 1) }

    var permissionAudit by remember { mutableStateOf(PermissionCoordinator.inspect(context)) }
    var hasDeclinedMediaPermission by remember { mutableStateOf(false) }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = PermissionCoordinator.inspect(context)
                val becameScannable = !permissionAudit.canScanMedia && updated.canScanMedia
                permissionAudit = updated
                if (updated.canScanMedia) {
                    hasDeclinedMediaPermission = false
                }
                if (becameScannable) {
                    viewModel.refreshLibrary(force = true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 1. Scoped Storage OS Consent Launcher (Android 10-16+ MediaStore Delete/Write Requests)
    val pendingMediaConsent by viewModel.pendingMediaConsent.collectAsStateWithLifecycle()
    val mediaConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.clearVaultAutoLockSuppression()
        val req = pendingMediaConsent
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            req?.onApproved?.invoke()
            viewModel.refreshLibrary()
        } else {
            req?.onDenied?.invoke()
        }
        viewModel.consumePendingMediaConsent()
    }

    LaunchedEffect(pendingMediaConsent) {
        pendingMediaConsent?.let { req ->
            viewModel.suppressVaultAutoLockForExternalFlow()
            try {
                mediaConsentLauncher.launch(
                    IntentSenderRequest.Builder(req.intentSender).build()
                )
            } catch (e: Exception) {
                e.printStackTrace()
                viewModel.clearVaultAutoLockSuppression()
                viewModel.consumePendingMediaConsent()
            }
        }
    }

    // 2. On-demand Video Library Permission Launcher (no cold-launch popup barrage, no unused Audio permission)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val updated = PermissionCoordinator.inspect(context)
        permissionAudit = updated
        if (updated.canScanMedia) {
            hasDeclinedMediaPermission = false
            viewModel.refreshLibrary()
        } else {
            hasDeclinedMediaPermission = true
        }
    }

    fun requestMediaPermission() {
        permissionLauncher.launch(PermissionCoordinator.getMediaRequestPermissions())
    }

    val dockVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            viewModel.importExternalUri(it) { importedVideo ->
                navController.navigate(Screen.playerRoute(importedVideo.id))
            }
        }
    }

    val isPlayerScreen = currentRoute?.startsWith("player/") == true
    val playerState by viewModel.playerManager.uiState.collectAsStateWithLifecycle()
    val lastResumableVideo by viewModel.lastResumableVideo.collectAsStateWithLifecycle()
    val isPrivateVaultUnlocked by viewModel.isPrivateVaultUnlocked.collectAsStateWithLifecycle()
    val playerVideoArg = navBackStackEntry?.arguments?.getString("videoId")
    val isPrivatePlaybackActive = playerState.currentVideo?.let { it.isHidden || it.id.startsWith("vault_") } == true ||
        (isPlayerScreen && playerVideoArg?.startsWith("vault_") == true)
    val hideRecentsPreview = (currentRoute == Screen.ROUTE_PRIVATE_VAULT && isPrivateVaultUnlocked) ||
        (isPlayerScreen && isPrivatePlaybackActive)

    DisposableEffect(hideRecentsPreview, context) {
        val act = context.findActivity()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { act?.setRecentsScreenshotEnabled(!hideRecentsPreview) }
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { act?.setRecentsScreenshotEnabled(true) }
            }
        }
    }

    LaunchedEffect(isPlayerScreen) {
        onPlayerRouteActiveChanged(isPlayerScreen)
    }

    LaunchedEffect(playerState.isPlaying, playerState.hasNext, playerState.currentVideo?.id, isInPipMode) {
        onSyncPipParams()
    }

    var pendingSettingsCategoryKey by remember { mutableStateOf<String?>(null) }

    val openSettingsScreen: () -> Unit = {
        navController.navigate(Screen.Settings.route) {
            launchSingleTop = true
        }
    }

    val selectTopTab: (Screen) -> Unit = { screen ->
        if (currentRoute != screen.route) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            navController.navigate(screen.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        } else {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scrollToTopFlow.tryEmit(screen.route)
        }
    }

    LaunchedEffect(pendingShortcutIntent) {
        val intent = pendingShortcutIntent ?: return@LaunchedEffect
        when (intent.action) {
            ToWatchMiniPlayerWidgetProvider.ACTION_OPEN_DIRECTORIES -> {
                navController.navigate(Screen.Folders.route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
                onConsumeShortcutIntent()
            }
            ToWatchMiniPlayerWidgetProvider.ACTION_OPEN_SHARE -> {
                navController.navigate(Screen.ROUTE_SHARE) {
                    launchSingleTop = true
                }
                onConsumeShortcutIntent()
            }
            ToWatchMiniPlayerWidgetProvider.ACTION_OPEN_SAVED -> {
                selectTopTab(Screen.Library)
                onConsumeShortcutIntent()
            }
            ToWatchMiniPlayerWidgetProvider.ACTION_RESUME_PLAYBACK -> {
                val preferredId = intent.getStringExtra(ToWatchMiniPlayerWidgetProvider.EXTRA_VIDEO_ID)
                onConsumeShortcutIntent()
                viewModel.resolveResumeVideoId(preferredId) { targetId ->
                    if (targetId != null) {
                        navController.navigate(Screen.playerRoute(targetId)) {
                            launchSingleTop = true
                        }
                    }
                }
            }
            ToWatchNotificationManager.ACTION_OPEN_DESTINATION -> {
                when (intent.getStringExtra(ToWatchNotificationManager.EXTRA_NAVIGATE_ROUTE)) {
                    ToWatchNotificationManager.ROUTE_SHARE -> {
                        navController.navigate(Screen.ROUTE_SHARE) {
                            launchSingleTop = true
                        }
                    }
                    ToWatchNotificationManager.ROUTE_VIDEOS -> {
                        selectTopTab(Screen.Videos)
                    }
                    ToWatchNotificationManager.ROUTE_SETTINGS_UPDATES -> {
                        pendingSettingsCategoryKey = "LANGUAGE_ABOUT"
                        openSettingsScreen()
                    }
                }
                onConsumeShortcutIntent()
            }
            else -> onConsumeShortcutIntent()
        }
    }

    AdaptiveContainer { metrics ->
        val isTopLevelRoute = currentRoute == null || currentRoute in topLevelRoutes
        val isMiniBarAllowedRoute = isTopLevelRoute ||
            currentRoute == Screen.ROUTE_FOLDER_DETAIL ||
            currentRoute == Screen.ROUTE_PLAYLISTS ||
            currentRoute == Screen.ROUTE_PLAYLIST_DETAIL ||
            currentRoute == Screen.ROUTE_SEARCH ||
            currentRoute == Screen.ROUTE_STREAMS
        val showChrome = isTopLevelRoute && !isPlayerScreen && !isInPipMode
        val isPrivateActive = playerState.currentVideo?.let { it.isHidden || it.id.startsWith("vault_") } == true
        val showMiniAudioBar = isMiniBarAllowedRoute && !isPlayerScreen && !isInPipMode &&
            playerState.isAudioOnly && playerState.currentVideo != null && !isPrivateActive
        val showMiniFloatingVideo = !isPlayerScreen && !isInPipMode &&
            playerState.isMiniPopupActive && !playerState.isAudioOnly && playerState.currentVideo != null && !isPrivateActive
        val useRail = showChrome && metrics.useNavigationRail
        val reducedMotion = LocalReducedMotion.current
        val motionStyle = LocalMotionStyle.current
        val navBarInsetBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val dockBottomClearance = if (showChrome && !useRail) {
            val baseClearance = if (showMiniAudioBar) 186.dp else ToWatchGlass.DockBottomClearance
            baseClearance + navBarInsetBottom
        } else if (showMiniAudioBar && !useRail) {
            88.dp + navBarInsetBottom
        } else {
            16.dp + navBarInsetBottom
        }

        CompositionLocalProvider(
            LocalDockBottomPadding provides dockBottomClearance,
            LocalScrollToTopFlow provides scrollToTopFlow,
            LocalAdaptiveMetrics provides metrics
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                val tvOverscanModifier = if (metrics.isTv && !isPlayerScreen && !isInPipMode) {
                    Modifier.padding(
                        horizontal = metrics.overscanHorizontal,
                        vertical = metrics.overscanVertical
                    )
                } else {
                    Modifier
                }
                Row(modifier = Modifier.fillMaxSize().then(tvOverscanModifier)) {
                    // Left NavigationRail for Medium / Expanded / Landscape Devices (Foldables, Tablets, Landscape Phones)
                    if (useRail) {
                        val railScrollState = rememberScrollState()
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
                                )
                                .testTag("main_nav_rail")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .verticalScroll(railScrollState)
                                    .padding(vertical = if (metrics.isShortHeight) 4.dp else 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = if (metrics.isShortHeight) {
                                    Arrangement.spacedBy(2.dp, Alignment.Top)
                                } else {
                                    Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                                }
                            ) {
                                Screen.railNavItems.forEach { screen ->
                                    val isSelected = currentRoute == screen.route
                                    NavigationRailItem(
                                        icon = {
                                            Icon(
                                                imageVector = if (isSelected) screen.selectedIcon else screen.unselectedIcon,
                                                contentDescription = stringResource(screen.titleRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(screen.titleRes),
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        selected = isSelected,
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        onClick = {
                                            if (screen == Screen.Settings) {
                                                openSettingsScreen()
                                            } else {
                                                selectTopTab(screen)
                                            }
                                        },
                                        modifier = Modifier
                                            .tvFocusHighlight(shape = RoundedCornerShape(14.dp))
                                            .testTag("rail_item_${screen.route}")
                                    )
                                }
                            }
                        }
                        VerticalDivider(
                            thickness = 0.8.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
                        )
                    }

                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = when {
                            isPlayerScreen || isInPipMode -> WindowInsets(0, 0, 0, 0)
                            useRail -> WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
                            else -> WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                NavHost(
                                    navController = navController,
                                    startDestination = Screen.Home.route,
                                    enterTransition = {
                                        when {
                                            targetState.destination.route?.startsWith("player/") == true ->
                                                MotionSpecs.playerEnterTransition(motionStyle, reducedMotion)
                                            initialState.destination.route in topLevelRoutes && targetState.destination.route in topLevelRoutes -> {
                                                val dir = PlayerGestureMath.resolveTopTabTravelDirection(
                                                    fromRoute = initialState.destination.route,
                                                    toRoute = targetState.destination.route,
                                                    orderedRoutes = orderedTopRoutes
                                                )
                                                MotionSpecs.directionalTabEnterTransition(dir, motionStyle, reducedMotion)
                                            }
                                            else -> MotionSpecs.pushEnterTransition(this, motionStyle, reducedMotion)
                                        }
                                    },
                                    exitTransition = {
                                        when {
                                            targetState.destination.route?.startsWith("player/") == true ->
                                                fadeOut(animationSpec = MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 200))
                                            initialState.destination.route in topLevelRoutes && targetState.destination.route in topLevelRoutes -> {
                                                val dir = PlayerGestureMath.resolveTopTabTravelDirection(
                                                    fromRoute = initialState.destination.route,
                                                    toRoute = targetState.destination.route,
                                                    orderedRoutes = orderedTopRoutes
                                                )
                                                MotionSpecs.directionalTabExitTransition(dir, motionStyle, reducedMotion)
                                            }
                                            else -> MotionSpecs.pushExitTransition(this, motionStyle, reducedMotion)
                                        }
                                    },
                                    popEnterTransition = {
                                        when {
                                            initialState.destination.route?.startsWith("player/") == true ->
                                                fadeIn(animationSpec = MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 200))
                                            initialState.destination.route in topLevelRoutes && targetState.destination.route in topLevelRoutes -> {
                                                val dir = PlayerGestureMath.resolveTopTabTravelDirection(
                                                    fromRoute = initialState.destination.route,
                                                    toRoute = targetState.destination.route,
                                                    orderedRoutes = orderedTopRoutes
                                                )
                                                MotionSpecs.directionalTabEnterTransition(dir, motionStyle, reducedMotion)
                                            }
                                            else -> MotionSpecs.popEnterTransition(this, motionStyle, reducedMotion)
                                        }
                                    },
                                    popExitTransition = {
                                        when {
                                            initialState.destination.route?.startsWith("player/") == true ->
                                                MotionSpecs.playerExitTransition(motionStyle, reducedMotion)
                                            initialState.destination.route in topLevelRoutes && targetState.destination.route in topLevelRoutes -> {
                                                val dir = PlayerGestureMath.resolveTopTabTravelDirection(
                                                    fromRoute = initialState.destination.route,
                                                    toRoute = targetState.destination.route,
                                                    orderedRoutes = orderedTopRoutes
                                                )
                                                MotionSpecs.directionalTabExitTransition(dir, motionStyle, reducedMotion)
                                            }
                                            else -> MotionSpecs.popExitTransition(this, motionStyle, reducedMotion)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    // Home Destination
                                    composable(Screen.Home.route) {
                                        HomeScreen(
                                            viewModel = viewModel,
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onSearchClick = {
                                                navController.navigate(Screen.ROUTE_SEARCH)
                                            },
                                            onShareClick = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            },
                                            onSettingsClick = openSettingsScreen,
                                            onNavigateToWatchLater = {
                                                viewModel.setLibrarySelectedTab(1)
                                                selectTopTab(Screen.Library)
                                            },
                                            onNavigateToFavorites = {
                                                viewModel.setLibrarySelectedTab(0)
                                                selectTopTab(Screen.Library)
                                            },
                                            onNavigateToPlaylists = {
                                                navController.navigate(Screen.ROUTE_PLAYLISTS)
                                            },
                                            onNavigateToVault = {
                                                navController.navigate(Screen.ROUTE_PRIVATE_VAULT)
                                            },
                                            onNavigateToStreams = {
                                                navController.navigate(Screen.ROUTE_STREAMS)
                                            },
                                            mediaAccessLevel = permissionAudit.mediaAccessLevel,
                                            hasDeclinedMediaPermission = hasDeclinedMediaPermission,
                                            onRequestMediaPermission = { requestMediaPermission() },
                                            onOpenAppSettings = onOpenAppSettings
                                        )
                                    }

                                    // Videos Destination
                                    composable(Screen.Videos.route) {
                                        VideosScreen(
                                            viewModel = viewModel,
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onNavigateToShare = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            },
                                            onSettingsClick = openSettingsScreen
                                        )
                                    }

                                    // Folders Destination
                                    composable(Screen.Folders.route) {
                                        FoldersScreen(
                                            viewModel = viewModel,
                                            onFolderClick = { folderName ->
                                                navController.navigate(Screen.folderDetailRoute(folderName))
                                            },
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onNavigateToShare = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            },
                                            onSettingsClick = openSettingsScreen
                                        )
                                    }

                                    // Folder Detail Sub-destination
                                    composable(
                                        route = Screen.ROUTE_FOLDER_DETAIL,
                                        arguments = listOf(navArgument("folderName") { type = NavType.StringType })
                                    ) { backStackEntry ->
                                        val folderName = backStackEntry.arguments?.getString("folderName") ?: ""
                                        FolderDetailScreen(
                                            folderName = folderName,
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onNavigateToShare = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            }
                                        )
                                    }

                                    // Library Destination
                                    composable(Screen.Library.route) {
                                        LibraryScreen(
                                            viewModel = viewModel,
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onNavigateToDuplicates = {
                                                navController.navigate(Screen.ROUTE_DUPLICATES)
                                            },
                                            onNavigateToStorageAnalyzer = {
                                                navController.navigate(Screen.ROUTE_STORAGE_ANALYZER)
                                            },
                                            onNavigateToPrivateVault = {
                                                navController.navigate(Screen.ROUTE_PRIVATE_VAULT)
                                            },
                                            onNavigateToPlaylists = {
                                                navController.navigate(Screen.ROUTE_PLAYLISTS)
                                            },
                                            onNavigateToShare = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            },
                                            onNavigateToStreams = {
                                                navController.navigate(Screen.ROUTE_STREAMS)
                                            },
                                            onOpenFileClick = {
                                                dockVideoPickerLauncher.launch(arrayOf("video/*"))
                                            },
                                            onSettingsClick = openSettingsScreen
                                        )
                                    }

                                    // Playlists Sub-destination
                                    composable(Screen.ROUTE_PLAYLISTS) {
                                        PlaylistsScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onPlaylistClick = { playlistId, playlistName ->
                                                navController.navigate(Screen.playlistDetailRoute(playlistId, playlistName))
                                            },
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onNavigateToShare = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            }
                                        )
                                    }

                                    // Playlist Detail Sub-destination
                                    composable(
                                        route = Screen.ROUTE_PLAYLIST_DETAIL,
                                        arguments = listOf(
                                            navArgument("playlistId") { type = NavType.LongType },
                                            navArgument("playlistName") { type = NavType.StringType }
                                        )
                                    ) { backStackEntry ->
                                        val playlistId = backStackEntry.arguments?.getLong("playlistId") ?: 0L
                                        val playlistName = backStackEntry.arguments?.getString("playlistName") ?: "Playlist"
                                        PlaylistDetailScreen(
                                            playlistId = playlistId,
                                            playlistName = playlistName,
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onNavigateToShare = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            }
                                        )
                                    }

                                    // Duplicates Sub-destination
                                    composable(Screen.ROUTE_DUPLICATES) {
                                        DuplicatesScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onNavigateToShare = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            }
                                        )
                                    }

                                    // Storage Analyzer Sub-destination
                                    composable(Screen.ROUTE_STORAGE_ANALYZER) {
                                        StorageAnalyzerScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onNavigateToShare = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            }
                                        )
                                    }

                                    // Private Vault Sub-destination
                                    composable(Screen.ROUTE_PRIVATE_VAULT) {
                                        PrivateVaultScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            }
                                        )
                                    }

                                    // Search Sub-destination
                                    composable(Screen.ROUTE_SEARCH) {
                                        SearchScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            },
                                            onNavigateToShare = {
                                                navController.navigate(Screen.ROUTE_SHARE)
                                            }
                                        )
                                    }

                                    // Settings Destination (Categorized Hub + Sub-Pages)
                                    composable(Screen.Settings.route) {
                                        SettingsScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onNavigateToStorageAnalyzer = {
                                                navController.navigate(Screen.ROUTE_STORAGE_ANALYZER)
                                            },
                                            initialCategoryKey = pendingSettingsCategoryKey,
                                            onConsumeInitialCategory = { pendingSettingsCategoryKey = null }
                                        )
                                    }

                                    // Video Player Fullscreen Destination
                                    composable(
                                        route = Screen.ROUTE_PLAYER,
                                        arguments = listOf(navArgument("videoId") { type = NavType.StringType })
                                    ) { backStackEntry ->
                                        val videoId = backStackEntry.arguments?.getString("videoId") ?: ""
                                        PlayerScreen(
                                            videoId = videoId,
                                            viewModel = viewModel,
                                            isInPipMode = isInPipMode,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }

                                    // To Watch Share Destination
                                    composable(Screen.ROUTE_SHARE) {
                                        ShareHubScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onPlayVideo = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            }
                                        )
                                    }

                                    // Network Streams Destination
                                    composable(Screen.ROUTE_STREAMS) {
                                        NetworkStreamsScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onVideoClick = { video ->
                                                navController.navigate(Screen.playerRoute(video.id))
                                            }
                                        )
                                    }
                                }

                                AnimatedVisibility(
                                    visible = showMiniAudioBar && useRail,
                                    enter = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedEnter else {
                                        expandVertically(expandFrom = Alignment.Bottom) +
                                            slideInVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it } +
                                            fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 180))
                                    },
                                    exit = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedExit else {
                                        shrinkVertically(shrinkTowards = Alignment.Bottom) +
                                            slideOutVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it } +
                                            fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 150))
                                    }
                                ) {
                                    playerState.currentVideo?.let { activeVideo ->
                                        MiniAudioPlayerBar(
                                            video = activeVideo,
                                            playerState = playerState,
                                            progressFlow = viewModel.playerManager.progressState,
                                            onOpenPlayer = {
                                                navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                    launchSingleTop = true
                                                }
                                            },
                                            onPreviousClick = { viewModel.playPrevious() },
                                            onPlayPauseClick = { viewModel.playerManager.togglePlayPause() },
                                            onNextClick = { viewModel.playNext() },
                                            onCloseClick = { viewModel.playerManager.stopAndExitAudioOnly() },
                                            onSeekTo = { targetMs -> viewModel.playerManager.seekTo(targetMs) },
                                            onSeekDelta = { deltaMs -> viewModel.playerManager.seekDelta(deltaMs) },
                                            onOpenVideoClick = {
                                                viewModel.playerManager.setAudioOnly(false)
                                                navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                    launchSingleTop = true
                                                }
                                            },
                                            onPipClick = onRequestPipMode?.let { triggerPip ->
                                                {
                                                    viewModel.playerManager.setAudioOnly(false)
                                                    navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                        launchSingleTop = true
                                                    }
                                                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                        triggerPip()
                                                    }, 180L)
                                                }
                                            }
                                        )
                                    }
                                }
                            }

                            // Floating Mini Player Overlay for sub-routes (Folders, Playlists, Search) without bottom dock
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showMiniAudioBar && !showChrome && !useRail,
                                enter = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedEnter else {
                                    slideInVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it } +
                                        fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 180))
                                },
                                exit = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedExit else {
                                    slideOutVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it } +
                                        fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 140))
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .windowInsetsPadding(
                                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                                    )
                                    .padding(bottom = 8.dp)
                            ) {
                                playerState.currentVideo?.let { activeVideo ->
                                    MiniAudioPlayerBar(
                                        video = activeVideo,
                                        playerState = playerState,
                                        progressFlow = viewModel.playerManager.progressState,
                                        onOpenPlayer = {
                                            navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                launchSingleTop = true
                                            }
                                        },
                                        onPreviousClick = { viewModel.playPrevious() },
                                        onPlayPauseClick = { viewModel.playerManager.togglePlayPause() },
                                        onNextClick = { viewModel.playNext() },
                                        onCloseClick = { viewModel.playerManager.stopAndExitAudioOnly() },
                                        onSeekTo = { targetMs -> viewModel.playerManager.seekTo(targetMs) },
                                        onSeekDelta = { deltaMs -> viewModel.playerManager.seekDelta(deltaMs) },
                                        onOpenVideoClick = {
                                            viewModel.playerManager.setAudioOnly(false)
                                            navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                launchSingleTop = true
                                            }
                                        },
                                        onPipClick = onRequestPipMode?.let { triggerPip ->
                                            {
                                                viewModel.playerManager.setAudioOnly(false)
                                                navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                    launchSingleTop = true
                                                }
                                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                    triggerPip()
                                                }, 180L)
                                            }
                                        }
                                    )
                                }
                            }

                            // Floating Pill Dock + Contextual Action Button Overlay (Phone Portrait)
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showChrome && !useRail,
                                enter = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedEnter else {
                                    slideInVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it } +
                                        fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 180))
                                },
                                exit = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedExit else {
                                    slideOutVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it } +
                                        fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 140))
                                },
                                modifier = Modifier.align(Alignment.BottomCenter)
                            ) {
                                val bgColor = MaterialTheme.colorScheme.background
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    bgColor.copy(alpha = 0.72f),
                                                    bgColor.copy(alpha = 0.94f)
                                                )
                                            )
                                        )
                                        .windowInsetsPadding(
                                            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                                        ),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AnimatedVisibility(
                                        visible = showMiniAudioBar,
                                        enter = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedEnter else {
                                            expandVertically(expandFrom = Alignment.Bottom) +
                                                slideInVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it } +
                                                fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 180))
                                        },
                                        exit = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedExit else {
                                            shrinkVertically(shrinkTowards = Alignment.Bottom) +
                                                slideOutVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it } +
                                                fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 150))
                                        }
                                    ) {
                                        playerState.currentVideo?.let { activeVideo ->
                                            MiniAudioPlayerBar(
                                                video = activeVideo,
                                                playerState = playerState,
                                                progressFlow = viewModel.playerManager.progressState,
                                                onOpenPlayer = {
                                                    navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                        launchSingleTop = true
                                                    }
                                                },
                                                onPreviousClick = { viewModel.playPrevious() },
                                                onPlayPauseClick = { viewModel.playerManager.togglePlayPause() },
                                                onNextClick = { viewModel.playNext() },
                                                onCloseClick = { viewModel.playerManager.stopAndExitAudioOnly() },
                                                onSeekTo = { targetMs -> viewModel.playerManager.seekTo(targetMs) },
                                                onSeekDelta = { deltaMs -> viewModel.playerManager.seekDelta(deltaMs) },
                                                onOpenVideoClick = {
                                                    viewModel.playerManager.setAudioOnly(false)
                                                    navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                        launchSingleTop = true
                                                    }
                                                },
                                                onPipClick = onRequestPipMode?.let { triggerPip ->
                                                    {
                                                        viewModel.playerManager.setAudioOnly(false)
                                                        navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                            launchSingleTop = true
                                                        }
                                                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                            triggerPip()
                                                        }, 180L)
                                                    }
                                                },
                                                modifier = Modifier.padding(bottom = 6.dp)
                                            )
                                        }
                                    }

                                    FloatingBottomDock(
                                        items = Screen.bottomNavItems,
                                        currentRoute = currentRoute,
                                        onSelectTab = selectTopTab,
                                        onContextualAction = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            when (currentRoute) {
                                                Screen.Videos.route -> dockVideoPickerLauncher.launch(arrayOf("video/*"))
                                                Screen.Folders.route -> viewModel.refreshLibrary(force = true)
                                                Screen.Library.route -> openSettingsScreen()
                                                else -> {
                                                    val target = lastResumableVideo
                                                    if (target != null) {
                                                        navController.navigate(Screen.playerRoute(target.id))
                                                    } else {
                                                        dockVideoPickerLauncher.launch(arrayOf("video/*"))
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                    )
                                }
                            }

                            if (showMiniFloatingVideo) {
                                playerState.currentVideo?.let { activeVideo ->
                                    MiniFloatingVideoPlayer(
                                        playerManager = viewModel.playerManager,
                                        title = activeVideo.title,
                                        isPlaying = playerState.isPlaying,
                                        onExpand = {
                                            viewModel.playerManager.setMiniPopupActive(false)
                                            navController.navigate(Screen.playerRoute(activeVideo.id)) {
                                                launchSingleTop = true
                                            }
                                        },
                                        onClose = {
                                            viewModel.playerManager.setMiniPopupActive(false)
                                            viewModel.playerManager.pausePlayback(resetAudioOnly = false, saveProgress = true)
                                        }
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

@Composable
private fun FloatingBottomDock(
    items: List<Screen>,
    currentRoute: String?,
    onSelectTab: (Screen) -> Unit,
    onContextualAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val isAmoled = LocalIsAmoledTheme.current
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val haptic = LocalHapticFeedback.current
    val pillBackground = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surface
    }
    val dockElevation = when {
        isAmoled -> 0.dp
        isDark -> 8.dp
        else -> 12.dp
    }
    val selectedIndex = remember(items, currentRoute) {
        items.indexOfFirst { screen ->
            currentRoute == screen.route || (currentRoute == null && screen == Screen.Home)
        }.coerceAtLeast(0)
    }
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val dockSwipeNudge = remember { Animatable(0f) }
    var reTapBounceNonce by remember { mutableIntStateOf(0) }
    val reTapPulse = remember { Animatable(1f) }
    LaunchedEffect(reTapBounceNonce, reducedMotion, motionStyle) {
        if (reTapBounceNonce > 0 && !reducedMotion && motionStyle != MotionStyle.REDUCED) {
            reTapPulse.snapTo(0.84f)
            reTapPulse.animateTo(1f, MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))
        } else {
            reTapPulse.snapTo(1f)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val swipeThresholdPx = with(density) { 42.dp.toPx() }
        val maxNudgePx = with(density) { 12.dp.toPx() }
        val touchSlop = viewConfig.touchSlop
        Surface(
            shape = CircleShape,
            color = pillBackground,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = dockElevation,
            border = ToWatchGlass.optionalCardBorder(),
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 380.dp)
                .height(ToWatchGlass.FloatingDockHeight)
                .graphicsLayer {
                    translationX = dockSwipeNudge.value
                }
                .pointerInput(selectedIndex, items, reducedMotion, motionStyle) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var totalDx = 0f
                        var isHorizontalSwipe = false
                        do {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.pressed } ?: break
                            val delta = active.positionChange()
                            val fromStart = active.position - startPos
                            if (!isHorizontalSwipe && abs(fromStart.x) > touchSlop && abs(fromStart.x) > abs(fromStart.y) * 1.25f) {
                                isHorizontalSwipe = true
                            }
                            if (isHorizontalSwipe) {
                                totalDx += delta.x
                                if (!reducedMotion && motionStyle != MotionStyle.REDUCED) {
                                    val damped = (totalDx * 0.16f).coerceIn(-maxNudgePx, maxNudgePx)
                                    scope.launch { dockSwipeNudge.snapTo(damped) }
                                }
                                active.consume()
                            }
                        } while (event.changes.any { it.pressed })

                        if (isHorizontalSwipe) {
                            when {
                                totalDx < -swipeThresholdPx && selectedIndex < items.lastIndex -> {
                                    onSelectTab(items[selectedIndex + 1])
                                }
                                totalDx > swipeThresholdPx && selectedIndex > 0 -> {
                                    onSelectTab(items[selectedIndex - 1])
                                }
                            }
                            scope.launch {
                                dockSwipeNudge.animateTo(
                                    0f,
                                    MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion)
                                )
                            }
                        }
                    }
                }
                .testTag("main_bottom_nav_bar")
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                val slotCount = items.size.coerceAtLeast(1)
                val slotWidth = maxWidth / slotCount
                val pillWidth = (slotWidth - 8.dp).coerceIn(48.dp, 64.dp)
                val animatedSlotIndex by animateFloatAsState(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = MotionSpecs.adaptiveGlideSpring(motionStyle, reducedMotion),
                    label = "dock_sliding_pill_index"
                )
                val slotWidthPx = with(density) { slotWidth.toPx() }
                val pillWidthPx = with(density) { pillWidth.toPx() }

                // GPU-only sliding capsule pill (zero per-frame measurement/relayout)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(pillWidth)
                        .height(48.dp)
                        .graphicsLayer {
                            translationX = MotionSpecs.computeDockPillOffsetPx(
                                animatedSlotIndex = animatedSlotIndex,
                                slotWidthPx = slotWidthPx,
                                pillWidthPx = pillWidthPx
                            )
                            val disableSquash = reducedMotion || motionStyle == MotionStyle.REDUCED
                            scaleX = if (disableSquash) {
                                1f
                            } else {
                                MotionSpecs.computeDockPillGlideStretch(animatedSlotIndex, selectedIndex)
                            }
                            scaleY = if (disableSquash) {
                                1f
                            } else {
                                MotionSpecs.computeDockPillSquashY(animatedSlotIndex, selectedIndex)
                            }
                        }
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEachIndexed { idx, screen ->
                        val isSelected = idx == selectedIndex
                        val label = stringResource(screen.titleRes)
                        val interactionSource = remember(screen.route) { MutableInteractionSource() }
                        val contentTint by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = MotionSpecs.adaptiveTween(motionStyle, reducedMotion, fluidDurationMs = 170),
                            label = "dockContentTint"
                        )
                        val disableIconBounce = reducedMotion || motionStyle == MotionStyle.REDUCED
                        val iconScale by animateFloatAsState(
                            targetValue = when {
                                isSelected && !disableIconBounce && motionStyle == MotionStyle.FLUID -> 1.12f
                                isSelected && !disableIconBounce -> 1.07f
                                else -> 1f
                            },
                            animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion),
                            label = "dockIconScale"
                        )
                        val iconLiftPx by animateFloatAsState(
                            targetValue = if (isSelected && !disableIconBounce && motionStyle == MotionStyle.FLUID) -3f else 0f,
                            animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion),
                            label = "dockIconLift"
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .applePressScale(interactionSource, pressedScale = 0.90f)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = ripple(bounded = true),
                                    role = Role.Tab,
                                    onClick = {
                                        if (isSelected) {
                                            reTapBounceNonce++
                                        }
                                        onSelectTab(screen)
                                    }
                                )
                                .semantics { contentDescription = label }
                                .testTag("nav_item_${screen.route}"),
                            contentAlignment = Alignment.Center
                        ) {
                            val activeBounceMultiplier = if (isSelected) reTapPulse.value else 1f
                            Icon(
                                imageVector = if (isSelected) screen.selectedIcon else screen.unselectedIcon,
                                contentDescription = label,
                                tint = contentTint,
                                modifier = Modifier
                                    .size(25.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale * activeBounceMultiplier
                                        scaleY = iconScale * activeBounceMultiplier
                                        translationY = iconLiftPx
                                    }
                            )
                        }
                    }
                }
            }
        }

        // Detached Contextual Squircle Action Button
        val actionInteraction = remember { MutableInteractionSource() }
        val (actionIcon, actionDescription) = when (currentRoute) {
            Screen.Videos.route -> Icons.Filled.FileOpen to "Open Video File"
            Screen.Folders.route -> Icons.Filled.Refresh to "Rescan Folders"
            Screen.Library.route -> Icons.Filled.Settings to "Open Settings"
            else -> Icons.Filled.PlayArrow to "Resume Video"
        }

        Surface(
            onClick = onContextualAction,
            interactionSource = actionInteraction,
            shape = ToWatchGlass.SquircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            tonalElevation = 0.dp,
            shadowElevation = if (isAmoled) 0.dp else 8.dp,
            modifier = Modifier
                .size(ToWatchGlass.FloatingActionButtonSize)
                .applePressScale(actionInteraction, pressedScale = 0.90f)
                .testTag("dock_action_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = actionIcon to actionDescription,
                    transitionSpec = {
                        if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else {
                            (fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 170)) +
                                scaleIn(initialScale = 0.65f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))) togetherWith
                                (fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 110)) + scaleOut(targetScale = 0.68f))
                        }
                    },
                    label = "dock_action_icon_morph"
                ) { (icon, desc) ->
                    Icon(
                        imageVector = icon,
                        contentDescription = desc,
                        modifier = Modifier.size(27.dp)
                    )
                }
            }
        }
    }
}

