package com.luna.android.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.R
import com.luna.android.ui.components.LocalMediaThumbnail
import com.luna.android.ui.components.LocalOverlayInsets
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.components.LunaEmptyState
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.LunaUiState
import com.luna.android.ui.model.MediaCategory
import com.luna.android.ui.model.formatBytes
import com.luna.android.ui.theme.LunaIcons
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class LibrarySort(val label: String) {
    NEWEST("Newest"),
    LARGEST("Largest"),
    NAME("A–Z"),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    uiState: LunaUiState,
    onOpenItem: (DownloadItem) -> Unit,
    onShareItem: (DownloadItem) -> Unit = {},
    onShareItems: (List<DownloadItem>) -> Unit = {},
    onRemoveItem: (String) -> Unit = {},
    onDeleteItems: (List<DownloadItem>, Boolean) -> Unit = { items, _ -> items.forEach { onRemoveItem(it.id) } },
    onClearHistory: (Boolean) -> Unit = {},
    onOpenAddUrl: () -> Unit = {},
    modifier: Modifier = Modifier,
    onRedownloadItem: (DownloadItem) -> Unit = {},
) {
    val colors = LunaTheme.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var selectedCategory by rememberSaveable { mutableStateOf<MediaCategory?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectMode by rememberSaveable { mutableStateOf(false) }
    var isGridView by rememberSaveable { mutableStateOf(false) }
    var sortOrder by rememberSaveable { mutableStateOf(LibrarySort.NEWEST) }
    var missingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectedMap = remember { mutableStateMapOf<String, Boolean>() }
    var actionItem by remember { mutableStateOf<DownloadItem?>(null) }
    var showClearSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = selectMode) {
        selectMode = false
        selectedMap.clear()
    }

    val completed = remember(uiState.completedItems, selectedCategory, searchQuery, sortOrder) {
        val q = searchQuery.trim()
        val filtered = uiState.completedItems.filter { item ->
            val passCat = selectedCategory == null || item.category == selectedCategory
            val passQuery = q.isEmpty() || item.name.contains(q, ignoreCase = true)
            passCat && passQuery
        }
        when (sortOrder) {
            LibrarySort.NEWEST -> filtered
            LibrarySort.LARGEST -> filtered.sortedByDescending { it.totalBytes }
            LibrarySort.NAME -> filtered.sortedBy { it.name.lowercase() }
        }
    }

    LaunchedEffect(completed) {
        missingIds = withContext(Dispatchers.IO) {
            completed.asSequence().filter { item ->
                val exists = item.contentUri?.let { uri ->
                    runCatching {
                        context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
                    }.getOrDefault(false)
                } ?: item.localFilePath?.let { File(it).exists() } ?: false
                !exists
            }.map { it.id }.toSet()
        }
    }

    val selectedItems = completed.filter { selectedMap[it.id] == true }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.library_title),
                        style = LunaTypography.PageTitle.copy(fontSize = 28.sp),
                        color = colors.text,
                    )
                    Text(
                        text = stringResource(R.string.library_saved_count, uiState.completedItems.size),
                        style = LunaTypography.Meta.copy(fontSize = 12.sp),
                        color = colors.muted,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CategoryFilterChip(if (isGridView) "List" else "Grid", selected = false) {
                        isGridView = !isGridView
                    }
                    if (completed.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .clip(LunaShapes.Control)
                                .background(if (selectMode) colors.accent else Color(0x18FFFFFF))
                                .border(1.dp, if (selectMode) colors.accent else colors.line, LunaShapes.Control)
                                .clickable(role = Role.Button) {
                                    selectMode = !selectMode
                                    if (!selectMode) selectedMap.clear()
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(if (selectMode) R.string.action_done else R.string.action_select),
                                style = LunaTypography.Chip.copy(fontSize = 12.sp),
                                color = if (selectMode) colors.onAccent else colors.text,
                            )
                        }
                    }
                    if (uiState.completedItems.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x18FFFFFF))
                                .border(1.dp, colors.line, CircleShape)
                                .clickable(role = Role.Button) { showClearSheet = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.action_clear_history),
                                tint = colors.text,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.library_search_placeholder), color = colors.faint) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.muted,
                    )
                },
                singleLine = true,
                shape = LunaShapes.Tile,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.line,
                    focusedTextColor = colors.text,
                    unfocusedTextColor = colors.text,
                    focusedContainerColor = colors.card,
                    unfocusedContainerColor = colors.card,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CategoryFilterChip(stringResource(R.string.cat_all), selectedCategory == null) { selectedCategory = null }
                CategoryFilterChip(stringResource(R.string.cat_photos), selectedCategory == MediaCategory.PHOTO) {
                    selectedCategory = MediaCategory.PHOTO
                }
                CategoryFilterChip(stringResource(R.string.cat_video), selectedCategory == MediaCategory.VIDEO) {
                    selectedCategory = MediaCategory.VIDEO
                }
                CategoryFilterChip(stringResource(R.string.cat_files), selectedCategory == MediaCategory.FILE) {
                    selectedCategory = MediaCategory.FILE
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LibrarySort.entries.forEach { order ->
                    val label = stringResource(
                        when (order) {
                            LibrarySort.NEWEST -> R.string.sort_newest
                            LibrarySort.LARGEST -> R.string.sort_largest
                            LibrarySort.NAME -> R.string.sort_name
                        },
                    )
                    CategoryFilterChip(label, selected = sortOrder == order) { sortOrder = order }
                }
            }

            if (completed.isEmpty()) {
                LunaEmptyState(
                    text = if (searchQuery.isBlank()) "No saved files in this category." else "No files match \"$searchQuery\".",
                    ctaLabel = stringResource(R.string.action_add_link),
                    onCta = onOpenAddUrl,
                )
            } else if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = LocalOverlayInsets.current.calculateBottomPadding() + 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(completed, key = { it.id }) { item ->
                        val isPicked = selectMode && selectedMap[item.id] == true
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(LunaShapes.Card)
                                .combinedClickable(
                                    onClick = {
                                        if (selectMode) selectedMap[item.id] = !isPicked else actionItem = item
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectMode = true
                                        selectedMap[item.id] = true
                                    },
                                ),
                            shape = LunaShapes.Card,
                            color = if (isPicked) colors.accentSoft else colors.card,
                            border = BorderStroke(1.dp, if (isPicked) colors.accent else colors.line),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box {
                                    LibraryThumbnail(item, Modifier.fillMaxWidth().height(96.dp))
                                    if (isPicked) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = colors.onAccent,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .size(24.dp)
                                                .background(colors.accent, CircleShape)
                                                .padding(4.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = item.name,
                                    style = LunaTypography.CardTitle.copy(fontSize = 14.sp),
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = formatBytes(item.totalBytes),
                                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                                    color = colors.muted,
                                )
                                if (item.id in missingIds) MissingFileTag()
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = LocalOverlayInsets.current.calculateBottomPadding() + 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = completed,
                        key = { it.id },
                    ) { item ->
                        val isPicked = selectedMap[item.id] == true
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(LunaShapes.Card)
                                .combinedClickable(
                                    onClick = {
                                        if (selectMode) {
                                            selectedMap[item.id] = !isPicked
                                        } else {
                                            actionItem = item
                                        }
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectMode = true
                                        selectedMap[item.id] = true
                                    },
                                ),
                            shape = LunaShapes.Card,
                            color = if (selectMode && isPicked) colors.accentSoft else colors.card,
                            border = BorderStroke(1.dp, if (selectMode && isPicked) colors.accent else colors.line),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (selectMode) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(if (isPicked) colors.accent else Color.Transparent)
                                            .border(
                                                2.dp,
                                                if (isPicked) colors.accent else colors.muted,
                                                CircleShape,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isPicked) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = colors.onAccent,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }

                                LibraryThumbnail(item, Modifier.size(50.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = LunaTypography.CardTitle.copy(fontSize = 14.sp),
                                        color = colors.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "${formatBytes(item.totalBytes)} · ${item.savedFolder}",
                                        style = LunaTypography.Meta.copy(fontSize = 12.sp),
                                        color = colors.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (item.id in missingIds) MissingFileTag()
                                }

                                if (!selectMode) {
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 42.dp)
                                            .clip(LunaShapes.Control)
                                            .background(colors.tile)
                                            .clickable(role = Role.Button) { actionItem = item }
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_actions),
                                            style = LunaTypography.Chip.copy(fontSize = 12.sp),
                                            color = colors.text,
                                        )
                                    }
                                }
                            }
                            }
                        }
                    }
                }
            }

            if (selectMode) {
                val allSelected = completed.isNotEmpty() && selectedItems.size == completed.size
                Surface(
                    modifier = Modifier.fillMaxWidth(),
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
                        Text(
                            text = "${selectedItems.size} selected",
                            style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                            color = colors.text,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (allSelected) {
                                        selectedMap.clear()
                                    } else {
                                        completed.forEach { selectedMap[it.id] = true }
                                    }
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

        actionItem?.let { item ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xA607090C))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { actionItem = null },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    color = colors.panel,
                    border = BorderStroke(1.dp, colors.line),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color(0x44FFFFFF))
                                .align(Alignment.CenterHorizontally),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.name,
                                style = LunaTypography.CardTitle.copy(fontSize = 16.sp),
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(colors.tile)
                                    .clickable(role = Role.Button) { actionItem = null },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = colors.text,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        if (item.id in missingIds && !item.sourceUrl.isNullOrBlank()) {
                            Button(
                                onClick = {
                                    actionItem = null
                                    onRedownloadItem(item)
                                },
                                shape = LunaShapes.Control,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.onAccent,
                                ),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.action_redownload), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    actionItem = null
                                    onOpenItem(item)
                                },
                                shape = LunaShapes.Control,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.onAccent,
                                ),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.action_open), fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = {
                                    actionItem = null
                                    onShareItem(item)
                                },
                                shape = LunaShapes.Control,
                                border = BorderStroke(1.dp, colors.line),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.action_share), color = colors.text)
                            }
                            OutlinedButton(
                                onClick = {
                                    actionItem = null
                                    onDeleteItems(listOf(item), true)
                                },
                                shape = LunaShapes.Control,
                                border = BorderStroke(1.dp, colors.line),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.action_delete), color = colors.err)
                            }
                        }
                    }
                }
            }
        }

        if (showClearSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xA607090C))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { showClearSheet = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    color = colors.panel,
                    border = BorderStroke(1.dp, colors.line),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color(0x44FFFFFF))
                                .align(Alignment.CenterHorizontally),
                        )
                        Text(
                            text = "Delete download history?",
                            style = LunaTypography.PageTitle.copy(fontSize = 19.sp),
                            color = colors.text,
                        )
                        Text(
                            text = "Choose whether to clear only the list in Luna or also delete the saved files from your device.",
                            style = LunaTypography.Body,
                            color = colors.muted,
                        )
                        Button(
                            onClick = {
                                showClearSheet = false
                                selectMode = false
                                selectedMap.clear()
                                onClearHistory(false)
                            },
                            shape = LunaShapes.Control,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent,
                            ),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text("Clear history only (keep files)", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                showClearSheet = false
                                selectMode = false
                                selectedMap.clear()
                                onClearHistory(true)
                            },
                            shape = LunaShapes.Control,
                            border = BorderStroke(1.dp, colors.err),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text("Delete files & history", color = colors.err, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { showClearSheet = false },
                            shape = LunaShapes.Control,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text("Cancel", color = colors.text)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryThumbnail(item: DownloadItem, modifier: Modifier) {
    val colors = LunaTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val fallbackIcon = when (item.category) {
        MediaCategory.VIDEO -> LunaIcons.Movie
        MediaCategory.PHOTO -> LunaIcons.Image
        else -> LunaIcons.InsertDriveFile
    }
    LocalMediaThumbnail(
        item = item,
        modifier = modifier.clip(shape).background(colors.tile).border(1.dp, colors.line, shape),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MissingFileTag() {
    val colors = LunaTheme.colors
    Text(
        text = stringResource(R.string.library_file_missing),
        style = LunaTypography.Meta.copy(fontSize = 11.sp),
        color = colors.err,
        modifier = Modifier
            .background(colors.err.copy(alpha = 0.10f), LunaShapes.Control)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun CategoryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .heightIn(min = 42.dp)
            .clip(LunaShapes.Control)
            .background(if (selected) colors.accent else colors.card)
            .border(1.dp, if (selected) colors.accent else colors.line, LunaShapes.Control)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip.copy(fontSize = 12.sp),
            color = if (selected) colors.onAccent else colors.text,
        )
    }
}
