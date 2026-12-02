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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.ui.components.LiveControlBar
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
import kotlin.math.roundToInt

private val RowShape = RoundedCornerShape(16.dp)
private val ThumbShape = RoundedCornerShape(12.dp)

private const val COMPLETED_HEADER_KEY = "completed-header"

@Composable
fun LiveQueueScreen(
    uiState: LunaUiState,
    onSelectFilter: (QueueFilter) -> Unit,
    // Also the Retry action for failed rows: LunaApp resumes PAUSED and FAILED items.
    onToggleItemPause: (String) -> Unit,
    onToggleSpeedLimit: () -> Unit,
    onTogglePauseAll: () -> Unit,
    onOpenAddUrl: () -> Unit,
    onOpenCompletedItem: (DownloadItem) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val filtered = uiState.filteredItems
    // Live work first, finished items grouped below under their own header.
    val live = remember(filtered) { filtered.filter { it.status != DownloadStatus.COMPLETED } }
    val done = remember(filtered) { filtered.filter { it.status == DownloadStatus.COMPLETED } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = buildAnnotatedString {
                    append("Live ")
                    withStyle(SpanStyle(color = colors.accent)) { append("queue") }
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

        // 36dp chips, each inside a 48dp touch target.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            QueueFilter.entries.forEach { filter ->
                FilterChipItem(
                    label = filter.label,
                    selected = uiState.selectedFilter == filter,
                    onClick = { onSelectFilter(filter) },
                )
            }
        }

        LiveControlBar(
            modifier = Modifier.padding(bottom = 8.dp),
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

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f)) {
                LunaEmptyState(
                    text = "No downloads yet. Paste a link to start.",
                    ctaLabel = "Paste link",
                    onCta = onOpenAddUrl,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = live, key = { it.id }, contentType = { "row" }) { item ->
                    DownloadRow(item, onToggleItemPause, onOpenCompletedItem)
                }
                if (done.isNotEmpty()) {
                    item(key = COMPLETED_HEADER_KEY, contentType = "header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 2.dp, top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "COMPLETED · ${done.size}",
                                style = LunaTypography.Meta.copy(letterSpacing = 0.4.sp),
                                color = colors.faint,
                            )
                            // Removes the list entries only; saved files stay on the device.
                            Box(
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .clickable(role = Role.Button, onClick = onClearCompleted)
                                    .semantics { contentDescription = "Clear completed history" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Clear",
                                    style = LunaTypography.Chip.copy(fontSize = 13.sp),
                                    color = colors.accent,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                    items(items = done, key = { it.id }, contentType = { "row" }) { item ->
                        DownloadRow(item, onToggleItemPause, onOpenCompletedItem)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(36.dp)
                .clip(LunaShapes.Control)
                .background(if (selected) colors.accent else colors.card)
                .then(if (selected) Modifier else Modifier.border(1.dp, colors.line, LunaShapes.Control))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = LunaTypography.Chip.copy(
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) colors.onAccent else colors.muted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadItem,
    onToggleItemPause: (String) -> Unit,
    onOpenCompletedItem: (DownloadItem) -> Unit,
) {
    val colors = LunaTheme.colors
    val status = item.status
    val failed = status == DownloadStatus.FAILED
    val completed = status == DownloadStatus.COMPLETED
    val showProgress = status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PAUSED

    val typeTint = when {
        failed -> colors.err
        completed -> colors.ok
        status == DownloadStatus.PAUSED -> colors.warn
        item.category == MediaCategory.PHOTO -> colors.photo
        item.category == MediaCategory.ARCHIVE -> colors.warn
        else -> colors.accent
    }
    val typeIcon = when {
        failed -> Icons.Rounded.Close
        completed -> Icons.Rounded.Check
        item.category == MediaCategory.VIDEO -> Icons.Rounded.PlayArrow
        item.category == MediaCategory.PHOTO -> LunaIcons.Image
        item.category == MediaCategory.ARCHIVE -> LunaIcons.Archive
        else -> LunaIcons.Description
    }
    val meta = when (status) {
        DownloadStatus.DOWNLOADING ->
            if (item.isExternal) {
                item.externalProgressLabel()
            } else {
                val eta = if (item.etaLabel == "--:--") "" else " · ${item.etaLabel} left"
                "${(item.progress * 100f).roundToInt()}% · ${formatSpeedMb(item.speedBytesPerSec)} MB/s$eta"
            }
        DownloadStatus.PAUSED ->
            "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)} · Paused"
        DownloadStatus.COMPLETED -> "${formatBytes(item.totalBytes)} · ${item.savedFolder}"
        DownloadStatus.FAILED -> item.etaLabel.ifBlank { item.sourceLabel }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (completed) 56.dp else 64.dp)
            .clip(RowShape)
            .background(colors.card)
            .border(
                1.dp,
                if (failed) colors.err.copy(alpha = 0.3f) else colors.line,
                RowShape,
            )
            .padding(start = 10.dp, top = if (completed) 6.dp else 10.dp, bottom = if (completed) 6.dp else 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(if (completed) 40.dp else 44.dp)
                .clip(ThumbShape)
                .background(colors.tile),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = typeIcon,
                contentDescription = null,
                tint = typeTint,
                modifier = Modifier.size(20.dp),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = LunaTypography.CardTitle,
                color = if (completed) colors.muted else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = meta,
                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                    color = if (failed) colors.err else colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                // Completed rows sit under the "COMPLETED" header, so a "Done" pill per row is noise.
                if (failed) LunaStatusPill(status = status)
            }
            if (showProgress) {
                Spacer(Modifier.height(8.dp))
                LunaProgressBar(
                    progress = item.progress,
                    height = 3.dp,
                    startColor = if (status == DownloadStatus.PAUSED) colors.warn else colors.accent,
                    endColor = if (status == DownloadStatus.PAUSED) colors.warn else colors.accent,
                )
            }
        }

        if (failed) {
            RowActionBox(
                description = "Retry ${item.name}",
                onClick = { onToggleItemPause(item.id) },
            ) {
                Text(
                    text = "Retry",
                    style = LunaTypography.Chip.copy(fontSize = 13.sp),
                    color = colors.err,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        } else {
            val icon = when (status) {
                DownloadStatus.DOWNLOADING -> if (item.isExternal) Icons.Rounded.Close else LunaIcons.Pause
                DownloadStatus.COMPLETED -> LunaIcons.OpenInNew
                else -> Icons.Rounded.PlayArrow
            }
            val description = when (status) {
                DownloadStatus.DOWNLOADING -> if (item.isExternal) "Cancel ${item.name}" else "Pause ${item.name}"
                DownloadStatus.COMPLETED -> "Open ${item.name}"
                else -> "Resume ${item.name}"
            }
            RowActionBox(
                description = description,
                onClick = {
                    if (completed) onOpenCompletedItem(item) else onToggleItemPause(item.id)
                },
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (status == DownloadStatus.PAUSED) colors.accent else colors.text,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** 40dp tile inside a 48dp touch target. */
@Composable
private fun RowActionBox(
    description: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(40.dp)
                .sizeIn(minWidth = 40.dp)
                .clip(LunaShapes.Control)
                .background(colors.tile)
                .border(1.dp, colors.line, LunaShapes.Control),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}
