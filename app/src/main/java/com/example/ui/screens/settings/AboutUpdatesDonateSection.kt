package com.example.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.utils.AppUpdateState
import com.example.utils.LocaleHelper
import kotlinx.coroutines.delay

const val NAGAD_DONATE_NUMBER = "01967154779"

private data class UpcomingGateway(
    val name: String,
    val subtitle: String,
    val icon: ImageVector
)

private val bangladeshUpcomingGateways = listOf(
    UpcomingGateway("bKash", "Personal & Payment wallet", Icons.Default.AccountBalanceWallet),
    UpcomingGateway("Rocket", "DBBL mobile banking", Icons.Default.AccountBalanceWallet),
    UpcomingGateway("Upay & Others", "Additional local wallets", Icons.Default.AccountBalanceWallet)
)

private val internationalUpcomingGateways = listOf(
    UpcomingGateway("PayPal", "Global wallet & cards", Icons.Default.Public),
    UpcomingGateway("Stripe", "Visa, Mastercard & Apple Pay", Icons.Default.CreditCard),
    UpcomingGateway("Binance Pay", "USDT & crypto transfers", Icons.Default.CurrencyBitcoin),
    UpcomingGateway("UPI & More", "Instant regional transfers", Icons.Default.Language)
)

private val ExpressiveCardShape = RoundedCornerShape(24.dp)

internal fun LazyListScope.languageAboutItems(
    appLanguage: String,
    updateRepoSlug: String,
    updateState: AppUpdateState,
    onOpenLanguageDialog: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onConfigureUpdateRepo: () -> Unit
) {
    item(key = "language_section") {
        ExpressiveSectionHeader(
            title = stringResource(R.string.language_region),
            subtitle = "Display language and localization"
        )
        Card(
            shape = ExpressiveCardShape,
            colors = ToWatchGlass.cardColors(),
            border = ToWatchGlass.cardBorder(),
            elevation = ToWatchGlass.cardElevation(),
            modifier = Modifier.fillMaxWidth()
        ) {
            val interaction = remember { MutableInteractionSource() }
            val haptic = LocalHapticFeedback.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 60.dp)
                    .applePressScale(interaction, pressedScale = 0.985f)
                    .clickable(
                        interactionSource = interaction,
                        indication = LocalIndication.current
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenLanguageDialog()
                    }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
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
                        text = "Change",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }

    item(key = "updates_section") {
        UpdatesDistributionSection(
            updateRepoSlug = updateRepoSlug,
            updateState = updateState,
            onCheckForUpdates = onCheckForUpdates,
            onConfigureUpdateRepo = onConfigureUpdateRepo
        )
    }

    item(key = "donate_section") {
        DonateSupportSection()
    }

    item(key = "about_section") {
        AboutAppSection()
    }

    item(key = "privacy_section") {
        PrivacySummarySection()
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
            .padding(horizontal = 4.dp, vertical = 4.dp)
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
    updateRepoSlug: String,
    updateState: AppUpdateState,
    onCheckForUpdates: () -> Unit,
    onConfigureUpdateRepo: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val checkInteraction = remember { MutableInteractionSource() }
    val repoInteraction = remember { MutableInteractionSource() }
    val isChecking = updateState is AppUpdateState.Checking

    val latestLabel = when (updateState) {
        AppUpdateState.Idle -> "Up to date"
        AppUpdateState.Checking -> "Checking..."
        is AppUpdateState.UpToDate -> "Up to date"
        is AppUpdateState.UpdateAvailable -> "v${updateState.latestVersion}"
        is AppUpdateState.Error -> "Check failed"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExpressiveSectionHeader(
            title = "Updates",
            subtitle = "Direct APK distribution"
        )

        Card(
            shape = ExpressiveCardShape,
            colors = ToWatchGlass.cardColors(),
            border = ToWatchGlass.cardBorder(),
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
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = when (updateState) {
                                is AppUpdateState.UpdateAvailable -> MaterialTheme.colorScheme.primary
                                is AppUpdateState.Error -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        0.8.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .applePressScale(repoInteraction, pressedScale = 0.985f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = repoInteraction,
                            indication = LocalIndication.current
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onConfigureUpdateRepo()
                        }
                        .testTag("configure_update_repo_row")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "GitHub release source",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = updateRepoSlug.ifBlank { "Tap to link owner/repo" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = if (updateRepoSlug.isNotBlank()) JetBrainsMonoFontFamily else null,
                                fontWeight = FontWeight.Medium,
                                color = if (updateRepoSlug.isNotBlank()) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit GitHub repository",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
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
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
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
                            imageVector = Icons.Default.SystemUpdateAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Check for updates",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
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
    var copiedRecently by remember { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(2000L)
            copiedRecently = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExpressiveSectionHeader(
            title = "Donate & Support",
            subtitle = "Support independent Android development"
        )

        // Active Nagad Spotlight Card
        Card(
            shape = ExpressiveCardShape,
            colors = ToWatchGlass.cardColors(emphasized = true),
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            ),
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Favorite,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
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
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Number + Copy Action Container
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                    ),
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
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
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

                // Send Money Guide
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "How to support via Nagad",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "1. Open Nagad app and tap Send Money",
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
        border = ToWatchGlass.cardBorder(),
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
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            gateways.forEachIndexed { idx, gateway ->
                if (idx > 0) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = gateway.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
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
                        border = BorderStroke(
                            0.7.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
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
private fun AboutAppSection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExpressiveSectionHeader(
            title = "App",
            subtitle = "Build & playback architecture"
        )

        Card(
            shape = ExpressiveCardShape,
            colors = ToWatchGlass.cardColors(),
            border = ToWatchGlass.cardBorder(),
            elevation = ToWatchGlass.cardElevation(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("about_app_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Offline-first Kotlin & Media3 Video Suite",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )

                ExpressiveKeyValueRow(
                    label = "App",
                    value = "To Watch"
                )
                ExpressiveKeyValueRow(
                    label = "Version",
                    value = "${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})",
                    useMonospace = true
                )
                ExpressiveKeyValueRow(
                    label = "Build channel",
                    value = if (BuildConfig.DEBUG) "Debug" else "Release APK"
                )
                ExpressiveKeyValueRow(
                    label = "Playback stack",
                    value = "Compose • Media3 • Room"
                )
            }
        }
    }
}

@Composable
private fun PrivacySummarySection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExpressiveSectionHeader(
            title = "Privacy",
            subtitle = "What this app does and does not do"
        )

        Card(
            shape = ExpressiveCardShape,
            colors = ToWatchGlass.cardColors(),
            border = ToWatchGlass.cardBorder(),
            elevation = ToWatchGlass.cardElevation(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("privacy_summary_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "No analytics, advertising or tracking SDKs are included.",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "Your media library, watch history, playlists, and Private Vault remain strictly offline on your device. Internet access is only used when you manually check GitHub Releases for app updates.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ExpressiveKeyValueRow(
    label: String,
    value: String,
    useMonospace: Boolean = false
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
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun UpdateStatusResultDialog(
    updateState: AppUpdateState,
    onDismiss: () -> Unit,
    onConfigureRepo: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val primaryInteraction = remember { MutableInteractionSource() }

    val dialogTitle = when (updateState) {
        is AppUpdateState.UpToDate -> "You're up to date"
        is AppUpdateState.UpdateAvailable -> "Update available (v${updateState.latestVersion})"
        is AppUpdateState.Error -> "Unable to check updates"
        else -> "Checking for updates"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = dialogTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("update_result_dialog_title")
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (updateState) {
                    is AppUpdateState.UpToDate -> {
                        Text(
                            text = "This build is the newest published version.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!updateState.repoConfigured) {
                            Text(
                                text = "Link a GitHub repository (owner/repo) in GitHub release source to pull live APK releases.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    is AppUpdateState.UpdateAvailable -> {
                        Text(
                            text = "${updateState.releaseName} is ready to download.",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (updateState.releaseNotes.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = updateState.releaseNotes.take(420),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        Text(
                            text = "Updates are verified before Android installs them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                            Text("Contacting GitHub Releases...")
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
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updateState.apkDownloadUrl))
                                context.startActivity(intent)
                            }.onFailure {
                                Toast.makeText(context, "No browser found to open update URL", Toast.LENGTH_SHORT).show()
                            }
                            onDismiss()
                        },
                        interactionSource = primaryInteraction,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .applePressScale(primaryInteraction, pressedScale = 0.96f)
                            .testTag("update_dialog_download_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download APK")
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
                            .defaultMinSize(minHeight = 48.dp)
                            .applePressScale(primaryInteraction, pressedScale = 0.96f)
                            .testTag("update_dialog_close_btn")
                    ) {
                        Text(stringResource(R.string.close))
                    }
                }
            }
        },
        dismissButton = {
            when {
                updateState is AppUpdateState.UpdateAvailable -> {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(stringResource(R.string.close))
                    }
                }
                (updateState is AppUpdateState.UpToDate && !updateState.repoConfigured) ||
                    (updateState is AppUpdateState.Error && updateState.needsRepoConfig) -> {
                    TextButton(
                        onClick = {
                            onDismiss()
                            onConfigureRepo()
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Set Source")
                    }
                }
            }
        }
    )
}

@Composable
internal fun UpdateRepoConfigDialog(
    currentSlug: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Boolean
) {
    var input by remember(currentSlug) { mutableStateOf(currentSlug) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = "GitHub Release Source",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter your GitHub repository (owner/repo) or URL so To Watch can check the latest APK release tag.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        errorMessage = null
                    },
                    label = { Text("Repository (owner/repo)") },
                    placeholder = { Text("username/ToWatch-Video-Player") },
                    singleLine = true,
                    shape = ToWatchGlass.InputShape,
                    colors = ToWatchGlass.textFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_repo_input")
                )
                errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (onSave(input)) {
                        onDismiss()
                    } else {
                        errorMessage = "Enter a valid GitHub slug like owner/repo"
                    }
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("save_update_repo_btn")
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
