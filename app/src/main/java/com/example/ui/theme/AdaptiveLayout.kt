package com.example.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class AppWidthClass {
    COMPACT,  // < 600.dp (Phones portrait)
    MEDIUM,   // 600.dp .. 839.dp (Foldables, small tablets, phones landscape)
    EXPANDED  // >= 840.dp (Tablets, desktop/freeform)
}

data class AdaptiveMetrics(
    val widthClass: AppWidthClass,
    val isLandscape: Boolean,
    val isShortHeight: Boolean,
    val isNarrowPhone: Boolean,
    val gridColumns: Int,
    val listColumns: Int,
    val folderColumns: Int,
    val toolColumns: Int,
    val contentMaxWidth: Dp,
    val horizontalPadding: Dp,
    val carouselCardWidth: Dp
) {
    val useNavigationRail: Boolean
        get() = widthClass != AppWidthClass.COMPACT || isLandscape
}

fun computeAdaptiveMetrics(maxWidth: Dp, maxHeight: Dp): AdaptiveMetrics {
    val widthClass = when {
        maxWidth >= 840.dp -> AppWidthClass.EXPANDED
        maxWidth >= 600.dp -> AppWidthClass.MEDIUM
        else -> AppWidthClass.COMPACT
    }
    val isLandscape = maxWidth > maxHeight
    val isShortHeight = maxHeight < 520.dp
    val isNarrowPhone = maxWidth < 380.dp

    return when (widthClass) {
        AppWidthClass.EXPANDED -> AdaptiveMetrics(
            widthClass = widthClass,
            isLandscape = isLandscape,
            isShortHeight = isShortHeight,
            isNarrowPhone = false,
            gridColumns = if (maxWidth >= 1100.dp) 5 else 4,
            listColumns = 2,
            folderColumns = 3,
            toolColumns = 4,
            contentMaxWidth = 1140.dp,
            horizontalPadding = 24.dp,
            carouselCardWidth = 232.dp
        )
        AppWidthClass.MEDIUM -> AdaptiveMetrics(
            widthClass = widthClass,
            isLandscape = isLandscape,
            isShortHeight = isShortHeight,
            isNarrowPhone = false,
            gridColumns = 3,
            listColumns = 2,
            folderColumns = 2,
            toolColumns = 4,
            contentMaxWidth = 860.dp,
            horizontalPadding = 20.dp,
            carouselCardWidth = 216.dp
        )
        AppWidthClass.COMPACT -> AdaptiveMetrics(
            widthClass = widthClass,
            isLandscape = isLandscape,
            isShortHeight = isShortHeight,
            isNarrowPhone = isNarrowPhone,
            gridColumns = when {
                isLandscape -> 3
                maxWidth < 310.dp -> 1
                else -> 2
            },
            listColumns = if (isLandscape) 2 else 1,
            folderColumns = if (isLandscape) 2 else 1,
            toolColumns = if (isLandscape) 4 else 2,
            contentMaxWidth = Dp.Unspecified,
            horizontalPadding = 16.dp,
            carouselCardWidth = if (isLandscape) 208.dp else (maxWidth * 0.56f).coerceIn(184.dp, 232.dp)
        )
    }
}

@Composable
fun AdaptiveContainer(
    modifier: Modifier = Modifier,
    content: @Composable (AdaptiveMetrics) -> Unit
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val metrics = remember(maxWidth, maxHeight) {
            computeAdaptiveMetrics(maxWidth, maxHeight)
        }
        content(metrics)
    }
}

@Composable
fun CenteredResponsiveWrapper(
    maxWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        val innerModifier = if (maxWidth != Dp.Unspecified) {
            Modifier.fillMaxWidth().widthIn(max = maxWidth)
        } else {
            Modifier.fillMaxWidth()
        }
        Box(modifier = innerModifier) {
            content()
        }
    }
}
