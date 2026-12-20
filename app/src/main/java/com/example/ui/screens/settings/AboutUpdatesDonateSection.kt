package com.example.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.utils.ApkUpdateInstaller
import com.example.utils.AppUpdateChecker
import com.example.utils.AppUpdateState
import com.example.utils.LocaleHelper
import kotlinx.coroutines.delay
import java.io.File

const val NAGAD_DONATE_NUMBER = "01967154779"
private const val NAGAD_USSD_URI = "tel:*167%23"

private data class UpcomingGateway(
    val name: String,
    val subtitle: String,
    val icon: ImageVector,
    val tintColor: Color
)

private val bangladeshUpcomingGateways = listOf(
    UpcomingGateway(
        name = "bKash",
        subtitle = "Personal & Payment wallet",
        icon = Icons.Default.AccountBalanceWallet,
        tintColor = Color(0xFFD81B60)
    ),
    UpcomingGateway(
        name = "Rocket",
        subtitle = "DBBL mobile banking",
        icon = Icons.Default.RocketLaunch,
        tintColor = Color(0xFF7B1FA2)
    ),
    UpcomingGateway(
        name = "Upay & Others",
        subtitle = "Additional local wallets",
        icon = Icons.Default.Payments,
        tintColor = Color(0xFF0288D1)
    )
)

private val internationalUpcomingGateways = listOf(
    UpcomingGateway(
        name = "PayPal",
        subtitle = "Global wallet & cards",
        icon = Icons.Default.Public,
        tintColor = Color(0xFF005EA6)
    ),
    UpcomingGateway(
        name = "Stripe",
        subtitle = "Visa, Mastercard & Apple Pay",
        icon = Icons.Default.CreditCard,
        tintColor = Color(0xFF5469D4)
    ),
    UpcomingGateway(
        name = "Binance Pay",
        subtitle = "USDT & crypto transfers",
        icon = Icons.Default.CurrencyBitcoin,
        tintColor = Color(0xFFD99B00)
    ),
    UpcomingGateway(
        name = "UPI & More",
        subtitle = "Instant regional transfers",
        icon = Icons.Default.AccountBalance,
        tintColor = Color(0xFF0F9D58)
    )
)

private val ExpressiveCardShape = RoundedCornerShape(24.dp)

internal fun LazyListScope.languageAboutItems(
    appLanguage: String,
    updateState: AppUpdateState,
    lastCheckedAtMs: Long?,
    onOpenLanguageDialog: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onAutoCheckUpdates: () -> Unit
) {
    item(key = "language_section") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExpressiveSectionHeader(
                title = stringResource(R.string.language_region),
                subtitle = stringResource(R.string.language_subtitle)
            )
            Card(
                shape = ExpressiveCardShape,
                colors = ToWatchGlass.cardColors(),
                border = ToWatchGlass.optionalCardBorder(),
                elevation = ToWatchGlass.cardElevation(),
                modifier = Modifier.fillMaxWidth()
            ) {
                val interaction = remember { MutableInteractionSource() }
                val haptic = LocalHapticFeedback.current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 64.dp)
                        .applePressScale(interaction, pressedScale = 0.985f)
                        .clickable(
                            interactionSource = interaction,
                            indication = LocalIndication.current
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenLanguageDialog()
                        }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = ToWatchGlass.optionalCardBorder(),
                        modifier = Modifier.size(ToWatchGlass.BadgeSize)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(ToWatchGlass.BadgeIconSize)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.application_language),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = LocaleHelper.getLanguageDisplayName(appLanguage),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.change_action),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }

    item(key = "updates_section") {
        UpdatesDistributionSection(
            updateState = updateState,
            lastCheckedAtMs = lastCheckedAtMs,
            onCheckForUpdates = onCheckForUpdates,
            onAutoCheckUpdates = onAutoCheckUpdates
        )
    }

    item(key = "donate_section") {
        DonateSupportSection()
    }

    item(key = "version_footer") {
        SubtleVersionFooter()
    }
}

@Composable
private fun ExpressiveSectionHeader(
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun UpdatesDistributionSection(
    updateState: AppUpdateState,
    lastCheckedAtMs: Long?,
    onCheckForUpdates: () -> Unit,
    onAutoCheckUpdates: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val checkInteraction = remember { MutableInteractionSource() }
    val isChecking = updateState is AppUpdateState.Checking
    val isDownloading = updateState is AppUpdateState.Downloading

    LaunchedEffect(Unit) {
        onAutoCheckUpdates()
    }

    val latestLabel = when (updateState) {
        AppUpdateState.Idle -> "Not checked yet"
        AppUpdateState.Checking -> "Checking..."
        is AppUpdateState.UpToDate -> "Up to date"
        is AppUpdateState.NoReleases -> "No releases published"
        is AppUpdateState.UpdateAvailable -> "v${updateState.latestVersion} available"
        is AppUpdateState.Downloading -> {
            if (updateState.totalBytes > 0L) {
                val pct = ((updateState.bytesDownloaded * 100L) / updateState.totalBytes)
                    .toInt()
                    .coerceIn(0, 100)
                "Downloading $pct%"
            } else {
                "Downloading..."
            }
        }
        is AppUpdateState.ReadyToInstall -> "Ready to install"
        is AppUpdateState.Error -> if (updateState.failedUpdate != null) "Download failed" else "Check failed"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExpressiveSectionHeader(
            title = "Updates",
            subtitle = "Direct APK distribution"
        )

        Card(
            shape = ExpressiveCardShape,
            colors = ToWatchGlass.cardColors(),
            border = ToWatchGlass.optionalCardBorder(),
            elevation = ToWatchGlass.cardElevation(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("updates_distribution_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExpressiveKeyValueRow(
                    label = "Installed version",
                    value = "${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    useMonospace = true
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Latest version",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AnimatedContent(
                        targetState = latestLabel,
                        transitionSpec = {
                            if (reducedMotion) {
                                MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                            } else {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                            }
                        },
                        label = "latest_version_status"
                    ) { label ->
                        when (updateState) {
                            is AppUpdateState.UpdateAvailable,
                            is AppUpdateState.Downloading,
                            is AppUpdateState.ReadyToInstall -> {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            is AppUpdateState.NoReleases -> {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when (updateState) {
                                        is AppUpdateState.Error -> MaterialTheme.colorScheme.error
                                        AppUpdateState.Idle,
                                        AppUpdateState.Checking -> MaterialTheme.colorScheme.onSurfaceVariant
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }

                if (isDownloading) {
                    val dlState = updateState as AppUpdateState.Downloading
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (dlState.totalBytes > 0L) {
                            val progress = (dlState.bytesDownloaded.toFloat() / dlState.totalBytes.toFloat())
                                .coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val downloadedLabel = AppUpdateChecker.formatByteSize(dlState.bytesDownloaded).ifEmpty { "0.0 MB" }
                        val totalLabel = AppUpdateChecker.formatByteSize(dlState.totalBytes)
                        Text(
                            text = if (totalLabel.isNotEmpty()) {
                                "Downloading APK • $downloadedLabel / $totalLabel"
                            } else {
                                "Downloading APK • $downloadedLabel"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCheckForUpdates()
                    },
                    enabled = !isChecking,
                    interactionSource = checkInteraction,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        if (updateState is AppUpdateState.UpdateAvailable ||
                            updateState is AppUpdateState.ReadyToInstall
                        ) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)
                        }
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .applePressScale(checkInteraction, pressedScale = 0.975f)
                        .testTag("check_updates_btn")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Checking for updates...",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Icon(
                            imageVector = when (updateState) {
                                is AppUpdateState.UpdateAvailable -> Icons.Default.NewReleases
                                is AppUpdateState.Downloading -> Icons.Default.Download
                                is AppUpdateState.ReadyToInstall -> Icons.Default.InstallMobile
                                is AppUpdateState.Error -> Icons.Default.Refresh
                                else -> Icons.Default.SystemUpdateAlt
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (updateState) {
                                is AppUpdateState.UpdateAvailable -> "View update (v${updateState.latestVersion})"
                                is AppUpdateState.Downloading -> "View download progress"
                                is AppUpdateState.ReadyToInstall -> "Install update (v${updateState.update.latestVersion})"
                                is AppUpdateState.Error -> if (updateState.failedUpdate != null) "Retry download" else "Retry check"
                                else -> "Check for updates"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (lastCheckedAtMs != null) {
                    ExpressiveKeyValueRow(
                        label = "Last checked",
                        value = AppUpdateChecker.formatCheckedTime(lastCheckedAtMs),
                        valueTestTag = "updates_last_checked_text"
                    )
                }

                Text(
                    text = "Updates are verified before Android installs them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DonateSupportSection() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val copyInteraction = remember { MutableInteractionSource() }
    val dialInteraction = remember { MutableInteractionSource() }
    var copiedRecently by remember { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(2000L)
            copiedRecently = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ExpressiveSectionHeader(
            title = "Donate & Support",
            subtitle = "Support independent Android development"
        )

        // Active Nagad Spotlight Card
        Card(
            shape = ExpressiveCardShape,
            colors = ToWatchGlass.cardColors(emphasized = true),
            border = ToWatchGlass.optionalCardBorder(),
            elevation = ToWatchGlass.cardElevation(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("donate_nagad_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = ToWatchGlass.optionalCardBorder(),
                            modifier = Modifier.size(ToWatchGlass.BadgeSize)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Favorite,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(ToWatchGlass.BadgeIconSize)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Nagad (Bangladesh)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Personal • Send Money",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("nagad_active_badge")
                    ) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                        )
                    }
                }

                // Number + Copy Action Container
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = ToWatchGlass.optionalCardBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Nagad Personal Number",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = NAGAD_DONATE_NUMBER,
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("nagad_number_text")
                            )
                        }

                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("Nagad Number", NAGAD_DONATE_NUMBER)
                                )
                                copiedRecently = true
                                Toast.makeText(
                                    context,
                                    "Nagad number $NAGAD_DONATE_NUMBER copied",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            interactionSource = copyInteraction,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .applePressScale(copyInteraction, pressedScale = 0.94f)
                                .testTag("copy_nagad_btn")
                        ) {
                            Icon(
                                imageVector = if (copiedRecently) Icons.Default.Check else Icons.Default.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (copiedRecently) "Copied" else "Copy",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Quick Dial *167# USSD Shortcut (zero-permission ACTION_DIAL)
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runCatching {
                            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse(NAGAD_USSD_URI))
                            context.startActivity(dialIntent)
                        }.onFailure {
                            Toast.makeText(context, "Unable to open phone dialer", Toast.LENGTH_SHORT).show()
                        }
                    },
                    interactionSource = dialInteraction,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .applePressScale(dialInteraction, pressedScale = 0.975f)
                        .testTag("dial_nagad_ussd_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Dialpad,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Dial *167# for Nagad USSD",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Send Money Guide
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "How to support via Nagad",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "1. Open Nagad app or dial *167# and tap Send Money",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "2. Enter $NAGAD_DONATE_NUMBER (Personal)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "3. Confirm amount and reference ToWatch",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Bangladesh Gateways (Future Coming)
        UpcomingGatewaysCard(
            groupTitle = "Bangladesh Mobile Wallets",
            gateways = bangladeshUpcomingGateways,
            cardTestTag = "donate_bangladesh_card"
        )

        // International Gateways (Future Coming)
        UpcomingGatewaysCard(
            groupTitle = "International Gateways",
            gateways = internationalUpcomingGateways,
            cardTestTag = "donate_international_card"
        )
    }
}

@Composable
private fun UpcomingGatewaysCard(
    groupTitle: String,
    gateways: List<UpcomingGateway>,
    cardTestTag: String
) {
    Card(
        shape = ExpressiveCardShape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(cardTestTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = groupTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            gateways.forEachIndexed { idx, gateway ->
                if (idx > 0) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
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
                            color = gateway.tintColor.copy(alpha = 0.13f),
                            modifier = Modifier.size(ToWatchGlass.BadgeSize)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = gateway.icon,
                                    contentDescription = null,
                                    tint = gateway.tintColor,
                                    modifier = Modifier.size(ToWatchGlass.BadgeIconSize)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = gateway.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = gateway.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        border = ToWatchGlass.optionalCardBorder()
                    ) {
                        Text(
                            text = "Future Coming",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtleVersionFooter() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "To Watch • v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
            style = MaterialTheme.typography.labelMedium,
            fontFamily = JetBrainsMonoFontFamily,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("language_about_version_footer")
        )
    }
}

@Composable
private fun ExpressiveKeyValueRow(
    label: String,
    value: String,
    useMonospace: Boolean = false,
    valueTestTag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontFamily = if (useMonospace) JetBrainsMonoFontFamily else null,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = if (valueTestTag != null) Modifier.testTag(valueTestTag) else Modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpdateStatusResultDialog(
    updateState: AppUpdateState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onStartDownload: (AppUpdateState.UpdateAvailable) -> Unit,
    onCancelDownload: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val primaryInteraction = remember { MutableInteractionSource() }

    var pendingApkInstallPath by remember { mutableStateOf<String?>(null) }
    var needsInstallPermission by remember {
        mutableStateOf(!ApkUpdateInstaller.canInstallPackages(context))
    }
    var autoTriggeredInstallPath by remember { mutableStateOf<String?>(null) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val granted = ApkUpdateInstaller.canInstallPackages(context)
        needsInstallPermission = !granted
        val path = pendingApkInstallPath
        if (granted && path != null) {
            pendingApkInstallPath = null
            ApkUpdateInstaller.launchApkInstaller(context, File(path)).onFailure {
                Toast.makeText(context, "Unable to launch package installer", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(updateState) {
        val ready = updateState as? AppUpdateState.ReadyToInstall ?: return@LaunchedEffect
        val granted = ApkUpdateInstaller.canInstallPackages(context)
        needsInstallPermission = !granted
        if (autoTriggeredInstallPath != ready.apkFilePath) {
            autoTriggeredInstallPath = ready.apkFilePath
            if (granted) {
                ApkUpdateInstaller.launchApkInstaller(context, File(ready.apkFilePath))
            } else {
                pendingApkInstallPath = ready.apkFilePath
            }
        }
    }

    val dialogTitle = when (updateState) {
        is AppUpdateState.UpToDate -> "You're up to date"
        is AppUpdateState.NoReleases -> "No releases published"
        is AppUpdateState.UpdateAvailable -> "Update available"
        is AppUpdateState.Downloading -> "Downloading update"
        is AppUpdateState.ReadyToInstall -> "Ready to install"
        is AppUpdateState.Error -> if (updateState.failedUpdate != null) "Download failed" else "Unable to check updates"
        else -> "Checking for updates"
    }

    val headerIcon = when (updateState) {
        is AppUpdateState.UpToDate -> Icons.Default.CheckCircle
        is AppUpdateState.NoReleases -> Icons.Default.Info
        is AppUpdateState.UpdateAvailable -> Icons.Default.NewReleases
        is AppUpdateState.Downloading -> Icons.Default.Download
        is AppUpdateState.ReadyToInstall -> Icons.Default.InstallMobile
        is AppUpdateState.Error -> Icons.Default.CloudOff
        else -> Icons.Default.SystemUpdateAlt
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when (updateState) {
                        is AppUpdateState.Error -> MaterialTheme.colorScheme.errorContainer
                        is AppUpdateState.NoReleases -> MaterialTheme.colorScheme.surfaceContainerHighest
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    modifier = Modifier.size(ToWatchGlass.BadgeSize)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = headerIcon,
                            contentDescription = null,
                            tint = when (updateState) {
                                is AppUpdateState.Error -> MaterialTheme.colorScheme.error
                                is AppUpdateState.NoReleases -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(ToWatchGlass.BadgeIconSize)
                        )
                    }
                }
                Text(
                    text = dialogTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("update_result_dialog_title")
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (updateState) {
                    is AppUpdateState.UpToDate -> {
                        Text(
                            text = "This build matches or exceeds the newest published release (v${updateState.latestVersion}).",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Installed: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    is AppUpdateState.NoReleases -> {
                        Text(
                            text = "No published APK releases were found on the update channel yet. Check again after publishing a release.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Installed: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    is AppUpdateState.UpdateAvailable -> {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "v${updateState.latestVersion}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            val formattedSize = AppUpdateChecker.formatByteSize(updateState.apkSizeBytes)
                            if (formattedSize.isNotEmpty()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = formattedSize,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.testTag("update_channel_badge")
                            ) {
                                Text(
                                    text = updateState.matchedBuildChannel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                            if (updateState.isPreRelease) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        text = "Pre-release",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = if (updateState.hasDirectApkAsset) {
                                "${updateState.releaseName} is ready to download."
                            } else {
                                "${updateState.releaseName} is published on the release page."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_release_notes_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "What's new",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = updateState.releaseNotes.ifBlank {
                                        "Includes performance improvements, bug fixes, and playback polish."
                                    }.take(800),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = "Updates are verified before Android installs them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    is AppUpdateState.Downloading -> {
                        Text(
                            text = "Downloading v${updateState.update.latestVersion} (${updateState.update.matchedBuildChannel})...",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (updateState.totalBytes > 0L) {
                            val progress = (updateState.bytesDownloaded.toFloat() / updateState.totalBytes.toFloat())
                                .coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_download_progress")
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_download_progress")
                            )
                        }
                        val dlText = AppUpdateChecker.formatByteSize(updateState.bytesDownloaded).ifEmpty { "0.0 MB" }
                        val totalText = AppUpdateChecker.formatByteSize(updateState.totalBytes)
                        val pctText = if (updateState.totalBytes > 0L) {
                            val pct = ((updateState.bytesDownloaded * 100L) / updateState.totalBytes)
                                .toInt()
                                .coerceIn(0, 100)
                            " • $pct%"
                        } else {
                            ""
                        }
                        Text(
                            text = if (totalText.isNotEmpty()) "$dlText / $totalText$pctText" else dlText,
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "The downloaded APK will be verified before Android opens the installer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    is AppUpdateState.ReadyToInstall -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Verified APK v${updateState.update.latestVersion}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val sizeLabel = AppUpdateChecker.formatByteSize(updateState.fileSizeBytes)
                                    Text(
                                        text = if (sizeLabel.isNotEmpty()) {
                                            "${updateState.update.matchedBuildChannel} • $sizeLabel"
                                        } else {
                                            updateState.update.matchedBuildChannel
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (needsInstallPermission) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = "Allow \"Install unknown apps\" for To Watch so Android can install this update.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Tap Install Update below if the Android package installer did not appear automatically.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    is AppUpdateState.Error -> {
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Checking for updates...")
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (updateState) {
                is AppUpdateState.UpdateAvailable -> {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (updateState.hasDirectApkAsset) {
                                onStartDownload(updateState)
                            } else {
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updateState.releasePageUrl))
                                    context.startActivity(intent)
                                }.onFailure {
                                    Toast.makeText(context, "No browser found to open release URL", Toast.LENGTH_SHORT).show()
                                }
                                onDismiss()
                            }
                        },
                        interactionSource = primaryInteraction,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .applePressScale(primaryInteraction, pressedScale = 0.96f)
                            .testTag("update_dialog_download_btn")
                    ) {
                        Icon(
                            imageVector = if (updateState.hasDirectApkAsset) {
                                Icons.Default.Download
                            } else {
                                Icons.Default.OpenInBrowser
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (updateState.hasDirectApkAsset) "Download & Install" else "Open Release")
                    }
                }

                is AppUpdateState.Downloading -> {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCancelDownload()
                        },
                        interactionSource = primaryInteraction,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .applePressScale(primaryInteraction, pressedScale = 0.96f)
                            .testTag("update_dialog_cancel_download_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cancel,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cancel")
                    }
                }

                is AppUpdateState.ReadyToInstall -> {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (!ApkUpdateInstaller.canInstallPackages(context)) {
                                pendingApkInstallPath = updateState.apkFilePath
                                needsInstallPermission = true
                                runCatching {
                                    unknownSourcesLauncher.launch(
                                        ApkUpdateInstaller.createUnknownSourcesSettingsIntent(context)
                                    )
                                }.onFailure {
                                    Toast.makeText(context, "Open Settings to allow app installs", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                needsInstallPermission = false
                                ApkUpdateInstaller.launchApkInstaller(context, File(updateState.apkFilePath))
                                    .onFailure {
                                        Toast.makeText(context, "Unable to launch package installer", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        },
                        interactionSource = primaryInteraction,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .applePressScale(primaryInteraction, pressedScale = 0.96f)
                            .testTag("update_dialog_install_btn")
                    ) {
                        Icon(
                            imageVector = if (needsInstallPermission) {
                                Icons.Default.Security
                            } else {
                                Icons.Default.InstallMobile
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (needsInstallPermission) "Allow App Installs" else "Install Update")
                    }
                }

                is AppUpdateState.NoReleases,
                is AppUpdateState.Error -> {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRetry()
                        },
                        interactionSource = primaryInteraction,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .applePressScale(primaryInteraction, pressedScale = 0.96f)
                            .testTag("update_dialog_retry_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (updateState is AppUpdateState.NoReleases) "Check Again" else "Retry")
                    }
                }

                else -> {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        },
                        interactionSource = primaryInteraction,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .applePressScale(primaryInteraction, pressedScale = 0.96f)
                            .testTag("update_dialog_close_btn")
                    ) {
                        Text(stringResource(R.string.close))
                    }
                }
            }
        },
        dismissButton = {
            if (updateState is AppUpdateState.UpdateAvailable ||
                updateState is AppUpdateState.Error ||
                updateState is AppUpdateState.NoReleases ||
                updateState is AppUpdateState.ReadyToInstall ||
                updateState is AppUpdateState.Downloading
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .testTag("update_dialog_close_btn")
                ) {
                    Text(
                        if (updateState is AppUpdateState.Downloading) "Hide"
                        else stringResource(R.string.close)
                    )
                }
            }
        }
    )
}
