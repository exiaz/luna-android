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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.saveable.rememberSaveable
import com.luna.android.ui.components.LocalMediaThumbnail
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
    BackHandler(enabled = selectMode) {
        selectMode = false
        selectedMap.clear()
    }
    val displayFilters = remember { listOf(QueueFilter.ALL, QueueFilter.ACTIVE, QueueFilter.DONE) }
    val activeFilter = if (uiState.selectedFilter in displayFilters) uiState.selectedFilter else QueueFilter.ALL
    val activeFilterIndex = displayFilters.indexOf(activeFilter)
    val filterLabels = listOf(
        stringResource(R.string.filter_all),
        stringResource(R.string.filter_active),
        stringResource(R.string.filter_done),
    )
    val filteredItems = remember(uiState.items, activeFilter) {
        if (activeFilter == QueueFilter.ALL) uiState.items else uiState.filteredItems
    }
    val selectedItems = filteredItems.filter { selectedMap[it.id] == true }
    val canPauseAll = uiState.activeCount + uiState.queuedCount > 0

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
                                style = LunaTypography.Meta.copy(fontSize = 12.sp),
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
                if (!selectMode && (canPauseAll || uiState.pausedCount > 0 || uiState.failedCount > 0)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canPauseAll) {
                            TextButton(onClick = onPauseAll) { Text(stringResource(R.string.action_pause_all), color = colors.accent) }
                        } else if (uiState.pausedCount > 0) {
                            TextButton(onClick = onResumeAll) { Text(stringResource(R.string.action_resume_all), color = colors.accent) }
                        }
                        if (uiState.failedCount > 0) {
                            TextButton(onClick = onRetryAllFailed) {
                                Text(stringResource(R.string.action_retry_failed, uiState.failedCount), color = colors.accent)
                            }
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
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(22.dp),
            color = colors.island,
            border = BorderStroke(1.dp, colors.accent),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.tile)
                            .clickable {
                                selectMode = false
                                selectedMap.clear()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Exit selection",
                            tint = colors.text,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = "${selectedItems.size} selected",
                        style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                        color = colors.text,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (allSelected) selectedMap.clear()
                            else filteredItems.forEach { selectedMap[it.id] = true }
                        },
                        shape = LunaShapes.Control,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) {
                        Text(stringResource(if (allSelected) R.string.action_none else R.string.action_all), color = colors.text, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            if (selectedItems.isNotEmpty()) {
                                onShareItems(selectedItems)
                                selectMode = false
                                selectedMap.clear()
                            }
                        },
                        enabled = selectedItems.isNotEmpty(),
                        shape = LunaShapes.Control,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) {
                        Text(stringResource(R.string.action_share), color = colors.text, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            if (selectedItems.isNotEmpty()) {
                                onDeleteItems(selectedItems, true)
                                selectMode = false
                                selectedMap.clear()
                            }
                        },
                        enabled = selectedItems.isNotEmpty(),
                        shape = LunaShapes.Control,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.errBg,
                            contentColor = colors.err,
                        ),
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) {
                        Text(stringResource(R.string.action_delete), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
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
                contentDescription = "Luna custom logo",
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

@Composable
private fun ViewModeToggle(
    isGrid: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0x14FFFFFF))
            .border(1.dp, colors.line, RoundedCornerShape(26.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (isGrid) colors.accent else Color.Transparent)
                .clickable(role = Role.Tab) { onChange(true) },
            contentAlignment = Alignment.Center,
        ) {
            // Simple 2x2 grid glyph
            Canvas(modifier = Modifier.size(16.dp)) {
                val c = if (isGrid) colors.onAccent else colors.text
                val s = size.width * 0.4f
                val gap = size.width * 0.2f
                drawRoundRect(c, Offset(0f, 0f), Size(s, s), CornerRadius(3f, 3f))
                drawRoundRect(c, Offset(s + gap, 0f), Size(s, s), CornerRadius(3f, 3f))
                drawRoundRect(c, Offset(0f, s + gap), Size(s, s), CornerRadius(3f, 3f))
                drawRoundRect(c, Offset(s + gap, s + gap), Size(s, s), CornerRadius(3f, 3f))
            }
        }
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (!isGrid) colors.accent else Color.Transparent)
                .clickable(role = Role.Tab) { onChange(false) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = "List view",
                tint = if (!isGrid) colors.onAccent else colors.text,
                modifier = Modifier.size(18.dp),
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
        DownloadStatus.COMPLETED -> stringResource(R.string.status_done)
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
                        style = LunaTypography.Chip.copy(fontSize = 12.sp),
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
                                contentDescription = "Selected",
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
                        LunaTypography.Meta.copy(fontSize = 12.sp)
                    },
                    color = if (isActive) colors.text else colors.muted,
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
        DownloadStatus.COMPLETED -> "$extLabel · ${stringResource(R.string.status_done)} · ${formatBytes(item.totalBytes)}"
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
                        contentDescription = "Selected",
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
                    style = LunaTypography.Chip.copy(fontSize = 11.sp),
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
                style = LunaTypography.Meta.copy(fontSize = 12.sp),
                color = if (isActive) Color(0xFFEEF2FF) else colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isActive || isPaused) {
                LunaProgressBar(progress = item.progress, height = 4.dp)
            }
        }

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
                    contentDescription = if (isPaused) "Resume" else "Pause",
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
        DownloadStatus.DOWNLOADING -> "Transfer progress"
        DownloadStatus.QUEUED -> "Transfer queued"
        DownloadStatus.PAUSED -> "Transfer paused"
        DownloadStatus.COMPLETED -> "Completed"
        DownloadStatus.FAILED -> "Transfer failed"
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
                    contentDescription = "Back to Downloads",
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
            options = listOf("Live", "Summary"),
            selectedIndex = periodTab,
            onSelect = { periodTab = it },
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = LunaShapes.Card,
            color = Color.Transparent,
            border = BorderStroke(1.dp, Color(0x38FFFFFF)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(colors.cobaltStart, colors.cobaltEnd)))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "$extLabel · $statusLabel · ${item.sourceLabel}",
                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                    color = Color(0xFFEEF2FF),
                )
                Text(
                    text = item.name,
                    style = LunaTypography.CardTitle.copy(fontSize = 18.sp, lineHeight = 23.sp),
                    color = colors.text,
                )
                WaveformBars(active = isActive)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "$pct%",
                        style = LunaTypography.CardTitle.copy(fontSize = 16.sp),
                        color = colors.text,
                    )
                    val meta = if (periodTab == 0) {
                        if (isActive) "${formatSpeedMb(item.speedBytesPerSec)} MB/s · ${item.etaLabel}" else item.etaLabel
                    } else {
                        "$queuedCount waiting"
                    }
                    Text(
                        text = meta,
                        style = LunaTypography.Meta.copy(fontSize = 12.sp),
                        color = Color(0xFFEEF2FF),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LunaCard(modifier = Modifier.weight(1f), contentPadding = PaddingValues(14.dp)) {
                Text("Format & size", style = LunaTypography.Meta.copy(fontSize = 12.sp), color = colors.muted)
                Spacer(Modifier.height(6.dp))
                Text(extLabel, style = LunaTypography.HeroSpeed.copy(fontSize = 22.sp), color = colors.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (item.totalBytes > 0L) formatBytes(item.totalBytes) else "Size unknown",
                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                    color = colors.muted,
                )
            }
            LunaCard(modifier = Modifier.weight(1f), contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = if (periodTab == 0) "Status" else "Queue",
                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                    color = colors.muted,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (periodTab == 0) {
                        statusLabel
                    } else {
                        "$totalItems files"
                    },
                    style = LunaTypography.CardTitle.copy(fontSize = 18.sp),
                    color = colors.text,
                )
                Spacer(Modifier.height(4.dp))
                Text(item.savedFolder, style = LunaTypography.Meta.copy(fontSize = 12.sp), color = colors.muted)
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
                        isDone -> "Open file"
                        isPaused -> "Resume download"
                        item.status == DownloadStatus.FAILED -> "Retry download"
                        else -> "Pause download"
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
                Text("Remove", color = colors.text)
            }
        }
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
