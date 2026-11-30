package com.luna.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.ui.components.GlassPill
import com.luna.android.ui.components.LiveControlBar
import com.luna.android.ui.components.LocalHazeState
import com.luna.android.ui.components.LocalOverlayInsets
import dev.chrisbanes.haze.haze
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.components.LunaEmptyState
import com.luna.android.ui.components.LunaProgressBar
import com.luna.android.ui.components.LunaStatusPill
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.LunaUiState
import com.luna.android.ui.model.MediaCategory
import com.luna.android.ui.model.QueueFilter
import com.luna.android.ui.model.externalProgressLabel
import com.luna.android.ui.model.formatBytes
import com.luna.android.ui.model.formatSpeedMb
import com.luna.android.ui.theme.LunaIcons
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

    val overlayBottom = LocalOverlayInsets.current.calculateBottomPadding()

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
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
                style = LunaTypography.Meta.copy(fontFeatureSettings = "tnum"),
                color = colors.muted,
            )
        }

        GlassPill(modifier = Modifier.fillMaxWidth().selectableGroup()) {
            QueueFilter.entries.forEach { filter ->
                val selected = uiState.selectedFilter == filter
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .then(if (selected) Modifier.background(colors.accent) else Modifier)
                        .selectable(selected = selected, role = Role.Tab) { onSelectFilter(filter) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = filter.label,
                        style = LunaTypography.Chip,
                        color = if (selected) colors.onAccent else colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Download List
        if (uiState.filteredItems.isEmpty()) {
            Box(modifier = Modifier.weight(1f).padding(bottom = overlayBottom + 88.dp)) {
                LunaEmptyState(
                    text = "No downloads yet. Paste a link to start.",
                    ctaLabel = "Paste link",
                    onCta = onOpenAddUrl,
                )
            }
        } else LazyColumn(
            // The list is this screen's blur source (LunaApp leaves the Live tab unmarked because the control
            // bar is a child of this screen and a blur child cannot sit inside its own source).
            modifier = Modifier.weight(1f).clipToBounds().then(
                LocalHazeState.current?.let { Modifier.haze(it) } ?: Modifier,
            ),
            contentPadding = PaddingValues(bottom = overlayBottom + 88.dp + 12.dp),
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

    }

        // Floating control bar over the list
        LiveControlBar(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = overlayBottom),
            totalSpeedBytesPerSec = uiState.totalSpeedBytesPerSec,
            activeCount = uiState.activeCount,
            totalSegments = uiState.totalSegments,
            speedLimitEnabled = uiState.speedLimitEnabled,
            speedLimitLabel = uiState.speedLimitLabel,
            onToggleSpeedLimit = onToggleSpeedLimit,
            onTogglePauseAll = onTogglePauseAll,
            onAddUrl = onOpenAddUrl,
            pausedCount = uiState.pausedCount,
        )
    }
}

@Composable
private fun DownloadRowCard(
    item: DownloadItem,
    onActionClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    val statusColor = when (item.status) {
        DownloadStatus.DOWNLOADING -> colors.accent
        DownloadStatus.PAUSED -> colors.warn
        DownloadStatus.COMPLETED -> colors.ok
        DownloadStatus.FAILED -> colors.err
    }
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
        item.category == MediaCategory.PHOTO -> LunaIcons.Image
        item.category == MediaCategory.ARCHIVE -> LunaIcons.Archive
        else -> LunaIcons.Description
    }

    LunaCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.tile),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = typeIcon,
                    contentDescription = null,
                    tint = typeTint,
                    modifier = Modifier.size(22.dp),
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
                        DownloadStatus.DOWNLOADING -> if (item.isExternal) {
                            item.externalProgressLabel()
                        } else {
                            "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)} · ${formatSpeedMb(item.speedBytesPerSec)} MB/s · ${item.etaLabel} · ${item.segments} segments"
                        }
                        DownloadStatus.PAUSED ->
                            "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)}"
                        DownloadStatus.COMPLETED ->
                            "${formatBytes(item.totalBytes)} · ${item.savedFolder}"
                        DownloadStatus.FAILED ->
                            "Failed · ${item.etaLabel.ifBlank { item.sourceLabel }}"
                    }
                    Text(
                        text = subtitle,
                        style = LunaTypography.Meta.copy(fontFeatureSettings = "tnum"),
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    LunaStatusPill(status = item.status)
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(LunaShapes.Inner)
                    .background(colors.tile)
                    .border(1.dp, colors.line, LunaShapes.Inner)
                    .clickable(role = Role.Button, onClick = onActionClick),
                contentAlignment = Alignment.Center,
            ) {
                val actionIcon = when (item.status) {
                    DownloadStatus.DOWNLOADING -> if (item.isExternal) Icons.Rounded.Close else LunaIcons.Pause
                    DownloadStatus.COMPLETED -> LunaIcons.OpenInNew
                    else -> Icons.Rounded.PlayArrow
                }
                val actionTint = if (item.status == DownloadStatus.PAUSED) colors.accent else colors.text
                Icon(
                    imageVector = actionIcon,
                    contentDescription = when (item.status) {
                        DownloadStatus.DOWNLOADING -> if (item.isExternal) "Cancel" else "Pause"
                        DownloadStatus.COMPLETED -> "Open"
                        DownloadStatus.FAILED -> "Retry"
                        DownloadStatus.PAUSED -> "Resume"
                    },
                    tint = actionTint,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        LunaProgressBar(
            progress = item.progress,
            height = 6.dp,
            startColor = statusColor,
            endColor = statusColor,
        )
    }
}
