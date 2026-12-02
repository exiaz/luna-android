package com.luna.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

@Composable
fun FilesScreen(
    uiState: LunaUiState,
    onOpenItem: (DownloadItem) -> Unit,
    onShareItem: (DownloadItem) -> Unit = {},
    onRemoveItem: (String) -> Unit = {},
    onOpenAddUrl: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    var selectedCategory by rememberSaveable { mutableStateOf<MediaCategory?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var actionItem by remember { mutableStateOf<DownloadItem?>(null) }

    val completed = remember(uiState.completedItems, selectedCategory, searchQuery) {
        val q = searchQuery.trim()
        uiState.completedItems.filter { item ->
            val passCat = selectedCategory == null || item.category == selectedCategory
            val passQuery = q.isEmpty() || item.name.contains(q, ignoreCase = true)
            passCat && passQuery
        }
    }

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
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = "Library",
                    style = LunaTypography.PageTitle.copy(fontSize = 28.sp),
                    color = colors.text,
                )
                Text(
                    text = "${uiState.completedItems.size} saved",
                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                    color = colors.muted,
                )
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search saved files…", color = colors.faint) },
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
                CategoryFilterChip("All", selectedCategory == null) { selectedCategory = null }
                CategoryFilterChip("Photos", selectedCategory == MediaCategory.PHOTO) {
                    selectedCategory = MediaCategory.PHOTO
                }
                CategoryFilterChip("Video", selectedCategory == MediaCategory.VIDEO) {
                    selectedCategory = MediaCategory.VIDEO
                }
                CategoryFilterChip("Files", selectedCategory == MediaCategory.FILE) {
                    selectedCategory = MediaCategory.FILE
                }
            }

            if (completed.isEmpty()) {
                LunaEmptyState(
                    text = if (searchQuery.isBlank()) "No saved files in this category." else "No files match \"$searchQuery\".",
                    ctaLabel = "Add link",
                    onCta = onOpenAddUrl,
                )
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
                        LunaCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(14.dp),
                            onClick = { actionItem = item },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val icon = when (item.category) {
                                    MediaCategory.VIDEO -> LunaIcons.Movie
                                    MediaCategory.PHOTO -> LunaIcons.Image
                                    else -> LunaIcons.InsertDriveFile
                                }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(LunaShapes.Inner)
                                        .background(colors.tile),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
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
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(LunaShapes.Control)
                                        .background(colors.tile)
                                        .clickable(role = Role.Button) { actionItem = item }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Actions",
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
                                Text("Open", fontWeight = FontWeight.SemiBold)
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
                                Text("Share", color = colors.text)
                            }
                            OutlinedButton(
                                onClick = {
                                    actionItem = null
                                    onRemoveItem(item.id)
                                },
                                shape = LunaShapes.Control,
                                border = BorderStroke(1.dp, colors.line),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Text("Remove", color = colors.err)
                            }
                        }
                    }
                }
            }
        }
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
            .heightIn(min = 48.dp)
            .clip(LunaShapes.Control)
            .background(if (selected) colors.accent else colors.card)
            .border(1.dp, if (selected) colors.accent else colors.line, LunaShapes.Control)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip.copy(fontSize = 13.sp),
            color = if (selected) colors.onAccent else colors.text,
        )
    }
}
