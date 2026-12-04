package com.example.ui.screens.hidden

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.ui.components.VideoDisplayConfig
import com.example.ui.components.VideoListRow
import com.example.ui.components.VideoThumbnail
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.AppWidthClass
import com.example.ui.theme.CenteredResponsiveWrapper
import com.example.ui.theme.LocalDockBottomPadding
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchExpressiveBackButton
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.ui.theme.elasticOverscrollContainer
import com.example.ui.theme.rememberRevealedKeyRegistry
import com.example.ui.theme.scrollRevealItem
import com.example.utils.findActivity
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateVaultScreen(
    viewModel: ToWatchViewModel,
    onBack: () -> Unit,
    onVideoClick: (VideoEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val ownerActivity = LocalActivityResultRegistryOwner.current as? Activity
    val activity = remember(context, ownerActivity) { ownerActivity ?: context.findActivity() }

    val isUnlocked by viewModel.isPrivateVaultUnlocked.collectAsStateWithLifecycle()
    val isPreferencesLoaded by viewModel.isPreferencesLoaded.collectAsStateWithLifecycle()
    val hiddenVideos by viewModel.hiddenVideos.collectAsStateWithLifecycle()
    val rawVideos by viewModel.rawVideos.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val vaultOperationState by viewModel.vaultOperationState.collectAsStateWithLifecycle()
    val vaultNoticeMessage by viewModel.vaultNoticeMessage.collectAsStateWithLifecycle()
    val inactivitySeconds by viewModel.inactivityRemainingSeconds.collectAsStateWithLifecycle()
    val lockoutSeconds by viewModel.pinLockoutRemainingSeconds.collectAsStateWithLifecycle()
    val selectedVaultIds by viewModel.selectedVaultVideoIds.collectAsStateWithLifecycle()

    LaunchedEffect(vaultNoticeMessage) {
        vaultNoticeMessage?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.consumeVaultNotice()
        }
    }
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    val dockBottomPadding = LocalDockBottomPadding.current

    var isSelectionMode by remember { mutableStateOf(false) }
    LaunchedEffect(isUnlocked, hiddenVideos) {
        if (!isUnlocked || hiddenVideos.isEmpty()) {
            isSelectionMode = false
        }
    }

    BackHandler {
        if (isUnlocked && isSelectionMode) {
            isSelectionMode = false
            viewModel.clearVaultSelection()
        } else {
            viewModel.lockPrivateVault()
            onBack()
        }
    }

    var enteredPin by remember { mutableStateOf("") }
    var setupFirstPin by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pinErrorTrigger by remember { mutableIntStateOf(0) }
    val pinShakeOffset = remember { Animatable(0f) }

    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }
    var pendingDeleteTargets by remember { mutableStateOf<List<VideoEntity>?>(null) }
    var showSecurityInfoDialog by remember { mutableStateOf(false) }
    var showSecurityControlsSheet by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showImportSourceSheet by remember { mutableStateOf(false) }
    var showLibraryImportDialog by remember { mutableStateOf(false) }

    // Async total vault size calculation off the main thread
    var totalSizeBytes by remember { mutableLongStateOf(0L) }
    LaunchedEffect(hiddenVideos, isUnlocked) {
        totalSizeBytes = if (isUnlocked && hiddenVideos.isNotEmpty()) {
            viewModel.vaultManager.getVaultSizeBytes()
        } else {
            0L
        }
    }

    // Play-policy compliant Android Photo Picker + SAF fallback for importing device videos straight to vault
    val deviceDocumentFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        viewModel.clearVaultAutoLockSuppression()
        if (uris.isNotEmpty()) {
            viewModel.importExternalUrisToVault(uris) { count ->
                val msg = if (count > 0) {
                    "Encrypted $count video${if (count == 1) "" else "s"} into Private Vault"
                } else {
                    "Unable to import selected video"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val devicePhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris: List<Uri> ->
        viewModel.clearVaultAutoLockSuppression()
        if (uris.isNotEmpty()) {
            viewModel.importExternalUrisToVault(uris) { count ->
                val msg = if (count > 0) {
                    "Encrypted $count video${if (count == 1) "" else "s"} into Private Vault"
                } else {
                    "Unable to import selected video"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val launchDeviceVideoPicker: () -> Unit = {
        viewModel.suppressVaultAutoLockForExternalFlow()
        try {
            devicePhotoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            )
        } catch (_: Throwable) {
            try {
                deviceDocumentFallbackLauncher.launch(arrayOf("video/*"))
            } catch (_: Throwable) {
                viewModel.clearVaultAutoLockSuppression()
                Toast.makeText(context, "No video picker available on device", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val vaultGridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val revealedKeys = rememberRevealedKeyRegistry()
    val isScrolled by remember(isUnlocked) {
        derivedStateOf {
            isUnlocked && (vaultGridState.firstVisibleItemIndex > 0 || vaultGridState.firstVisibleItemScrollOffset > 12)
        }
    }
    val showScrollToTop by remember(isUnlocked) {
        derivedStateOf { isUnlocked && vaultGridState.firstVisibleItemIndex >= 4 }
    }

    LaunchedEffect(pinErrorTrigger, reducedMotion) {
        if (pinErrorTrigger > 0 && !reducedMotion) {
            val keyframes = listOf(-18f, 18f, -12f, 12f, -6f, 6f, 0f)
            for (target in keyframes) {
                pinShakeOffset.animateTo(target, tween(38))
            }
        } else {
            pinShakeOffset.snapTo(0f)
        }
    }

    val hasPinConfigured = preferences.privateVaultPin.isNotEmpty()
    val isBiometricAvailable = remember { viewModel.vaultManager.isBiometricSupported() }
    val biometricEnabledAndReady = hasPinConfigured &&
        preferences.privateVaultBiometric &&
        isBiometricAvailable &&
        lockoutSeconds == 0

    // Auto-launch biometrics only when enabled in settings, PIN is configured, and not locked out
    LaunchedEffect(
        isUnlocked,
        isPreferencesLoaded,
        biometricEnabledAndReady,
        activity
    ) {
        if (!isUnlocked && isPreferencesLoaded && biometricEnabledAndReady && activity != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                viewModel.vaultManager.showBiometricPrompt(
                    activity = activity,
                    onSuccess = {
                        viewModel.unlockPrivateVaultWithBiometrics()
                    },
                    onError = {
                        // Fallback cleanly to PIN keypad
                    }
                )
            }
        }
    }

    val effectiveErrorText = when {
        lockoutSeconds > 0 -> "Too many incorrect attempts. Try again in ${lockoutSeconds}s"
        else -> errorMessage
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                ToWatchCompactTopBar(
                    title = {
                        Column {
                            Text(
                                text = when {
                                    isUnlocked && isSelectionMode -> "${selectedVaultIds.size} Selected"
                                    isUnlocked -> "Private Media Vault"
                                    else -> "Vault Security Lock"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            AnimatedVisibility(
                                visible = isUnlocked,
                                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(MotionSpecs.motionTween(false, 180)) + expandVertically(),
                                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(MotionSpecs.motionTween(false, 130)) + shrinkVertically()
                            ) {
                                Text(
                                    text = "Auto-lock in ${inactivitySeconds}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (inactivitySeconds <= 15) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        ToWatchExpressiveBackButton(
                            onClick = {
                                if (isUnlocked && isSelectionMode) {
                                    isSelectionMode = false
                                    viewModel.clearVaultSelection()
                                } else {
                                    viewModel.lockPrivateVault()
                                    onBack()
                                }
                            }
                        )
                    },
                    actions = {
                        if (isUnlocked && isSelectionMode) {
                            val allSelected = hiddenVideos.isNotEmpty() && selectedVaultIds.size == hiddenVideos.size
                            TextButton(
                                onClick = {
                                    if (allSelected) {
                                        viewModel.clearVaultSelection()
                                    } else {
                                        viewModel.selectAllVaultVideos(hiddenVideos)
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(if (allSelected) "None" else "All")
                            }
                            IconButton(
                                onClick = {
                                    isSelectionMode = false
                                    viewModel.clearVaultSelection()
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Exit Selection")
                            }
                        } else {
                            IconButton(
                                onClick = { showSecurityInfoDialog = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = "Security Info",
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            AnimatedVisibility(
                                visible = isUnlocked,
                                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(MotionSpecs.motionTween(false, 180)) + scaleIn(initialScale = 0.85f),
                                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(MotionSpecs.motionTween(false, 130)) + scaleOut(targetScale = 0.85f)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (hiddenVideos.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                viewModel.clearVaultSelection()
                                                isSelectionMode = true
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("vault_select_mode_btn")
                                        ) {
                                            Icon(
                                                Icons.Default.SelectAll,
                                                contentDescription = "Select Videos",
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showSecurityControlsSheet = true },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("vault_security_settings_btn")
                                    ) {
                                        Icon(
                                            Icons.Default.Tune,
                                            contentDescription = "Vault Security Settings",
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { showImportSourceSheet = true },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("vault_import_top_btn")
                                    ) {
                                        Icon(
                                            Icons.Default.Add,
                                            contentDescription = "Import Video",
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            enteredPin = ""
                                            setupFirstPin = null
                                            errorMessage = null
                                            viewModel.lockPrivateVault()
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("vault_lock_now_btn")
                                    ) {
                                        Icon(
                                            Icons.Default.Lock,
                                            contentDescription = "Lock Vault",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                )
                ToWatchGlass.ScrollReactiveDivider(isScrolled = isScrolled)
                AnimatedVisibility(
                    visible = isUnlocked && vaultOperationState != null,
                    enter = if (reducedMotion) MotionSpecs.reducedEnter else expandVertically() + fadeIn(MotionSpecs.motionTween(false, 180)),
                    exit = if (reducedMotion) MotionSpecs.reducedExit else shrinkVertically() + fadeOut(MotionSpecs.motionTween(false, 150))
                ) {
                    vaultOperationState?.let { op ->
                        VaultOperationProgressBanner(
                            state = op,
                            reducedMotion = reducedMotion,
                            onCancel = { viewModel.cancelVaultOperation() },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = isUnlocked && !isSelectionMode,
                enter = if (reducedMotion) MotionSpecs.reducedEnter else scaleIn(MotionSpecs.CupertinoBounceSpring, initialScale = 0.8f) + fadeIn(MotionSpecs.motionTween(false, 180)),
                exit = if (reducedMotion) MotionSpecs.reducedExit else scaleOut(MotionSpecs.CupertinoFloatSpring, targetScale = 0.8f) + fadeOut(MotionSpecs.motionTween(false, 130))
            ) {
                ExtendedFloatingActionButton(
                    onClick = { showImportSourceSheet = true },
                    shape = ToWatchGlass.SquircleShape,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Import Video") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .testTag("vault_fab_import")
                )
            }
        },
        modifier = modifier.pointerInput(isUnlocked) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    if (isUnlocked) {
                        viewModel.resetInactivityTimer()
                    }
                }
            }
        }
    ) { paddingValues ->
        AdaptiveContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) { metrics ->
            CenteredResponsiveWrapper(
                maxWidth = metrics.contentMaxWidth,
                modifier = Modifier.fillMaxSize()
            ) {
                val onKeypadClick: (String) -> Unit = { key ->
                    if (isPreferencesLoaded && lockoutSeconds == 0) {
                        errorMessage = null
                        when (key) {
                            "CLEAR" -> enteredPin = ""
                            "DEL" -> {
                                if (enteredPin.isNotEmpty()) {
                                    enteredPin = enteredPin.dropLast(1)
                                }
                            }
                            else -> {
                                if (enteredPin.length < 4) {
                                    val newPin = enteredPin + key
                                    enteredPin = newPin
                                    if (newPin.length == 4) {
                                        if (!hasPinConfigured) {
                                            val first = setupFirstPin
                                            if (first == null) {
                                                setupFirstPin = newPin
                                                enteredPin = ""
                                            } else if (first == newPin) {
                                                setupFirstPin = null
                                                enteredPin = ""
                                                viewModel.setupPrivateVaultPin(newPin)
                                                Toast.makeText(context, "Vault PIN set", Toast.LENGTH_SHORT).show()
                                            } else {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                pinErrorTrigger++
                                                errorMessage = "PINs did not match. Start again."
                                                setupFirstPin = null
                                                enteredPin = ""
                                            }
                                        } else {
                                            val success = viewModel.unlockPrivateVault(newPin)
                                            if (!success) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                pinErrorTrigger++
                                                errorMessage = "Incorrect PIN. Try again."
                                            }
                                            enteredPin = ""
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val onBiometricClick: () -> Unit = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && activity != null && biometricEnabledAndReady) {
                        viewModel.vaultManager.showBiometricPrompt(
                            activity = activity,
                            onSuccess = {
                                viewModel.unlockPrivateVaultWithBiometrics()
                            },
                            onError = { err ->
                                errorMessage = err
                            }
                        )
                    }
                }

                val lockTitle = when {
                    hasPinConfigured -> "Enter 4-Digit Security PIN"
                    setupFirstPin != null -> "Confirm 4-Digit Vault PIN"
                    else -> "Set a 4-Digit Vault PIN"
                }
                val lockSubtitle = when {
                    hasPinConfigured -> "Protected with Android Keystore AES-256-GCM encryption"
                    setupFirstPin != null -> "Re-enter your 4-digit PIN to confirm"
                    else -> "Create a master PIN to hardware-encrypt your private videos"
                }

                AnimatedContent(
                    targetState = Pair(isUnlocked, isPreferencesLoaded),
                    transitionSpec = {
                        if (reducedMotion) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else {
                            (fadeIn(MotionSpecs.motionTween(false, 220)) + scaleIn(initialScale = 0.96f, animationSpec = MotionSpecs.CupertinoFloatSpring)) togetherWith
                                fadeOut(MotionSpecs.motionTween(false, 150))
                        }
                    },
                    label = "vault_lock_unlock_transition",
                    modifier = Modifier.fillMaxSize()
                ) { (unlocked, prefsReady) ->
                    if (!unlocked && !prefsReady) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    } else if (!unlocked) {
                        val useTwoPaneLandscape = metrics.isLandscape && metrics.widthClass != AppWidthClass.EXPANDED && !metrics.isNarrowPhone
                        if (useTwoPaneLandscape) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding()
                                    .padding(horizontal = metrics.horizontalPadding, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(24.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState()),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                        border = ToWatchGlass.optionalCardBorder(),
                                        modifier = Modifier.size(66.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Shield,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = lockTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = lockSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    PinDotsRow(
                                        enteredPinLength = enteredPin.length,
                                        dotSize = 18.dp,
                                        shakeOffsetPx = pinShakeOffset.value,
                                        hasError = effectiveErrorText != null,
                                        reducedMotion = reducedMotion
                                    )
                                    AnimatedVisibility(
                                        visible = effectiveErrorText != null,
                                        enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(MotionSpecs.motionTween(false, 150)) + expandVertically(),
                                        exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(MotionSpecs.motionTween(false, 120)) + shrinkVertically()
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = effectiveErrorText.orEmpty(),
                                                color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.testTag("vault_pin_error_text")
                                            )
                                        }
                                    }
                                    if (biometricEnabledAndReady && activity != null) {
                                        Spacer(modifier = Modifier.height(14.dp))
                                        OutlinedButton(
                                            onClick = onBiometricClick,
                                            shape = RoundedCornerShape(24.dp),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                                .testTag("vault_biometric_btn")
                                        ) {
                                            Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Unlock with Biometrics")
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState()),
                                    contentAlignment = Alignment.Center
                                ) {
                                    PinKeypadGrid(
                                        buttonSize = 58.dp,
                                        rowSpacing = 8.dp,
                                        colSpacing = 14.dp,
                                        enabled = lockoutSeconds == 0,
                                        onKeyPress = onKeypadClick
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                    border = ToWatchGlass.optionalCardBorder(),
                                    modifier = Modifier.size(68.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Shield,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Text(
                                    text = lockTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )

                                Text(
                                    text = lockSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                PinDotsRow(
                                    enteredPinLength = enteredPin.length,
                                    dotSize = 20.dp,
                                    shakeOffsetPx = pinShakeOffset.value,
                                    hasError = effectiveErrorText != null,
                                    reducedMotion = reducedMotion
                                )

                                AnimatedVisibility(
                                    visible = effectiveErrorText != null,
                                    enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(MotionSpecs.motionTween(false, 150)) + expandVertically(),
                                    exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(MotionSpecs.motionTween(false, 120)) + shrinkVertically()
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = effectiveErrorText.orEmpty(),
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.testTag("vault_pin_error_text")
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(if (metrics.isShortHeight) 14.dp else 24.dp))

                                PinKeypadGrid(
                                    buttonSize = if (metrics.isShortHeight) 58.dp else 72.dp,
                                    rowSpacing = if (metrics.isShortHeight) 8.dp else 12.dp,
                                    colSpacing = if (metrics.isShortHeight) 14.dp else 20.dp,
                                    enabled = lockoutSeconds == 0,
                                    onKeyPress = onKeypadClick
                                )

                                if (biometricEnabledAndReady && activity != null) {
                                    Spacer(modifier = Modifier.height(18.dp))
                                    OutlinedButton(
                                        onClick = onBiometricClick,
                                        shape = RoundedCornerShape(24.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                            .testTag("vault_biometric_btn")
                                    ) {
                                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Unlock with Biometrics")
                                    }
                                }
                            }
                        }
                    } else {
                        // Unlocked Private Videos List
                        if (hiddenVideos.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .widthIn(max = 460.dp)
                                        .padding(20.dp)
                                ) {
                                    Icon(
                                        Icons.Default.LockOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(54.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        "Secure Vault is Empty",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        "Import videos from your library or device picker to physically encrypt and isolate them.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(20.dp))
                                    Button(
                                        onClick = { showImportSourceSheet = true },
                                        shape = CircleShape,
                                        modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Import Video to Vault")
                                    }
                                }
                            }
                        } else {
                            val cols = metrics.listColumns
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyVerticalGrid(
                                    state = vaultGridState,
                                    columns = GridCells.Fixed(cols),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .elasticOverscrollContainer(isVertical = true),
                                    contentPadding = PaddingValues(
                                        start = metrics.horizontalPadding,
                                        end = metrics.horizontalPadding,
                                        top = 10.dp,
                                        bottom = if (isSelectionMode) 112.dp + dockBottomPadding else 80.dp + dockBottomPadding
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing),
                                    verticalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing)
                                ) {
                                    item(
                                        key = "vault_summary_card",
                                        contentType = "vault_summary",
                                        span = { GridItemSpan(cols) }
                                    ) {
                                        Card(
                                            shape = ToWatchGlass.CardShape,
                                            colors = ToWatchGlass.cardColors(emphasized = true),
                                            border = ToWatchGlass.optionalCardBorder(),
                                            elevation = ToWatchGlass.cardElevation(emphasized = true),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(ToWatchGlass.HeroCardPadding),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    modifier = Modifier.size(ToWatchGlass.BadgeSize)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Default.Security,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(ToWatchGlass.BadgeIconSize)
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${hiddenVideos.size} Encrypted Video${if (hiddenVideos.size == 1) "" else "s"}",
                                                        fontWeight = FontWeight.Bold,
                                                        style = MaterialTheme.typography.bodyLarge
                                                    )
                                                    Text(
                                                        text = "Vault Size: ${MediaRepository.formatBytes(totalSizeBytes)} • AES-256-GCM",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    itemsIndexed(
                                        items = hiddenVideos,
                                        key = { _, video -> video.id },
                                        contentType = { _, _ -> "vault_video_row" }
                                    ) { index, video ->
                                        VideoListRow(
                                            video = video,
                                            onClick = { onVideoClick(video) },
                                            onMoreClick = { selectedVideoForAction = video },
                                            isSelected = selectedVaultIds.contains(video.id),
                                            isSelectionMode = isSelectionMode,
                                            onSelectToggle = { viewModel.toggleVaultVideoSelection(video.id) },
                                            onLongClick = {
                                                if (!isSelectionMode) {
                                                    isSelectionMode = true
                                                    viewModel.clearVaultSelection()
                                                }
                                                viewModel.toggleVaultVideoSelection(video.id)
                                            },
                                            displayConfig = displayConfig,
                                            horizontalMargin = 0.dp,
                                            verticalMargin = 0.dp,
                                            modifier = Modifier
                                                .scrollRevealItem(
                                                    key = "vault_${video.id}",
                                                    index = index,
                                                    registry = revealedKeys
                                                )
                                                .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                        )
                                    }
                                }

                                // Batch Action Floating Bar in Multi-Select Mode
                                AnimatedVisibility(
                                    visible = isSelectionMode,
                                    enter = if (reducedMotion) MotionSpecs.reducedEnter else slideInVertically { it } + fadeIn(),
                                    exit = if (reducedMotion) MotionSpecs.reducedExit else slideOutVertically { it } + fadeOut(),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(horizontal = metrics.horizontalPadding, vertical = 14.dp)
                                ) {
                                    val selectedList = remember(hiddenVideos, selectedVaultIds) {
                                        hiddenVideos.filter { selectedVaultIds.contains(it.id) }
                                    }
                                    Card(
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(emphasized = true),
                                        border = ToWatchGlass.optionalCardBorder(selected = true),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (selectedList.isNotEmpty()) {
                                                        viewModel.restoreVaultVideos(selectedList) { _, _ ->
                                                            isSelectionMode = false
                                                        }
                                                    }
                                                },
                                                enabled = selectedList.isNotEmpty(),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("vault_batch_restore_btn")
                                            ) {
                                                Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Restore (${selectedList.size})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Button(
                                                onClick = {
                                                    if (selectedList.isNotEmpty()) {
                                                        pendingDeleteTargets = selectedList
                                                    }
                                                },
                                                enabled = selectedList.isNotEmpty(),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = MaterialTheme.colorScheme.error,
                                                    contentColor = MaterialTheme.colorScheme.onError
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("vault_batch_delete_btn")
                                            ) {
                                                Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Delete (${selectedList.size})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }

                                ScrollToTopPill(
                                    visible = showScrollToTop && hiddenVideos.isNotEmpty() && !isSelectionMode,
                                    onClick = {
                                        scope.launch {
                                            if (reducedMotion) {
                                                vaultGridState.scrollToItem(0)
                                            } else {
                                                vaultGridState.animateScrollToItem(0)
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 16.dp, bottom = 88.dp + dockBottomPadding)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Vault Video Action Sheet
    selectedVideoForAction?.let { video ->
        ModalBottomSheet(
            onDismissRequest = { selectedVideoForAction = null },
            shape = ToWatchGlass.SheetShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(width = 96.dp, height = 54.dp)) {
                        VideoThumbnail(
                            video = video,
                            modifier = Modifier.fillMaxSize(),
                            showDuration = false,
                            showBadges = false,
                            showProgressBar = false,
                            cornerShape = ToWatchGlass.ThumbShape
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = video.title,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${video.resolution} • ${video.format} • ${MediaRepository.formatBytes(video.fileSize)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                ToWatchGlass.subtleDivider()

                ListItem(
                    headlineContent = { Text("Play Video") },
                    leadingContent = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            selectedVideoForAction = null
                            onVideoClick(video)
                        }
                )

                ListItem(
                    headlineContent = { Text("Select Multiple") },
                    supportingContent = { Text("Batch restore or permanently delete vault items") },
                    leadingContent = { Icon(Icons.Default.SelectAll, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            selectedVideoForAction = null
                            isSelectionMode = true
                            viewModel.clearVaultSelection()
                            viewModel.toggleVaultVideoSelection(video.id)
                        }
                )

                ListItem(
                    headlineContent = { Text("Restore to Gallery (Unhide)") },
                    supportingContent = { Text("Decrypts & returns to original folder (or Movies)") },
                    leadingContent = { Icon(Icons.Default.LockOpen, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            selectedVideoForAction = null
                            viewModel.restoreVideoFromVault(video)
                        }
                        .testTag("vault_restore_action_item")
                )

                ListItem(
                    headlineContent = { Text("Delete Permanently", color = MaterialTheme.colorScheme.error) },
                    supportingContent = { Text("Irrevocably erase encrypted file from vault") },
                    leadingContent = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            selectedVideoForAction = null
                            pendingDeleteTargets = listOf(video)
                        }
                )
            }
        }
    }

    // Permanent Delete Confirmation Dialog (Single & Batch)
    pendingDeleteTargets?.let { targets ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTargets = null },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = {
                Text(
                    if (targets.size == 1) "Delete Video Permanently?" else "Delete ${targets.size} Videos Permanently?"
                )
            },
            text = {
                Text(
                    if (targets.size == 1) {
                        "'${targets.first().title}' and its encrypted backup will be permanently erased and cannot be recovered."
                    } else {
                        "These ${targets.size} encrypted vault videos will be permanently erased and cannot be recovered."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteTargets = null
                        if (targets.size == 1) {
                            viewModel.deleteVaultVideo(targets.first())
                            Toast.makeText(context, "Video permanently deleted", Toast.LENGTH_SHORT).show()
                        } else {
                            viewModel.deleteVaultVideos(targets) { deleted ->
                                isSelectionMode = false
                                Toast.makeText(context, "Permanently deleted $deleted videos", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Delete Forever")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteTargets = null },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Import Source Picker Sheet (Device Picker vs App Library)
    if (showImportSourceSheet) {
        ModalBottomSheet(
            onDismissRequest = { showImportSourceSheet = false },
            shape = ToWatchGlass.SheetShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 28.dp)
            ) {
                Text(
                    text = "Import to Private Vault",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Choose how to add videos into hardware-encrypted vault storage",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                ToWatchGlass.subtleDivider()
                Spacer(modifier = Modifier.height(8.dp))

                ListItem(
                    headlineContent = { Text("Choose from Device", fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text("Copy & encrypt videos via Android Photo Picker") },
                    leadingContent = {
                        Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            showImportSourceSheet = false
                            launchDeviceVideoPicker()
                        }
                        .testTag("vault_import_device_picker_btn")
                )

                ListItem(
                    headlineContent = { Text("Move from App Library", fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text("Select videos from To Watch & remove originals from gallery") },
                    leadingContent = {
                        Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            showImportSourceSheet = false
                            showLibraryImportDialog = true
                        }
                        .testTag("vault_import_library_btn")
                )
            }
        }
    }

    // App Library Multi-Select Import Dialog
    if (showLibraryImportDialog) {
        val availableVideos = remember(rawVideos) { rawVideos.filter { !it.isHidden } }
        var pickedIds by remember(showLibraryImportDialog) { mutableStateOf(emptySet<String>()) }

        AlertDialog(
            onDismissRequest = { showLibraryImportDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Move to Vault", modifier = Modifier.weight(1f))
                    if (availableVideos.isNotEmpty()) {
                        val allPicked = pickedIds.size == availableVideos.size
                        TextButton(
                            onClick = {
                                pickedIds = if (allPicked) emptySet() else availableVideos.map { it.id }.toSet()
                            }
                        ) {
                            Text(if (allPicked) "None" else "All")
                        }
                    }
                }
            },
            text = {
                if (availableVideos.isEmpty()) {
                    Text("No public gallery videos available to move.")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                    ) {
                        items(
                            items = availableVideos,
                            key = { it.id },
                            contentType = { "vault_import_row" }
                        ) { video ->
                            val isChecked = pickedIds.contains(video.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                    .clip(ToWatchGlass.RowShape)
                                    .clickable {
                                        pickedIds = if (isChecked) pickedIds - video.id else pickedIds + video.id
                                    }
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = {
                                        pickedIds = if (isChecked) pickedIds - video.id else pickedIds + video.id
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = video.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = "${video.resolution} • ${MediaRepository.formatBytes(video.fileSize)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targets = availableVideos.filter { pickedIds.contains(it.id) }
                        showLibraryImportDialog = false
                        viewModel.moveVideosToVault(targets) { moved, pendingConsent ->
                            val msg = when {
                                pendingConsent > 0 -> "Confirm gallery removal to finish securing $pendingConsent video(s)"
                                moved > 0 -> "Encrypted $moved video${if (moved == 1) "" else "s"} into vault"
                                else -> "No videos were moved to vault"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = pickedIds.isNotEmpty(),
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Encrypt (${pickedIds.size})")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLibraryImportDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Security Controls Sheet (Change PIN, Biometrics Toggle, Auto-Lock Timeout, Lock Now)
    if (showSecurityControlsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSecurityControlsSheet = false },
            shape = ToWatchGlass.SheetShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Vault Security Controls",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                ToWatchGlass.subtleDivider()

                ListItem(
                    headlineContent = { Text("Change Vault PIN", fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text("Verify current PIN and choose a new 4-digit PIN") },
                    leadingContent = { Icon(Icons.Default.Pin, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            showSecurityControlsSheet = false
                            showChangePinDialog = true
                        }
                )

                if (isBiometricAvailable || preferences.privateVaultBiometric) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .clip(ToWatchGlass.RowShape)
                            .clickable {
                                scope.launch {
                                    viewModel.preferencesManager.setPrivateVaultBiometric(!preferences.privateVaultBiometric)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Unlock", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Allow fingerprint / face authentication",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.privateVaultBiometric,
                            onCheckedChange = { enabled ->
                                scope.launch { viewModel.preferencesManager.setPrivateVaultBiometric(enabled) }
                            }
                        )
                    }
                }

                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(
                        text = "Auto-Lock Timeout",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(30, 60, 120, 300).forEach { seconds ->
                            val selected = preferences.privateVaultAutoLockSeconds == seconds
                            val label = if (seconds >= 60) "${seconds / 60}m" else "${seconds}s"
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setPrivateVaultAutoLockSeconds(seconds) },
                                label = { Text(label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        showSecurityControlsSheet = false
                        viewModel.lockPrivateVault()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Lock Vault Now")
                }
            }
        }
    }

    // Verified Change PIN Dialog inside Private Vault
    if (showChangePinDialog) {
        var curPin by remember { mutableStateOf("") }
        var nextPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var dialogError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showChangePinDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Change Vault PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = curPin,
                        onValueChange = {
                            if (it.length <= 4 && it.all { c -> c.isDigit() }) {
                                curPin = it
                                dialogError = null
                            }
                        },
                        label = { Text("Current 4-digit PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = ToWatchGlass.InputShape,
                        colors = ToWatchGlass.textFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nextPin,
                        onValueChange = {
                            if (it.length <= 4 && it.all { c -> c.isDigit() }) {
                                nextPin = it
                                dialogError = null
                            }
                        },
                        label = { Text("New 4-digit PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = ToWatchGlass.InputShape,
                        colors = ToWatchGlass.textFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = {
                            if (it.length <= 4 && it.all { c -> c.isDigit() }) {
                                confirmPin = it
                                dialogError = null
                            }
                        },
                        label = { Text("Confirm new PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = ToWatchGlass.InputShape,
                        colors = ToWatchGlass.textFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    dialogError?.let { err ->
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
                Button(
                    onClick = {
                        if (nextPin != confirmPin) {
                            dialogError = "New PINs do not match"
                            return@Button
                        }
                        viewModel.changePrivateVaultPin(curPin, nextPin) { changed ->
                            if (changed) {
                                showChangePinDialog = false
                                Toast.makeText(context, "Vault PIN updated", Toast.LENGTH_SHORT).show()
                            } else {
                                dialogError = "Current PIN is incorrect"
                            }
                        }
                    },
                    enabled = curPin.length == 4 && nextPin.length == 4 && confirmPin.length == 4,
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Save PIN")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showChangePinDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Security Info & Android Storage Limitations Dialog
    if (showSecurityInfoDialog) {
        AlertDialog(
            onDismissRequest = { showSecurityInfoDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = { Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Vault Security & Boundaries") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "1. Android Keystore AES-256-GCM:",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Videos and thumbnails are physically encrypted with 256-bit AES cryptographic keys inside your device hardware security module.",
                        style = MaterialTheme.typography.bodySmall
                    )

                    Text(
                        text = "2. Privacy Shield & Sandboxed Storage:",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "App-switcher recents previews, home widgets, and playback history are blocked while using Private Vault.",
                        style = MaterialTheme.typography.bodySmall
                    )

                    Text(
                        text = "3. Uninstall & Backup Notice:",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "Because files are safely sequestered inside the app sandbox, uninstalling the app will permanently delete all vault contents. Restore videos before uninstalling.",
                        style = MaterialTheme.typography.bodySmall
                    )

                    Text(
                        text = "4. Scoped Storage Deletion:",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "On Android 11+, the OS requires a system dialog confirmation when removing original files from your public gallery.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showSecurityInfoDialog = false },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Understood")
                }
            }
        )
    }
}

@Composable
private fun PinDotsRow(
    enteredPinLength: Int,
    dotSize: Dp,
    shakeOffsetPx: Float,
    hasError: Boolean,
    reducedMotion: Boolean
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .graphicsLayer { translationX = shakeOffsetPx }
            .testTag("vault_pin_dots_row")
    ) {
        repeat(4) { index ->
            val isFilled = index < enteredPinLength
            val dotColor by animateColorAsState(
                targetValue = when {
                    hasError -> MaterialTheme.colorScheme.error
                    isFilled -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
                label = "pin_dot_color_$index"
            )
            val dotScale by animateFloatAsState(
                targetValue = if (isFilled) 1.2f else 1f,
                animationSpec = MotionSpecs.motionSpring(reducedMotion, dampingRatio = 0.65f, stiffness = 520f),
                label = "pin_dot_scale_$index"
            )
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

@Composable
private fun PinKeypadGrid(
    buttonSize: Dp,
    rowSpacing: Dp,
    colSpacing: Dp,
    enabled: Boolean = true,
    onKeyPress: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(rowSpacing),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("CLEAR", "0", "DEL")
        )
        for (row in rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(colSpacing)) {
                for (key in row) {
                    KeypadButton(
                        label = key,
                        size = buttonSize,
                        enabled = enabled,
                        onClick = { onKeyPress(key) }
                    )
                }
            }
        }
    }
}

@Composable
private fun KeypadButton(
    label: String,
    size: Dp = 68.dp,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Surface(
        onClick = {
            if (enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = CircleShape,
        color = if (enabled) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f),
        border = ToWatchGlass.optionalCardBorder(),
        modifier = Modifier
            .size(size)
            .applePressScale(interactionSource, pressedScale = 0.92f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (label) {
                "DEL" -> Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Delete", modifier = Modifier.size(22.dp))
                "CLEAR" -> Text("C", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                else -> Text(label, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
        }
    }
}

@Composable
private fun VaultOperationProgressBanner(
    state: ToWatchViewModel.VaultOperationUiState,
    reducedMotion: Boolean,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = MotionSpecs.motionTween(reducedMotion, 180),
        label = "vault_banner_progress"
    )
    Card(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(emphasized = true),
        border = ToWatchGlass.optionalCardBorder(selected = true),
        elevation = ToWatchGlass.cardElevation(emphasized = true),
        modifier = modifier
            .fillMaxWidth()
            .testTag("vault_operation_progress_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isRestore) Icons.Default.LockOpen else Icons.Default.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    val countSuffix = if (state.totalCount > 1) " (${state.currentIndex}/${state.totalCount})" else ""
                    Text(
                        text = "${state.title}$countSuffix",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val telemetrySuffix = if (state.speedBytesPerSec > 0L) {
                        val mbps = state.speedBytesPerSec / (1024.0 * 1024.0)
                        val speedLabel = String.format(java.util.Locale.US, "%.1f MB/s", mbps)
                        val etaLabel = if (state.etaSeconds >= 0L) " • ~${state.etaSeconds}s left" else ""
                        "$speedLabel$etaLabel • "
                    } else ""
                    Text(
                        text = "$telemetrySuffix${state.subtitle}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (state.isCancellable) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("vault_operation_cancel_btn")
                    ) {
                        Text("Cancel")
                    }
                }
            }
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )
        }
    }
}
