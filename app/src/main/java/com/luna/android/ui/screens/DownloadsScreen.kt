package com.luna.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.saveable.rememberSaveable
import com.luna.android.ui.components.BatteryHintBanner
import com.luna.android.ui.components.LocalMediaThumbnail
import com.luna.android.ui.components.rememberIgnoringBatteryOptimizations
import com.luna.android.ui.components.rememberMediaDetails
import com.luna.android.ui.components.SelectionActionBar
import com.luna.android.ui.components.ViewModeToggle
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.R
import com.luna.android.appearance.AppIcon
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.components.LunaEmptyState
import com.luna.android.ui.components.LunaProgressBar
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.LunaUiState
import com.luna.android.ui.model.QueueFilter
import com.luna.android.ui.model.formatBytes
import com.luna.android.ui.model.formatSpeedMb
import com.luna.android.ui.theme.LunaIcons
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadsScreen(
    uiState: LunaUiState,
    currentIcon: AppIcon,
    customLogo: ImageBitmap?,
    selectedDetailId: String?,
    onSelectDetail: (String?) -> Unit,
    onSelectFilter: (QueueFilter) -> Unit,
    onToggleItemPause: (String) -> Unit,
    onRemoveItem: (String) -> Unit,
    onShareItems: (List<DownloadItem>) -> Unit = {},
    onDeleteItems: (List<DownloadItem>, Boolean) -> Unit = { items, _ -> items.forEach { onRemoveItem(it.id) } },
    onOpenAddUrl: () -> Unit,
    onOpenCompletedItem: (DownloadItem) -> Unit,
    modifier: Modifier = Modifier,
    onPauseAll: () -> Unit = {},
    onResumeAll: () -> Unit = {},
    onRetryAllFailed: () -> Unit = {},
    showBatteryHint: Boolean = false,
    onDismissBatteryHint: () -> Unit = {},
    onSelectionModeChanged: (Boolean) -> Unit = {},
) {
    val detailItem = selectedDetailId?.let { id -> uiState.items.firstOrNull { it.id == id } }
    if (detailItem != null) {
        TransferDetailView(
            item = detailItem,
            totalItems = uiState.items.size,
            queuedCount = uiState.queuedCount,
            onBack = { onSelectDetail(null) },
            onTogglePause = { onToggleItemPause(detailItem.id) },
            onOpenFile = { onOpenCompletedItem(detailItem) },
            onRemove = {
                onRemoveItem(detailItem.id)
                onSelectDetail(null)
            },
            modifier = modifier,
        )
        return
    }

    val colors = LunaTheme.colors
    var isGridView by rememberSaveable { mutableStateOf(true) }
    var selectMode by rememberSaveable { mutableStateOf(false) }
    val selectedMap = remember { mutableStateMapOf<String, Boolean>() }
    val haptics = LocalHapticFeedback.current
    androidx.compose.runtime.LaunchedEffect(selectMode) {
        onSelectionModeChanged(selectMode)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onSelectionModeChanged(false) }
    }
    BackHandler(enabled = selectMode) {
        selectMode = false
        selectedMap.clear()
    }
    val displayFilters = remember { listOf(QueueFilter.ALL, QueueFilter.ACTIVE, QueueFilter.MUSIC, QueueFilter.DONE) }
    val activeFilter = if (uiState.selectedFilter in displayFilters) uiState.selectedFilter else QueueFilter.ALL
    val activeFilterIndex = displayFilters.indexOf(activeFilter)
    val filterLabels = listOf(
        stringResource(R.string.filter_all),
        stringResource(R.string.filter_active),
        stringResource(R.string.filter_music),
        stringResource(R.string.filter_done),
    )
    val filteredItems = remember(uiState.items, activeFilter) {
        if (activeFilter == QueueFilter.ALL) uiState.items else uiState.filteredItems
    }
    val selectedItems = filteredItems.filter { selectedMap[it.id] == true }
    val hasRunning = uiState.activeCount + uiState.queuedCount > 0
    val canPauseAll = uiState.canPauseAny
    val ignoringBatteryOptimizations = rememberIgnoringBatteryOptimizations()

    Column(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        item(span = { GridItemSpan(2) }) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LunaHeaderOrb(currentIcon = currentIcon, customLogo = customLogo)
                        Column {
                            Text(
                                text = stringResource(R.string.downloads_subtitle),
                                style = LunaTypography.Meta,
                                color = colors.muted,
                            )
                            Text(
                                text = "Luna",
                                style = LunaTypography.CardTitle.copy(fontSize = 18.sp),
                                color = colors.text,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ViewModeToggle(
                            isGrid = isGridView,
                            onChange = { isGridView = it },
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x18FFFFFF))
                                .border(1.dp, colors.line, CircleShape)
                                .clickable(role = Role.Button, onClick = onOpenAddUrl),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.action_add_link),
                                tint = colors.text,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.downloads_title),
                    style = LunaTypography.PageTitle.copy(
                        fontSize = 28.sp,
                        lineHeight = 31.sp,
                        letterSpacing = (-0.8).sp,
                    ),
                    color = colors.text,
                )

                SegmentedFilterPill(
                    options = filterLabels,
                    selectedIndex = activeFilterIndex,
                    onSelect = { idx -> onSelectFilter(displayFilters[idx]) },
                )
                if (showBatteryHint && hasRunning && !ignoringBatteryOptimizations) {
                    BatteryHintBanner(onDismiss = onDismissBatteryHint)
                }
                if (!selectMode && (canPauseAll || uiState.pausedCount > 0 || uiState.failedCount > 0)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canPauseAll) {
                            QueueActionPill(label = stringResource(R.string.action_pause_all), onClick = onPauseAll)
                        } else if (uiState.pausedCount > 0) {
                            QueueActionPill(label = stringResource(R.string.action_resume_all), onClick = onResumeAll)
                        }
                        if (uiState.failedCount > 0) {
                            QueueActionPill(
                                label = stringResource(R.string.action_retry_failed, uiState.failedCount),
                                onClick = onRetryAllFailed,
                                isAccent = true,
                            )
                        }
                    }
                }
            }
        }

        if (filteredItems.isEmpty()) {
            item(span = { GridItemSpan(2) }) {
                LunaEmptyState(
                    text = stringResource(R.string.downloads_empty_filter, filterLabels[activeFilterIndex]),
                    ctaLabel = stringResource(R.string.action_add_link),
                    onCta = onOpenAddUrl,
                )
            }
        } else if (isGridView) {
            items(filteredItems, key = { it.id }) { item ->
                val isPicked = selectedMap[item.id] == true
                DownloadGridCard(
                    item = item,
                    selectMode = selectMode,
                    isSelected = isPicked,
                    onClick = {
                        if (selectMode) selectedMap[item.id] = !isPicked
                        else onSelectDetail(item.id)
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        selectMode = true
                        selectedMap[item.id] = true
                    },
                )
            }
        } else {
            items(filteredItems, key = { it.id }, span = { GridItemSpan(2) }) { item ->
                val isPicked = selectedMap[item.id] == true
                DownloadListRow(
                    item = item,
                    selectMode = selectMode,
                    isSelected = isPicked,
                    onClick = {
                        if (selectMode) selectedMap[item.id] = !isPicked
                        else onSelectDetail(item.id)
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        selectMode = true
                        selectedMap[item.id] = true
                    },
                    onTogglePause = { onToggleItemPause(item.id) },
                )
            }
        }
    }

    if (selectMode) {
        val allSelected = filteredItems.isNotEmpty() && selectedItems.size == filteredItems.size
        SelectionActionBar(
            selectedCount = selectedItems.size,
            allSelected = allSelected,
            onExit = {
                selectMode = false
                selectedMap.clear()
            },
            onToggleSelectAll = {
                if (allSelected) selectedMap.clear()
                else filteredItems.forEach { selectedMap[it.id] = true }
            },
            onShare = {
                if (selectedItems.isNotEmpty()) {
                    onShareItems(selectedItems)
                    selectMode = false
                    selectedMap.clear()
                }
            },
            onDelete = {
                if (selectedItems.isNotEmpty()) {
                    onDeleteItems(selectedItems, true)
                    selectMode = false
                    selectedMap.clear()
                }
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}
}

@Composable
private fun LunaHeaderOrb(
    currentIcon: AppIcon,
    customLogo: ImageBitmap?,
) {
    val colors = LunaTheme.colors
    val iconTint = when (currentIcon) {
        AppIcon.LILAC -> Color(0xFFEADCFF)
        AppIcon.MONO -> Color.White
        AppIcon.GLOW -> Color(0xFFD2FF9B)
    }
    Box(
        modifier = Modifier
            .size(44.dp)
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFFC5D3BE), Color(0xFF7F93A3), Color(0xFF434665)),
                ),
            )
            .border(1.dp, colors.line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (customLogo != null) {
            Image(
                bitmap = customLogo,
                contentDescription = stringResource(R.string.custom_logo_desc),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = LunaIcons.DarkMode,
                contentDescription = "Luna",
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}



@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadGridCard(
    item: DownloadItem,
    selectMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    val isActive = item.status == DownloadStatus.DOWNLOADING
    val pct = (item.progress * 100f).roundToInt().coerceIn(0, 100)
    val extLabel = item.name.substringAfterLast('.', "").uppercase().takeIf { it.length in 2..4 }
        ?: item.category.name
    val bgBrush = if (isActive) {
        Brush.linearGradient(listOf(colors.cobaltStart, colors.cobaltEnd))
    } else {
        Brush.linearGradient(listOf(Color(0x1FFFFFFF), Color(0x0DFFFFFF)))
    }
    val statusText = when (item.status) {
        DownloadStatus.DOWNLOADING -> "$pct%"
        DownloadStatus.QUEUED -> stringResource(R.string.status_queued)
        DownloadStatus.PAUSED -> "${stringResource(R.string.status_paused)} · $pct%"
        DownloadStatus.COMPLETED ->
            listOfNotNull(stringResource(R.string.status_done), rememberMediaDetails(item)).joinToString(" · ")
        DownloadStatus.FAILED -> stringResource(R.string.status_failed)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 148.dp)
            .clip(LunaShapes.Card)
            .background(bgBrush)
            .border(
                if (selectMode && isSelected) 2.dp else 1.dp,
                when {
                    selectMode && isSelected -> colors.accent
                    isActive -> Color(0x38FFFFFF)
                    else -> colors.line
                },
                LunaShapes.Card,
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (!isActive) {
            LocalMediaThumbnail(
                item = item,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x380E0F13), Color(0xAA0E0F13), Color(0xEB0C0D11)),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 148.dp)
                .padding(13.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(LunaShapes.Chip)
                        .background(Color(0x55000000))
                        .border(1.dp, Color(0x60FFFFFF), LunaShapes.Chip)
                        .padding(horizontal = 9.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = extLabel,
                        style = LunaTypography.Chip,
                        color = colors.text,
                    )
                }
                if (selectMode) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) colors.accent else Color(0x88000000))
                            .border(1.5.dp, if (isSelected) colors.accent else Color(0xB3FFFFFF), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.state_selected),
                                tint = colors.onAccent,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0x45000000))
                            .border(1.dp, Color(0x48FFFFFF), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("↗", fontSize = 13.sp, color = colors.text)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = item.name,
                    style = LunaTypography.CardTitle.copy(fontSize = 14.sp, lineHeight = 18.sp),
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = statusText,
                    style = if (isActive) {
                        LunaTypography.HeroSpeed.copy(fontSize = 22.sp, lineHeight = 26.sp)
                    } else {
                        LunaTypography.Meta
                    },
                    color = when {
                        isActive -> colors.text
                        item.status == DownloadStatus.FAILED -> colors.err
                        item.status == DownloadStatus.COMPLETED -> colors.ok
                        item.status == DownloadStatus.PAUSED -> colors.warn
                        else -> colors.muted
                    },
                )
                if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.PAUSED) {
                    Spacer(Modifier.height(2.dp))
                    LunaProgressBar(progress = item.progress, height = 4.dp)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadListRow(
    item: DownloadItem,
    selectMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePause: () -> Unit,
) {
    val colors = LunaTheme.colors
    val isActive = item.status == DownloadStatus.DOWNLOADING
    val isPaused = item.status == DownloadStatus.PAUSED
    val pct = (item.progress * 100f).roundToInt().coerceIn(0, 100)
    val extLabel = item.name.substringAfterLast('.', "").uppercase().takeIf { it.length in 2..4 }
        ?: item.category.name
    val bgBrush = if (isActive) {
        Brush.linearGradient(listOf(colors.cobaltStart, colors.cobaltEnd))
    } else {
        Brush.linearGradient(listOf(Color(0x1CFFFFFF), Color(0x0CFFFFFF)))
    }
    val subText = when (item.status) {
        DownloadStatus.QUEUED -> "$extLabel · ${stringResource(R.string.status_queued)}"
        DownloadStatus.DOWNLOADING -> "$extLabel · $pct% · ${formatSpeedMb(item.speedBytesPerSec)} MB/s"
        DownloadStatus.PAUSED -> "$extLabel · ${stringResource(R.string.status_paused)} · $pct%"
        DownloadStatus.COMPLETED -> {
            val details = rememberMediaDetails(item)
            // Audio details name the codec, so "FLAC" would show twice.
            val label = extLabel.takeUnless { it in details.orEmpty().split(" · ") }
            listOfNotNull(label, details, formatBytes(item.totalBytes)).joinToString(" · ")
        }
        DownloadStatus.FAILED -> "$extLabel · ${stringResource(R.string.status_failed)}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bgBrush)
            .border(
                if (selectMode && isSelected) 2.dp else 1.dp,
                when {
                    selectMode && isSelected -> colors.accent
                    isActive -> Color(0x38FFFFFF)
                    else -> colors.line
                },
                RoundedCornerShape(18.dp),
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (selectMode) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) colors.accent else Color.Transparent)
                    .border(2.dp, if (isSelected) colors.accent else colors.muted, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.state_selected),
                        tint = colors.onAccent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        LocalMediaThumbnail(
            item = item,
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.tile)
                .border(1.dp, colors.line, RoundedCornerShape(12.dp)),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = extLabel,
                    style = LunaTypography.Chip,
                    color = colors.muted,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = item.name,
                style = LunaTypography.CardTitle.copy(fontSize = 14.sp),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subText,
                style = LunaTypography.Meta,
                color = if (isActive) Color(0xFFEEF2FF) else colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isActive || isPaused) {
                LunaProgressBar(progress = item.progress, height = 4.dp)
            }
        }

        if (!selectMode) {
            if (isActive || isPaused || item.status == DownloadStatus.QUEUED) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable(role = Role.Button, onClick = onTogglePause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else LunaIcons.Pause,
                        contentDescription = if (isPaused) stringResource(R.string.action_resume) else stringResource(R.string.action_pause),
                        tint = colors.onAccent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color(0x48FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("↗", fontSize = 13.sp, color = colors.text)
                }
            }
        }
    }
}

@Composable
private fun TransferDetailView(
    item: DownloadItem,
    totalItems: Int,
    queuedCount: Int,
    onBack: () -> Unit,
    onTogglePause: () -> Unit,
    onOpenFile: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val colors = LunaTheme.colors
    var periodTab by remember { mutableIntStateOf(0) }
    val isActive = item.status == DownloadStatus.DOWNLOADING
    val isPaused = item.status == DownloadStatus.PAUSED
    val isDone = item.status == DownloadStatus.COMPLETED
    val pct = (item.progress * 100f).roundToInt().coerceIn(0, 100)
    val extLabel = item.name.substringAfterLast('.', "").uppercase().takeIf { it.length in 2..4 }
        ?: item.category.name

    val statusLabel = stringResource(
        when (item.status) {
            DownloadStatus.DOWNLOADING -> R.string.status_downloading
            DownloadStatus.QUEUED -> R.string.status_queued
            DownloadStatus.PAUSED -> R.string.status_paused
            DownloadStatus.COMPLETED -> R.string.status_done
            DownloadStatus.FAILED -> R.string.status_failed
        },
    )
    val heading = when (item.status) {
        DownloadStatus.DOWNLOADING -> stringResource(R.string.transfer_progress)
        DownloadStatus.QUEUED -> stringResource(R.string.transfer_queued)
        DownloadStatus.PAUSED -> stringResource(R.string.transfer_paused)
        DownloadStatus.COMPLETED -> stringResource(R.string.transfer_completed)
        DownloadStatus.FAILED -> stringResource(R.string.transfer_failed)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0x18FFFFFF))
                    .border(1.dp, colors.line, CircleShape)
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back_to_downloads),
                    tint = colors.text,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = heading,
                style = LunaTypography.PageTitle.copy(fontSize = 19.sp),
                color = colors.text,
            )
            Spacer(Modifier.size(48.dp))
        }

        SegmentedFilterPill(
            options = listOf(stringResource(R.string.tab_live), stringResource(R.string.tab_summary)),
            selectedIndex = periodTab,
            onSelect = { periodTab = it },
        )

        val isFailed = item.status == DownloadStatus.FAILED
        val heroGradient = when {
            isFailed -> listOf(Color(0xFF561D2B), Color(0xFF31131B))
            isDone -> listOf(Color(0xFF173D2B), Color(0xFF10281D))
            else -> listOf(colors.cobaltStart, colors.cobaltEnd)
        }
        val heroBorder = when {
            isFailed -> colors.err.copy(alpha = 0.45f)
            isDone -> colors.ok.copy(alpha = 0.4f)
            else -> Color(0x38FFFFFF)
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = LunaShapes.Card,
            color = Color.Transparent,
            border = BorderStroke(1.dp, heroBorder),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(heroGradient))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "$extLabel · $statusLabel · ${item.sourceLabel}",
                    style = LunaTypography.Meta,
                    color = Color(0xFFEEF2FF),
                )
                Text(
                    text = item.name,
                    style = LunaTypography.CardTitle.copy(fontSize = 18.sp, lineHeight = 23.sp),
                    color = colors.text,
                )
                if (!isFailed && !isDone) {
                    WaveformBars(active = isActive)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!isFailed) {
                        Text(
                            text = "$pct%",
                            style = LunaTypography.CardTitle.copy(fontSize = 16.sp),
                            color = colors.text,
                        )
                    }
                    val meta = if (periodTab == 0) {
                        if (isActive) "${formatSpeedMb(item.speedBytesPerSec)} MB/s · ${item.etaLabel}" else if (isFailed) item.etaLabel else statusLabel
                    } else {
                        stringResource(R.string.downloads_waiting, queuedCount)
                    }
                    Text(
                        text = meta,
                        style = LunaTypography.Meta,
                        color = if (isFailed) colors.err else Color(0xFFEEF2FF),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LunaCard(modifier = Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(14.dp)) {
                Text(stringResource(R.string.format_size), style = LunaTypography.Meta, color = colors.muted)
                Spacer(Modifier.height(6.dp))
                Text(extLabel, style = LunaTypography.HeroSpeed.copy(fontSize = 22.sp), color = colors.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (item.totalBytes > 0L) formatBytes(item.totalBytes) else stringResource(R.string.size_unknown),
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
            }
            LunaCard(modifier = Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = if (periodTab == 0) stringResource(R.string.label_status) else stringResource(R.string.label_queue),
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (periodTab == 0) {
                        statusLabel
                    } else {
                        stringResource(R.string.file_count, totalItems)
                    },
                    style = LunaTypography.CardTitle.copy(fontSize = 18.sp),
                    color = when {
                        periodTab != 0 -> colors.text
                        isFailed -> colors.err
                        isDone -> colors.ok
                        else -> colors.text
                    },
                )
                Spacer(Modifier.height(4.dp))
                Text(item.savedFolder, style = LunaTypography.Meta, color = colors.muted)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = if (isDone) onOpenFile else onTogglePause,
                shape = LunaShapes.Control,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                ),
                modifier = Modifier.weight(1.3f).heightIn(min = 48.dp),
            ) {
                Text(
                    text = when {
                        isDone -> stringResource(R.string.open_file)
                        isPaused -> stringResource(R.string.resume_download)
                        item.status == DownloadStatus.FAILED -> stringResource(R.string.retry_download)
                        else -> stringResource(R.string.pause_download)
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }
            OutlinedButton(
                onClick = onRemove,
                shape = LunaShapes.Control,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.action_remove), color = colors.text)
            }
        }
    }
}

@Composable
private fun QueueActionPill(
    label: String,
    onClick: () -> Unit,
    isAccent: Boolean = false,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(LunaShapes.Control)
            .background(if (isAccent) colors.accentSoft else colors.tile)
            .border(1.dp, if (isAccent) colors.accent.copy(alpha = 0.5f) else colors.line, LunaShapes.Control)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip,
            color = if (isAccent) colors.accent else colors.text,
        )
    }
}

@Composable
private fun SegmentedFilterPill(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0x14FFFFFF))
            .border(1.dp, colors.line, RoundedCornerShape(28.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (selected) colors.accent else Color(0x99151519))
                    .clickable(role = Role.Tab, onClick = { onSelect(idx) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = LunaTypography.Body.copy(
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (selected) colors.onAccent else colors.text,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun WaveformBars(active: Boolean) {
    Canvas(modifier = Modifier.fillMaxWidth().height(40.dp)) {
        val count = 38
        val gap = 3.dp.toPx()
        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
        for (i in 0 until count) {
            val h = if (active) {
                8.dp.toPx() + abs(sin(i * 0.36f) * cos(i * 0.7f)) * (size.height - 10.dp.toPx())
            } else {
                4.dp.toPx()
            }
            val top = (size.height - h) / 2f
            drawRoundRect(
                color = Color(0xCCE8ECFF),
                topLeft = Offset(i * (barW + gap), top),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}
