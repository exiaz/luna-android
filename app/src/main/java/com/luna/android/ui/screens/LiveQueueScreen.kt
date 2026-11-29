package com.luna.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.ui.components.LiveControlBar
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.components.LunaProgressBar
import com.luna.android.ui.components.LunaStatusPill
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.LunaUiState
import com.luna.android.ui.model.MediaCategory
import com.luna.android.ui.model.QueueFilter
import com.luna.android.ui.model.formatBytes
import com.luna.android.ui.model.formatSpeedMb
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun LiveQueueScreen(
    uiState: LunaUiState,
    onSelectFilter: (QueueFilter) -> Unit,
    onToggleItemPause: (String) -> Unit,
    onToggleSpeedLimit: () -> Unit,
    onTogglePauseAll: () -> Unit,
    onOpenAddUrl: () -> Unit,
    onOpenCompletedItem: (DownloadItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Page Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = buildAnnotatedString {
                    append("Live ")
                    withStyle(SpanStyle(color = colors.accent)) {
                        append("queue")
                    }
                },
                style = LunaTypography.PageTitle,
                color = colors.text,
            )
            Text(
                text = "${uiState.activeCount} active · ${uiState.pausedCount} paused",
                style = LunaTypography.Meta,
                color = colors.muted,
            )
        }

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QueueFilter.entries.forEach { filter ->
                val selected = uiState.selectedFilter == filter
                val bgModifier = if (selected) {
                    Modifier.background(
                        Brush.horizontalGradient(listOf(Color(0xFF6E527A), Color(0xFF28212C))),
                    )
                } else {
                    Modifier.background(colors.card)
                }
                Box(
                    modifier = Modifier
                        .clip(LunaShapes.Control)
                        .then(bgModifier)
                        .border(
                            1.dp,
                            if (selected) Color(0x2EFFFFFF) else colors.line,
                            LunaShapes.Control,
                        )
                        .clickable { onSelectFilter(filter) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = filter.label,
                        style = LunaTypography.Chip,
                        color = if (selected) Color.White else colors.muted,
                    )
                }
            }
        }

        // Download List
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(
                items = uiState.filteredItems,
                key = { it.id },
            ) { item ->
                DownloadRowCard(
                    item = item,
                    onActionClick = {
                        if (item.status == DownloadStatus.COMPLETED) {
                            onOpenCompletedItem(item)
                        } else {
                            onToggleItemPause(item.id)
                        }
                    },
                )
            }
        }

        // Docked Responsive Control Bar
        LiveControlBar(
            totalSpeedBytesPerSec = uiState.totalSpeedBytesPerSec,
            activeCount = uiState.activeCount,
            totalSegments = uiState.totalSegments,
            speedLimitEnabled = uiState.speedLimitEnabled,
            speedLimitLabel = uiState.speedLimitLabel,
            onToggleSpeedLimit = onToggleSpeedLimit,
            onTogglePauseAll = onTogglePauseAll,
            onAddUrl = onOpenAddUrl,
        )
    }
}

@Composable
private fun DownloadRowCard(
    item: DownloadItem,
    onActionClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    val typeTint = when {
        item.status == DownloadStatus.COMPLETED -> colors.ok
        item.status == DownloadStatus.PAUSED -> colors.warn
        item.category == MediaCategory.PHOTO -> colors.photo
        item.category == MediaCategory.ARCHIVE -> colors.warn
        else -> colors.accent
    }

    val typeIcon = when {
        item.status == DownloadStatus.COMPLETED -> Icons.Rounded.Check
        item.category == MediaCategory.VIDEO -> Icons.Rounded.PlayArrow
        item.category == MediaCategory.PHOTO -> Icons.Rounded.Image
        item.category == MediaCategory.ARCHIVE -> Icons.Rounded.Archive
        else -> Icons.Rounded.Description
    }

    LunaCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(LunaShapes.Inner)
                    .background(colors.tile),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = typeIcon,
                    contentDescription = null,
                    tint = typeTint,
                    modifier = Modifier.size(16.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val subtitle = when (item.status) {
                        DownloadStatus.DOWNLOADING ->
                            "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)} · ${formatSpeedMb(item.speedBytesPerSec)} MB/s · ${item.etaLabel} · ${item.segments} segs"
                        DownloadStatus.PAUSED ->
                            "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)}"
                        DownloadStatus.COMPLETED ->
                            "${formatBytes(item.totalBytes)} · ${item.savedFolder}"
                        DownloadStatus.FAILED ->
                            "Failed · ${item.sourceLabel}"
                    }
                    Text(
                        text = subtitle,
                        style = LunaTypography.Meta,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.status != DownloadStatus.DOWNLOADING) {
                        LunaStatusPill(status = item.status)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(LunaShapes.Inner)
                    .background(colors.tile)
                    .border(1.dp, colors.line, LunaShapes.Inner)
                    .clickable(onClick = onActionClick),
                contentAlignment = Alignment.Center,
            ) {
                val actionIcon = when (item.status) {
                    DownloadStatus.DOWNLOADING -> Icons.Rounded.Pause
        DownloadStatus.COMPLETED -> Icons.AutoMirrored.Rounded.OpenInNew
                    else -> Icons.Rounded.PlayArrow
                }
                val actionTint = if (item.status == DownloadStatus.PAUSED) colors.accent else colors.text
                Icon(
                    imageVector = actionIcon,
                    contentDescription = "Toggle download",
                    tint = actionTint,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        if (item.status != DownloadStatus.COMPLETED) {
            Spacer(Modifier.height(8.dp))
            val barColor = when {
                item.status == DownloadStatus.PAUSED -> colors.warn.copy(alpha = 0.65f)
                item.category == MediaCategory.PHOTO -> colors.photo
                else -> colors.accent
            }
            val barStart = when {
                item.status == DownloadStatus.PAUSED -> colors.warn.copy(alpha = 0.65f)
                item.category == MediaCategory.PHOTO -> Color(0xFF6EA8E8)
                else -> colors.accent2
            }
            LunaProgressBar(
                progress = item.progress,
                startColor = barStart,
                endColor = barColor,
            )
        }
    }
}
