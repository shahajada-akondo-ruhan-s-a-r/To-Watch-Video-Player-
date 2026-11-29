package com.example.ui.screens.hidden

import android.app.Activity
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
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

    BackHandler {
        viewModel.lockPrivateVault()
        onBack()
    }

    val isUnlocked by viewModel.isPrivateVaultUnlocked.collectAsStateWithLifecycle()
    val hiddenVideos by viewModel.hiddenVideos.collectAsStateWithLifecycle()
    val rawVideos by viewModel.rawVideos.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val vaultProgress by viewModel.vaultOperationProgress.collectAsStateWithLifecycle()
    val inactivitySeconds by viewModel.inactivityRemainingSeconds.collectAsStateWithLifecycle()
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    val dockBottomPadding = LocalDockBottomPadding.current

    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pinErrorTrigger by remember { mutableIntStateOf(0) }
    val pinShakeOffset = remember { Animatable(0f) }
    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }
    var showSecurityInfoDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }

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

    // Auto-launch biometrics if configured & supported on first entry
    LaunchedEffect(isUnlocked, isBiometricAvailable) {
        if (!isUnlocked && hasPinConfigured && isBiometricAvailable && activity != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                viewModel.vaultManager.showBiometricPrompt(
                    activity = activity,
                    onSuccess = {
                        viewModel.unlockPrivateVaultWithBiometrics()
                    },
                    onError = {
                        // User cancelled or fallback to PIN
                    }
                )
            }
        }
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
                                text = if (isUnlocked) "Private Media Vault" else "Vault Security Lock",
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
                                viewModel.lockPrivateVault()
                                onBack()
                            }
                        )
                    },
                    actions = {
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
                                IconButton(
                                    onClick = { showImportDialog = true },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = "Import Video",
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.lockPrivateVault() },
                                    modifier = Modifier.size(48.dp)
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
                )
                ToWatchGlass.ScrollReactiveDivider(isScrolled = isScrolled)
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = isUnlocked,
                enter = if (reducedMotion) MotionSpecs.reducedEnter else scaleIn(MotionSpecs.CupertinoBounceSpring, initialScale = 0.8f) + fadeIn(MotionSpecs.motionTween(false, 180)),
                exit = if (reducedMotion) MotionSpecs.reducedExit else scaleOut(MotionSpecs.CupertinoFloatSpring, targetScale = 0.8f) + fadeOut(MotionSpecs.motionTween(false, 130))
            ) {
                ExtendedFloatingActionButton(
                    onClick = { showImportDialog = true },
                    shape = ToWatchGlass.SquircleShape,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Import Video") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        },
        modifier = modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    viewModel.resetInactivityTimer()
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
                                    val success = viewModel.unlockPrivateVault(newPin)
                                    if (!success) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        pinErrorTrigger++
                                        errorMessage = "Incorrect PIN. Try again."
                                        enteredPin = ""
                                    }
                                }
                            }
                        }
                    }
                }

                val onBiometricClick: () -> Unit = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && activity != null) {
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

                AnimatedContent(
                    targetState = isUnlocked,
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
                ) { unlocked ->
                if (!unlocked) {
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
                            // Left Pane: Status, PIN dots & Biometrics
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
                                    text = if (hasPinConfigured) "Enter 4-Digit Security PIN" else "Set a 4-Digit Vault PIN",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (hasPinConfigured) "Protected with Android Keystore AES-256-GCM" else "Create a master PIN to encrypt private videos",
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
                                    hasError = errorMessage != null,
                                    reducedMotion = reducedMotion
                                )
                                AnimatedVisibility(
                                    visible = errorMessage != null,
                                    enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(MotionSpecs.motionTween(false, 150)) + expandVertically(),
                                    exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(MotionSpecs.motionTween(false, 120)) + shrinkVertically()
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = errorMessage.orEmpty(),
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.testTag("vault_pin_error_text")
                                        )
                                    }
                                }
                                if (isBiometricAvailable && activity != null) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    OutlinedButton(
                                        onClick = onBiometricClick,
                                        shape = RoundedCornerShape(24.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                    ) {
                                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Unlock with Biometrics")
                                    }
                                }
                            }

                            // Right Pane: Compact Keypad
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
                                    onKeyPress = onKeypadClick
                                )
                            }
                        }
                    } else {
                        // Portrait / Tablet Centered Scrollable Keypad Screen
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
                                text = if (hasPinConfigured) "Enter 4-Digit Security PIN" else "Set a 4-Digit Vault PIN",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                text = if (hasPinConfigured) "Protected with Android Keystore AES-256-GCM encryption" else "Create a master PIN to hardware-encrypt your private videos",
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
                                hasError = errorMessage != null,
                                reducedMotion = reducedMotion
                            )

                            AnimatedVisibility(
                                visible = errorMessage != null,
                                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(MotionSpecs.motionTween(false, 150)) + expandVertically(),
                                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(MotionSpecs.motionTween(false, 120)) + shrinkVertically()
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = errorMessage.orEmpty(),
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.testTag("vault_pin_error_text")
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(if (metrics.isShortHeight) 14.dp else 24.dp))

                            PinKeypadGrid(
                                buttonSize = if (metrics.isShortHeight) 58.dp else 72.dp,
                                rowSpacing = if (metrics.isShortHeight) 8.dp else 12.dp,
                                colSpacing = if (metrics.isShortHeight) 14.dp else 20.dp,
                                onKeyPress = onKeypadClick
                            )

                            if (isBiometricAvailable && activity != null) {
                                Spacer(modifier = Modifier.height(18.dp))
                                OutlinedButton(
                                    onClick = onBiometricClick,
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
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
                                    "Import videos to physically encrypt and remove them from your public gallery.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(20.dp))
                                Button(
                                    onClick = { showImportDialog = true },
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
                                bottom = 80.dp + dockBottomPadding
                            ),
                            horizontalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing),
                            verticalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing)
                        ) {
                            item(
                                key = "vault_summary_card",
                                contentType = "vault_summary",
                                span = { GridItemSpan(cols) }
                            ) {
                                val totalSizeBytes = remember(hiddenVideos) {
                                    viewModel.vaultManager.getVaultSizeBytes()
                                }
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

                        ScrollToTopPill(
                            visible = showScrollToTop && hiddenVideos.isNotEmpty(),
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
                    headlineContent = { Text("Restore to Gallery (Unhide)") },
                    supportingContent = { Text("Decrypts file and returns it to Movies folder") },
                    leadingContent = { Icon(Icons.Default.LockOpen, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            selectedVideoForAction = null
                            viewModel.restoreVideoFromVault(video) { success ->
                                if (success) {
                                    Toast.makeText(context, "Video restored to Gallery", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Failed to restore video", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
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
                            viewModel.deleteVaultVideo(video)
                            Toast.makeText(context, "Video permanently deleted", Toast.LENGTH_SHORT).show()
                        }
                )
            }
        }
    }

    // Import from Gallery Dialog
    if (showImportDialog) {
        val availableVideos = remember(rawVideos) { rawVideos.filter { !it.isHidden } }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Select Video to Encrypt") },
            text = {
                if (availableVideos.isEmpty()) {
                    Text("No public gallery videos available to import.")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 350.dp)
                    ) {
                        items(
                            items = availableVideos,
                            key = { it.id },
                            contentType = { "vault_import_row" }
                        ) { video ->
                            ListItem(
                                headlineContent = { Text(video.title, maxLines = 1, fontWeight = FontWeight.SemiBold) },
                                supportingContent = { Text("${video.resolution} • ${MediaRepository.formatBytes(video.fileSize)}") },
                                leadingContent = { Icon(Icons.Default.VideoFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                    .clip(ToWatchGlass.RowShape)
                                    .clickable {
                                        showImportDialog = false
                                        viewModel.moveVideoToVault(video) { success ->
                                            if (success) {
                                                Toast.makeText(context, "'${video.title}' encrypted into vault", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "Failed to import video into vault", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showImportDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Encryption / Decryption Progress Dialog
    vaultProgress?.let { progress ->
        AlertDialog(
            onDismissRequest = {},
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Processing Private Media") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Hardware Encrypting (AES-256-GCM)...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    val animatedVaultProgress by animateFloatAsState(
                        targetValue = progress.coerceIn(0f, 1f),
                        animationSpec = MotionSpecs.motionTween(reducedMotion, 220),
                        label = "vault_op_progress"
                    )
                    LinearProgressIndicator(
                        progress = { animatedVaultProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            },
            confirmButton = {}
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
                        text = "Videos are physically encrypted with 256-bit AES cryptographic keys safely generated within your device hardware security module.",
                        style = MaterialTheme.typography.bodySmall
                    )

                    Text(
                        text = "2. Sandboxed Storage:",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Encrypted media resides in the app's isolated private files directory. Third-party apps and USB file transfer cannot inspect these files.",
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
                        text = "On Android 11+, the OS may require a system dialog confirmation when removing files created by other apps from your public gallery.",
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
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        interactionSource = interactionSource,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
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
