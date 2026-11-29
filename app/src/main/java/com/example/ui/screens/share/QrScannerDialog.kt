package com.example.ui.screens.share

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.share.QrCodeUtils
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@Composable
fun QrScannerOrPasteDialog(
    onDismiss: () -> Unit,
    onQrPayloadScanned: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val coroutineScope = rememberCoroutineScope()

    var payloadInput by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }
    var isDecodingPhoto by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    // Re-check camera permission when returning from App Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val invalidQrText = stringResource(R.string.qr_invalid_code)
    val noQrInPhotoText = stringResource(R.string.qr_no_qr_in_photo)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isDecodingPhoto = true
            isErrorStatus = false
            statusMessage = null
            coroutineScope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    QrCodeUtils.decodeQrFromUri(context, uri)
                }
                isDecodingPhoto = false
                if (decoded == null) {
                    isErrorStatus = true
                    statusMessage = noQrInPhotoText
                } else if (QrCodeUtils.parseShareQr(decoded) != null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onQrPayloadScanned(decoded)
                } else {
                    payloadInput = decoded
                    isErrorStatus = true
                    statusMessage = invalidQrText
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF07080D)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideLandscape = maxWidth >= 600.dp && maxHeight < 540.dp

                val viewfinderBlock: @Composable (Modifier) -> Unit = { vMod ->
                    QrViewfinderSection(
                        modifier = vMod,
                        hasCameraPermission = hasCameraPermission,
                        torchEnabled = torchEnabled,
                        hasFlashUnit = hasFlashUnit,
                        cameraError = cameraError,
                        isDecodingPhoto = isDecodingPhoto,
                        onToggleTorch = { torchEnabled = !torchEnabled },
                        onPickPhoto = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onRequestCameraPermission = {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onOpenAppSettings = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            context.startActivity(intent)
                        },
                        onCameraReady = { camera ->
                            hasFlashUnit = camera.cameraInfo.hasFlashUnit()
                            cameraError = null
                        },
                        onCameraError = { err ->
                            cameraError = err
                        },
                        onValidQrDetected = { decoded ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onQrPayloadScanned(decoded)
                        },
                        onUnrecognizedQr = {
                            isErrorStatus = true
                            statusMessage = invalidQrText
                        }
                    )
                }

                val parsedCandidate = remember(payloadInput) {
                    val trimmed = payloadInput.trim()
                    if (trimmed.isEmpty()) null else QrCodeUtils.parseShareQr(trimmed)
                }

                val controlsSheetBlock: @Composable (Modifier) -> Unit = { cMod ->
                    Surface(
                        shape = ToWatchGlass.SheetShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = ToWatchGlass.optionalCardBorder(),
                        modifier = cMod
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .imePadding()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AnimatedVisibility(
                                visible = statusMessage != null,
                                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(170)) + expandVertically(),
                                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(130)) + shrinkVertically()
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isErrorStatus) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = statusMessage.orEmpty(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isErrorStatus) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = parsedCandidate != null,
                                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(170)) + expandVertically(),
                                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(130)) + shrinkVertically()
                            ) {
                                parsedCandidate?.let { peer ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Ready: ${peer.deviceName} (${peer.ipAddress}:${peer.port})",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = payloadInput,
                                    onValueChange = {
                                        payloadInput = it
                                        if (isErrorStatus) {
                                            statusMessage = null
                                            isErrorStatus = false
                                        }
                                    },
                                    label = { Text(stringResource(R.string.qr_paste_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    placeholder = { Text("towatch://share?ip=192.168...") },
                                    singleLine = true,
                                    shape = ToWatchGlass.InputShape,
                                    colors = ToWatchGlass.textFieldColors(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("qr_payload_input"),
                                    trailingIcon = {
                                        IconButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val item = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                                                    ?.getItemAt(0)?.text?.toString()
                                                if (!item.isNullOrBlank()) {
                                                    payloadInput = item.trim()
                                                    statusMessage = null
                                                    isErrorStatus = false
                                                }
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("qr_paste_button")
                                        ) {
                                            Icon(Icons.Default.ContentPaste, contentDescription = "Paste")
                                        }
                                    }
                                )

                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val candidate = payloadInput.trim()
                                        if (QrCodeUtils.parseShareQr(candidate) != null) {
                                            onQrPayloadScanned(candidate)
                                        } else {
                                            isErrorStatus = true
                                            statusMessage = invalidQrText
                                        }
                                    },
                                    enabled = payloadInput.isNotBlank(),
                                    shape = CircleShape,
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 52.dp)
                                        .testTag("qr_connect_button")
                                ) {
                                    Text(
                                        text = "Connect",
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    shape = CircleShape,
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                        .testTag("qr_gallery_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PhotoLibrary,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.qr_gallery_import),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }

                                OutlinedButton(
                                    onClick = onDismiss,
                                    shape = CircleShape,
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                ) {
                                    Text(
                                        text = stringResource(R.string.cancel),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF07080D))
                ) {
                    // Top floating glass header inside full-screen scanner
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.QrCodeScanner,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(9.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.qr_scan_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.qr_scan_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("qr_dialog_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = Color.White
                            )
                        }
                    }

                    if (isWideLandscape) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            viewfinderBlock(
                                Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                            )
                            controlsSheetBlock(
                                Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            viewfinderBlock(Modifier.fillMaxSize())
                        }
                        controlsSheetBlock(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QrViewfinderSection(
    modifier: Modifier,
    hasCameraPermission: Boolean,
    torchEnabled: Boolean,
    hasFlashUnit: Boolean,
    cameraError: String?,
    isDecodingPhoto: Boolean,
    onToggleTorch: () -> Unit,
    onPickPhoto: () -> Unit,
    onRequestCameraPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onCameraReady: (Camera) -> Unit,
    onCameraError: (String) -> Unit,
    onValidQrDetected: (String) -> Unit,
    onUnrecognizedQr: () -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF0B0D13))
            .border(
                BorderStroke(1.5.dp, primaryColor.copy(alpha = 0.55f)),
                RoundedCornerShape(20.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (hasCameraPermission && cameraError == null) {
            LiveQrCameraPreview(
                torchEnabled = torchEnabled,
                onCameraReady = onCameraReady,
                onCameraError = onCameraError,
                onValidQrDetected = onValidQrDetected,
                onUnrecognizedQr = onUnrecognizedQr,
                modifier = Modifier.fillMaxSize()
            )

            // Dark vignette + glowing Violet corner brackets + animated laser scan line
            ScannerOverlayReticle(
                accentColor = primaryColor,
                secondaryAccent = secondaryColor,
                modifier = Modifier.fillMaxSize()
            )

            // Bottom align hint pill
            Surface(
                shape = ToWatchGlass.PillShape,
                color = Color(0xAA0B0D13),
                border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.35f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp, start = 12.dp, end = 12.dp)
            ) {
                Text(
                    text = stringResource(R.string.qr_align_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            // Torch toggle button top-right (if supported)
            if (hasFlashUnit) {
                Surface(
                    shape = CircleShape,
                    color = if (torchEnabled) primaryColor else Color(0xAA0B0D13),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(48.dp)
                ) {
                    IconButton(
                        onClick = onToggleTorch,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("qr_torch_button")
                    ) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                            contentDescription = stringResource(R.string.qr_toggle_flash),
                            tint = Color.White
                        )
                    }
                }
            }
        } else {
            // Permission required or camera unavailable fallback UI
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    tint = primaryColor,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = cameraError ?: stringResource(R.string.qr_camera_permission_needed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!hasCameraPermission) {
                        Button(
                            onClick = onRequestCameraPermission,
                            shape = CircleShape,
                            modifier = Modifier
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .testTag("grant_camera_permission_button")
                        ) {
                            Text(
                                text = stringResource(R.string.qr_grant_camera),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        FilledTonalButton(
                            onClick = onOpenAppSettings,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.qr_open_settings),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onPickPhoto,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.qr_gallery_import),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        if (isDecodingPhoto) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x990B0D13)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = primaryColor)
            }
        }
    }
}

@Composable
private fun LiveQrCameraPreview(
    torchEnabled: Boolean,
    onCameraReady: (Camera) -> Unit,
    onCameraError: (String) -> Unit,
    onValidQrDetected: (String) -> Unit,
    onUnrecognizedQr: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = LocalReducedMotion.current
    val hasMatched = remember { AtomicBoolean(false) }
    var isMatchedUi by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val lastUnrecognizedWarnAt = remember { AtomicLong(0L) }

    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    LaunchedEffect(boundCamera, torchEnabled) {
        runCatching {
            boundCamera?.cameraControl?.enableTorch(torchEnabled)
        }
    }

    DisposableEffect(lifecycleOwner, previewView) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var providerRef: ProcessCameraProvider? = null
        var isDisposed = false

        val bindRunnable = Runnable {
            if (isDisposed) return@Runnable
            runCatching {
                val provider = cameraProviderFuture.get()
                providerRef = provider

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            android.util.Size(1280, 720),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val imageAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                        if (hasMatched.get() || isDisposed) return@setAnalyzer
                        val decoded = QrCodeUtils.decodeQrFromImageProxy(imageProxy)
                        if (decoded != null) {
                            val peer = QrCodeUtils.parseShareQr(decoded)
                            if (peer != null && hasMatched.compareAndSet(false, true)) {
                                mainExecutor.execute {
                                    if (!isDisposed) {
                                        isMatchedUi = true
                                        onValidQrDetected(decoded)
                                    }
                                }
                            } else if (peer == null) {
                                val now = System.currentTimeMillis()
                                val prev = lastUnrecognizedWarnAt.get()
                                if (now - prev > 1800L && lastUnrecognizedWarnAt.compareAndSet(prev, now)) {
                                    mainExecutor.execute {
                                        if (!isDisposed) {
                                            onUnrecognizedQr()
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        imageProxy.close()
                    }
                }

                val selector = when {
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> throw IllegalStateException(context.getString(R.string.qr_camera_unavailable))
                }

                provider.unbindAll()
                val camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    imageAnalysis
                )
                boundCamera = camera
                onCameraReady(camera)
            }.onFailure { err ->
                onCameraError(err.localizedMessage ?: context.getString(R.string.qr_camera_unavailable))
            }
        }

        cameraProviderFuture.addListener(bindRunnable, mainExecutor)

        onDispose {
            isDisposed = true
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { providerRef?.unbindAll() }
            analysisExecutor.shutdownNow()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(boundCamera) {
                    detectTapGestures { offset ->
                        val camera = boundCamera ?: return@detectTapGestures
                        runCatching {
                            val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                            val action = FocusMeteringAction.Builder(
                                point,
                                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                            )
                                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                .build()
                            camera.cameraControl.startFocusAndMetering(action)
                        }
                    }
                }
        )
        AnimatedVisibility(
            visible = isMatchedUi,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(160)) + scaleIn(initialScale = 0.86f, animationSpec = MotionSpecs.CupertinoDetentSpring),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(120)) + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(16.dp)
        ) {
            Surface(
                shape = ToWatchGlass.PillShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 4.dp
            ) {
                Text(
                    text = "QR Matched — Connecting...",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ScannerOverlayReticle(
    accentColor: Color,
    secondaryAccent: Color,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val laserProgress = if (reducedMotion) {
        0.50f
    } else {
        val transition = rememberInfiniteTransition(label = "qr_scan_laser")
        val animated by transition.animateFloat(
            initialValue = 0.08f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "qr_laser_y"
        )
        animated
    }

    Canvas(modifier = modifier) {
        val reticleSize = minOf(size.width, size.height) * 0.66f
        val left = (size.width - reticleSize) / 2f
        val top = (size.height - reticleSize) / 2f
        val right = left + reticleSize
        val bottom = top + reticleSize

        // Subtle scrim outside reticle
        val scrimColor = Color.Black.copy(alpha = 0.36f)
        drawRect(color = scrimColor, topLeft = Offset.Zero, size = androidx.compose.ui.geometry.Size(size.width, top))
        drawRect(color = scrimColor, topLeft = Offset(0f, bottom), size = androidx.compose.ui.geometry.Size(size.width, size.height - bottom))
        drawRect(color = scrimColor, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(left, reticleSize))
        drawRect(color = scrimColor, topLeft = Offset(right, top), size = androidx.compose.ui.geometry.Size(size.width - right, reticleSize))

        val cornerLen = reticleSize * 0.17f
        val strokeW = 3.5.dp.toPx()

        // Top-Left corner
        drawLine(accentColor, Offset(left, top + cornerLen), Offset(left, top), strokeW, StrokeCap.Round)
        drawLine(accentColor, Offset(left, top), Offset(left + cornerLen, top), strokeW, StrokeCap.Round)

        // Top-Right corner
        drawLine(accentColor, Offset(right - cornerLen, top), Offset(right, top), strokeW, StrokeCap.Round)
        drawLine(accentColor, Offset(right, top), Offset(right, top + cornerLen), strokeW, StrokeCap.Round)

        // Bottom-Left corner
        drawLine(accentColor, Offset(left, bottom - cornerLen), Offset(left, bottom), strokeW, StrokeCap.Round)
        drawLine(accentColor, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeW, StrokeCap.Round)

        // Bottom-Right corner
        drawLine(accentColor, Offset(right - cornerLen, bottom), Offset(right, bottom), strokeW, StrokeCap.Round)
        drawLine(accentColor, Offset(right, bottom - cornerLen), Offset(right, bottom), strokeW, StrokeCap.Round)

        // Animated Violet laser line inside frame
        val laserY = top + reticleSize * laserProgress
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, secondaryAccent, accentColor, secondaryAccent, Color.Transparent),
                startX = left,
                endX = right
            ),
            start = Offset(left + 10.dp.toPx(), laserY),
            end = Offset(right - 10.dp.toPx(), laserY),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
