package com.luna.android.ui.screens

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.animation.AnimatedVisibility
import androidx.annotation.StringRes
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.luna.android.sticker.StickerPackStore
import com.luna.android.ui.components.LocalMediaThumbnail
import com.luna.android.ui.components.rememberMediaDetails
import com.luna.android.ui.components.LocalOverlayInsets
import com.luna.android.ui.components.LunaEmptyState
import com.luna.android.ui.components.SelectionActionBar
import com.luna.android.ui.components.ViewModeToggle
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

private val STICKER_SOURCES = setOf(MediaCategory.PHOTO, MediaCategory.VIDEO, MediaCategory.AUDIO)

enum class LibrarySort(@StringRes val labelRes: Int) {
    NEWEST(R.string.sort_newest),
    LARGEST(R.string.sort_largest),
    NAME(R.string.sort_name),
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    uiState: LunaUiState,
    onOpenItem: (item: DownloadItem, shown: List<DownloadItem>) -> Unit,
    onShareItem: (DownloadItem) -> Unit = {},
    onShareItems: (List<DownloadItem>) -> Unit = {},
    onRemoveItem: (String) -> Unit = {},
    onDeleteItems: (List<DownloadItem>, Boolean) -> Unit = { items, _ -> items.forEach { onRemoveItem(it.id) } },
    onClearHistory: (Boolean) -> Unit = {},
    onOpenAddUrl: () -> Unit = {},
    modifier: Modifier = Modifier,
    onRedownloadItem: (DownloadItem) -> Unit = {},
    onImportUrlForSticker: (String) -> Unit = {},
    isImportingStickerLink: Boolean = false,
    importedStickerItem: DownloadItem? = null,
    onConsumeImportedStickerItem: () -> Unit = {},
    onStickerStudioActiveChanged: (Boolean) -> Unit = {},
    onSelectionModeChanged: (Boolean) -> Unit = {},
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
    var stickerItem by remember { mutableStateOf<DownloadItem?>(null) }
    var stickerStudioMode by rememberSaveable { mutableStateOf(false) }
    var stickerEditorOpen by remember { mutableStateOf(false) }
    var stickerPackCount by remember { mutableIntStateOf(StickerPackStore.totalStickerCount(context)) }

    LaunchedEffect(stickerStudioMode) {
        onStickerStudioActiveChanged(stickerStudioMode)
    }

    LaunchedEffect(selectMode) {
        onSelectionModeChanged(selectMode)
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onSelectionModeChanged(false) }
    }

    LaunchedEffect(importedStickerItem) {
        if (importedStickerItem != null) {
            stickerItem = importedStickerItem
            stickerStudioMode = true
            onConsumeImportedStickerItem()
        }
    }

    BackHandler(enabled = selectMode || stickerStudioMode) {
        if (selectMode) {
            selectMode = false
            selectedMap.clear()
        } else if (stickerStudioMode) {
            stickerStudioMode = false
        }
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

    // Search and filters slide away while the user scrolls down. Any downward drag brings them back, even when the
    // list became too short to scroll.
    var filtersVisible by rememberSaveable { mutableStateOf(true) }
    val filterScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 4f) filtersVisible = true
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y < -4f) filtersVisible = false
                return Offset.Zero
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(filterScroll)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The sticker editor needs the height, and the tab below already names the screen.
            if (!(stickerStudioMode && stickerEditorOpen)) Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(if (stickerStudioMode) R.string.library_tab_stickers else R.string.library_title),
                        style = LunaTypography.PageTitle.copy(fontSize = 28.sp),
                        color = colors.text,
                    )
                    Text(
                        text = if (stickerStudioMode) {
                            stringResource(R.string.library_sticker_pack_chip, stickerPackCount)
                        } else {
                            stringResource(R.string.library_saved_count, uiState.completedItems.size)
                        },
                        style = LunaTypography.Meta,
                        color = if (stickerStudioMode && stickerPackCount >= StickerPackStore.MIN_STICKERS) colors.ok else colors.muted,
                    )
                }
                if (!stickerStudioMode) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ViewModeToggle(
                            isGrid = isGridView,
                            onChange = { isGridView = it },
                        )
                        if (completed.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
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
                                    style = LunaTypography.Chip,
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
            }

            // Dedicated top-level menu switcher: Files | Sticker Maker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0x14FFFFFF))
                    .border(1.dp, colors.line, RoundedCornerShape(28.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LibraryModeTab(
                    label = if (uiState.completedItems.isNotEmpty()) {
                        "${stringResource(R.string.library_tab_files)} (${uiState.completedItems.size})"
                    } else {
                        stringResource(R.string.library_tab_files)
                    },
                    selected = !stickerStudioMode,
                    onClick = { stickerStudioMode = false },
                    modifier = Modifier.weight(1f),
                )
                LibraryModeTab(
                    label = if (stickerPackCount > 0) {
                        "${stringResource(R.string.library_tab_stickers)} ($stickerPackCount)"
                    } else {
                        stringResource(R.string.library_tab_stickers)
                    },
                    selected = stickerStudioMode,
                    onClick = {
                        selectMode = false
                        selectedMap.clear()
                        stickerStudioMode = true
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            if (stickerStudioMode) {
                StickerStudioScreen(
                    initialItem = stickerItem,
                    lunaLibraryItems = uiState.completedItems.filter { it.id !in missingIds },
                    activeDownloads = uiState.activeItems,
                    isImportingLink = isImportingStickerLink,
                    onImportUrl = onImportUrlForSticker,
                    onConsumeInitialItem = { stickerItem = null },
                    onPackChanged = { stickerPackCount = it },
                    onEditorOpenChanged = { stickerEditorOpen = it },
                    modifier = Modifier.weight(1f),
                )
            } else {
            AnimatedVisibility(visible = uiState.completedItems.isNotEmpty() && (filtersVisible || completed.isEmpty())) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) { searchQuery = "" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_clear),
                                        tint = colors.muted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else {
                            null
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
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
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
                            CategoryFilterChip(stringResource(R.string.filter_music), selectedCategory == MediaCategory.AUDIO) {
                                selectedCategory = MediaCategory.AUDIO
                            }
                            CategoryFilterChip(stringResource(R.string.cat_files), selectedCategory == MediaCategory.FILE) {
                                selectedCategory = MediaCategory.FILE
                            }
                        }
                        LibrarySortMenu(sortOrder) { sortOrder = it }
                    }
                }
            }

            if (completed.isEmpty()) {
                LunaEmptyState(
                    text = if (searchQuery.isBlank()) {
                        stringResource(R.string.library_empty_category)
                    } else {
                        stringResource(R.string.library_empty_search, searchQuery)
                    },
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
                                            contentDescription = stringResource(R.string.state_selected),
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
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = listOfNotNull(rememberMediaDetails(item), formatBytes(item.totalBytes)).joinToString(" · "),
                                    style = LunaTypography.Meta,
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
                                            onOpenItem(item, completed)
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
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = listOfNotNull(rememberMediaDetails(item), formatBytes(item.totalBytes), item.savedFolder).joinToString(" · "),
                                        style = LunaTypography.Meta,
                                        color = colors.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (item.id in missingIds) MissingFileTag()
                                }

                                if (!selectMode) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(colors.tile)
                                            .clickable(role = Role.Button) { actionItem = item },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = stringResource(R.string.action_actions),
                                            tint = colors.text,
                                            modifier = Modifier.size(20.dp),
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
                SelectionActionBar(
                    selectedCount = selectedItems.size,
                    allSelected = allSelected,
                    onExit = {
                        selectMode = false
                        selectedMap.clear()
                    },
                    onToggleSelectAll = {
                        if (allSelected) {
                            selectedMap.clear()
                        } else {
                            completed.forEach { selectedMap[it.id] = true }
                        }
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
                )
            }
            }
        }

        actionItem?.let { item ->
            ModalBottomSheet(
                onDismissRequest = { actionItem = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = colors.panel,
                scrimColor = Color(0xA607090C),
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp, bottom = 4.dp)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0x44FFFFFF)),
                    )
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = item.name,
                                style = LunaTypography.CardTitle.copy(fontSize = 16.sp),
                                color = colors.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(rememberMediaDetails(item), formatBytes(item.totalBytes), item.savedFolder).joinToString(" · "),
                                style = LunaTypography.Meta,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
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
                                contentDescription = stringResource(R.string.action_close),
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
                    if (item.id !in missingIds && item.category in STICKER_SOURCES) {
                        OutlinedButton(
                            onClick = {
                                actionItem = null
                                stickerItem = item
                                stickerStudioMode = true
                            },
                            shape = LunaShapes.Control,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = if (stickerPackCount > 0) {
                                    "${stringResource(R.string.sticker_title)} · $stickerPackCount"
                                } else {
                                    stringResource(R.string.sticker_title)
                                },
                                color = colors.text,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                actionItem = null
                                onOpenItem(item, completed)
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

        if (showClearSheet) {
            ModalBottomSheet(
                onDismissRequest = { showClearSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = colors.panel,
                scrimColor = Color(0xA607090C),
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp, bottom = 4.dp)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0x44FFFFFF)),
                    )
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.library_clear_title),
                        style = LunaTypography.PageTitle.copy(fontSize = 19.sp),
                        color = colors.text,
                    )
                    Text(
                        text = stringResource(R.string.library_clear_body),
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
                        Text(stringResource(R.string.library_clear_history_only), fontWeight = FontWeight.SemiBold)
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
                        Text(stringResource(R.string.library_delete_files_and_history), color = colors.err, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { showClearSheet = false },
                        shape = LunaShapes.Control,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.action_cancel), color = colors.text)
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
        MediaCategory.AUDIO -> LunaIcons.MusicNote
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
        style = LunaTypography.Meta,
        color = colors.err,
        modifier = Modifier
            .background(colors.err.copy(alpha = 0.10f), LunaShapes.Control)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun LibraryModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) colors.accent else Color(0x99151519))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp),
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
            overflow = TextOverflow.Ellipsis,
        )
    }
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
            style = LunaTypography.Chip,
            color = if (selected) colors.onAccent else colors.text,
        )
    }
}

@Composable
private fun LibrarySortMenu(current: LibrarySort, onSelect: (LibrarySort) -> Unit) {
    val colors = LunaTheme.colors
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(current.labelRes)
    val description = stringResource(R.string.library_sort, label)
    Box {
        Row(
            modifier = Modifier
                .heightIn(min = 42.dp)
                .clip(LunaShapes.Chip)
                .border(1.dp, colors.line, LunaShapes.Chip)
                .clickable(role = Role.DropdownList) { expanded = true }
                .semantics { contentDescription = description }
                .padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = LunaTypography.Chip, color = colors.text)
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = colors.muted)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, containerColor = colors.card) {
            LibrarySort.entries.forEach { order ->
                DropdownMenuItem(
                    text = {
                        Text(stringResource(order.labelRes), color = if (order == current) colors.accent else colors.text)
                    },
                    onClick = {
                        expanded = false
                        onSelect(order)
                    },
                )
            }
        }
    }
}
