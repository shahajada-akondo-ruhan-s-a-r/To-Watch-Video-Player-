package com.example.ui.screens.share

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.database.entities.VideoEntity
import com.example.share.QrCodeUtils
import com.example.share.ShareDevicePeer
import com.example.share.ToWatchShareManager
import com.example.share.TransferSessionState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.CenteredResponsiveWrapper
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchExpressiveBackButton
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.viewmodel.ToWatchViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareHubScreen(
    viewModel: ToWatchViewModel,
    onBack: () -> Unit,
    onPlayVideo: (VideoEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val sessionState by viewModel.shareSessionState.collectAsStateWithLifecycle()
    val discoveredPeers by viewModel.discoveredSharePeers.collectAsStateWithLifecycle()
    val discoveryStatus by viewModel.shareDiscoveryStatus.collectAsStateWithLifecycle()
    val incomingRequest by viewModel.incomingShareRequest.collectAsStateWithLifecycle()
    val shareNotice by viewModel.shareNotice.collectAsStateWithLifecycle()
    val allVideos by viewModel.rawVideos.collectAsStateWithLifecycle()
    val selectedVideoIds by viewModel.shareSelectedVideoIds.collectAsStateWithLifecycle()

    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var networkStatus by remember { mutableStateOf(viewModel.getShareNetworkStatus()) }
    var showSendVideoPicker by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showManualIpDialog by remember { mutableStateOf(false) }
    var showQrScannerDialog by remember { mutableStateOf(false) }
    var showHotspotGuideDialog by remember { mutableStateOf(false) }

    val nearbyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshShareDiscoveryPermissions()
        networkStatus = viewModel.getShareNetworkStatus()
    }

    val requestNearbyPermission: () -> Unit = {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        nearbyPermissionLauncher.launch(perm)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                networkStatus = viewModel.getShareNetworkStatus()
                viewModel.refreshShareDiscoveryPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val handleBackNavigation: () -> Unit = {
        when {
            showSendVideoPicker -> showSendVideoPicker = false
            sessionState !is TransferSessionState.Idle -> viewModel.stopShareSession()
            else -> onBack()
        }
    }

    BackHandler(onBack = handleBackNavigation)

    val subtitle = when {
        showSendVideoPicker -> "Select Videos to Send"
        sessionState is TransferSessionState.Hosting -> "QR, Live Radar & Queue"
        sessionState is TransferSessionState.Scanning -> "Wi-Fi Direct, mDNS & QR Radar"
        sessionState is TransferSessionState.Connecting -> "Connecting to Peer"
        sessionState is TransferSessionState.AwaitingApproval -> "Awaiting Sender Approval"
        sessionState is TransferSessionState.Reconnecting -> "Reconnecting & Resuming"
        sessionState is TransferSessionState.Transferring -> "High-Speed Transfer Active"
        sessionState is TransferSessionState.Completed -> "Transfer Complete"
        sessionState is TransferSessionState.Error -> "Transfer Interrupted"
        else -> "Offline High-Speed Transfer"
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("share_hub_root"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                ToWatchCompactTopBar(
                    navigationIcon = {
                        ToWatchExpressiveBackButton(
                            onClick = handleBackNavigation,
                            modifier = Modifier.testTag("share_back_btn")
                        )
                    },
                    title = {
                        Column {
                            Text(
                                text = "To Watch Share",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        val helpInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showHotspotGuideDialog = true
                            },
                            interactionSource = helpInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(helpInteraction, pressedScale = 0.88f)
                                .testTag("share_help_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                                contentDescription = "How It Works",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                )
                ToWatchGlass.subtleDivider()
            }
        }
    ) { innerPadding ->
        AdaptiveContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { metrics ->
            CenteredResponsiveWrapper(
                maxWidth = metrics.contentMaxWidth,
                modifier = Modifier.fillMaxSize()
            ) {
                val contentKey = remember(sessionState, showSendVideoPicker) {
                    when {
                        sessionState is TransferSessionState.Idle && showSendVideoPicker -> "picker"
                        else -> sessionState::class.simpleName ?: "idle"
                    }
                }

                AnimatedContent(
                    targetState = contentKey,
                    transitionSpec = {
                        if (reducedMotion) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else {
                            (fadeIn(animationSpec = tween(200)) +
                                slideInVertically(animationSpec = MotionSpecs.CupertinoOffsetSpring) { it / 18 })
                                .togetherWith(fadeOut(animationSpec = tween(150)))
                        }
                    },
                    label = "ShareSessionContent",
                    modifier = Modifier.fillMaxSize()
                ) { _ ->
                    when (val state = sessionState) {
                        is TransferSessionState.Idle -> {
                            if (showSendVideoPicker) {
                                SendVideoPickerView(
                                    videos = allVideos,
                                    selectedIds = selectedVideoIds,
                                    searchQuery = searchQuery,
                                    metrics = metrics,
                                    onSearchQueryChange = { searchQuery = it },
                                    onToggleSelection = { viewModel.toggleShareVideoSelection(it) },
                                    onSelectAll = { viewModel.selectAllShareVideos(it) },
                                    onClearSelection = { viewModel.clearShareVideoSelection() },
                                    onStartSending = {
                                        val selectedVideos = allVideos.filter { selectedVideoIds.contains(it.id) }
                                        if (selectedVideos.isNotEmpty()) {
                                            showSendVideoPicker = false
                                            viewModel.startShareHosting(selectedVideos)
                                        }
                                    },
                                    onCancel = { showSendVideoPicker = false }
                                )
                            } else {
                                ShareHubMainDashboard(
                                    metrics = metrics,
                                    networkStatus = networkStatus,
                                    deviceName = viewModel.shareDeviceName,
                                    hasNearbyPermission = discoveryStatus.hasNearbyPermission,
                                    onRefreshNetwork = {
                                        networkStatus = viewModel.getShareNetworkStatus()
                                        viewModel.refreshShareDiscoveryPermissions()
                                    },
                                    onSendClick = {
                                        networkStatus = viewModel.getShareNetworkStatus()
                                        showSendVideoPicker = true
                                    },
                                    onReceiveClick = {
                                        networkStatus = viewModel.getShareNetworkStatus()
                                        viewModel.startShareScanning()
                                    },
                                    onScanQrClick = {
                                        networkStatus = viewModel.getShareNetworkStatus()
                                        showQrScannerDialog = true
                                    },
                                    onManualIpClick = {
                                        networkStatus = viewModel.getShareNetworkStatus()
                                        showManualIpDialog = true
                                    }
                                )
                            }
                        }

                        is TransferSessionState.Hosting -> {
                            HostingSenderView(
                                state = state,
                                discoveredReceivers = discoveredPeers,
                                discoveryStatus = discoveryStatus,
                                deviceName = viewModel.shareDeviceName,
                                metrics = metrics,
                                onRequestNearbyPermission = requestNearbyPermission,
                                onCancel = { viewModel.stopShareSession() }
                            )
                        }

                        is TransferSessionState.Scanning -> {
                            RadarScanningReceiverView(
                                discoveredPeers = discoveredPeers,
                                discoveryStatus = discoveryStatus,
                                networkStatus = networkStatus,
                                deviceName = viewModel.shareDeviceName,
                                shareNotice = shareNotice,
                                onDismissNotice = { viewModel.clearShareNotice() },
                                onRefreshNetwork = {
                                    networkStatus = viewModel.getShareNetworkStatus()
                                    viewModel.refreshShareDiscoveryPermissions()
                                },
                                onRequestNearbyPermission = requestNearbyPermission,
                                metrics = metrics,
                                onConnectPeer = { viewModel.connectToSharePeer(it, requireApproval = true) },
                                onScanQrClick = { showQrScannerDialog = true },
                                onManualIpClick = { showManualIpDialog = true },
                                onCancel = { viewModel.stopShareSession() }
                            )
                        }

                        is TransferSessionState.Connecting -> {
                            ConnectingView(
                                peerName = state.peerName,
                                ip = state.ip,
                                onCancel = { viewModel.stopShareSession() }
                            )
                        }

                        is TransferSessionState.AwaitingApproval -> {
                            AwaitingApprovalView(
                                peerName = state.peerName,
                                ip = state.ip,
                                onCancel = { viewModel.stopShareSession() }
                            )
                        }

                        is TransferSessionState.Reconnecting -> {
                            ReconnectingView(
                                state = state,
                                onCancel = { viewModel.stopShareSession() }
                            )
                        }

                        is TransferSessionState.Transferring -> {
                            TransferringView(
                                progress = state.progress,
                                onCancel = { viewModel.stopShareSession() }
                            )
                        }

                        is TransferSessionState.Completed -> {
                            TransferCompletedView(
                                state = state,
                                metrics = metrics,
                                onPlayVideo = onPlayVideo,
                                onShareMore = {
                                    viewModel.stopShareSession()
                                    showSendVideoPicker = true
                                },
                                onDone = { viewModel.stopShareSession() }
                            )
                        }

                        is TransferSessionState.Error -> {
                            TransferErrorView(
                                errorMessage = state.message,
                                onRetry = {
                                    if (!viewModel.retryShareLastAction()) {
                                        viewModel.stopShareSession()
                                    }
                                },
                                onCancel = { viewModel.stopShareSession() }
                            )
                        }
                    }
                }
            }
        }
    }

    val pendingRequest = incomingRequest
    if (pendingRequest != null && sessionState is TransferSessionState.Hosting) {
        IncomingTransferRequestDialog(
            request = pendingRequest,
            onAccept = { viewModel.respondToIncomingShareRequest(accept = true) },
            onDecline = { viewModel.respondToIncomingShareRequest(accept = false) }
        )
    }

    if (showManualIpDialog) {
        ManualIpConnectDialog(
            defaultPort = ToWatchShareManager.DEFAULT_TRANSFER_PORT,
            onDismiss = { showManualIpDialog = false },
            onConnect = { ip, port ->
                showManualIpDialog = false
                val peer = ShareDevicePeer(
                    deviceId = "manual_$ip",
                    deviceName = "Sender ($ip)",
                    ipAddress = ip,
                    port = port
                )
                viewModel.connectToSharePeer(peer, requireApproval = false)
            }
        )
    }

    if (showQrScannerDialog) {
        QrScannerOrPasteDialog(
            onDismiss = { showQrScannerDialog = false },
            onQrPayloadScanned = { payload ->
                val success = viewModel.connectToShareQr(payload)
                if (success) {
                    showQrScannerDialog = false
                } else {
                    val peer = QrCodeUtils.parseShareQr(payload)
                    if (peer != null) {
                        viewModel.connectToSharePeer(peer, requireApproval = false)
                        showQrScannerDialog = false
                    }
                }
            }
        )
    }

    if (showHotspotGuideDialog) {
        HotspotGuideDialog(onDismiss = { showHotspotGuideDialog = false })
    }
}
