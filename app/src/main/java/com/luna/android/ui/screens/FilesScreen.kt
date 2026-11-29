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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.components.LunaStatusPill
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.LunaUiState
import com.luna.android.ui.model.MediaCategory
import com.luna.android.ui.model.formatBytes
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun FilesScreen(
    uiState: LunaUiState,
    onOpenItem: (DownloadItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    var selectedCategory by remember { mutableStateOf<MediaCategory?>(null) }
    val completed = remember(uiState.completedItems, selectedCategory) {
        val list = uiState.completedItems
        if (selectedCategory == null) list else list.filter { it.category == selectedCategory }
    }

    Column(
        modifier = modifier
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
                text = buildAnnotatedString {
                    append("Saved ")
                    withStyle(SpanStyle(color = colors.accent)) {
                        append("files")
                    }
                },
                style = LunaTypography.PageTitle,
                color = colors.text,
            )
            Text(
                text = "${uiState.completedItems.size} items",
                style = LunaTypography.Meta,
                color = colors.muted,
            )
        }

        // Storage Summary Card
        LunaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
        ) {
            Row(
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
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column {
                    Text(
                        text = "Downloads/Luna · Pictures/Luna",
                        style = LunaTypography.CardTitle,
                        color = colors.text,
                    )
                    Text(
                        text = "Scoped Storage (MediaStore + SAF)",
                        style = LunaTypography.Meta,
                        color = colors.muted,
                    )
                }
            }
        }

        // Category Filter Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CategoryFilterChip("All", selectedCategory == null) { selectedCategory = null }
            CategoryFilterChip("Video", selectedCategory == MediaCategory.VIDEO) {
                selectedCategory = MediaCategory.VIDEO
            }
            CategoryFilterChip("Photo", selectedCategory == MediaCategory.PHOTO) {
                selectedCategory = MediaCategory.PHOTO
            }
            CategoryFilterChip("Files", selectedCategory == MediaCategory.FILE) {
                selectedCategory = MediaCategory.FILE
            }
        }

        if (completed.isEmpty()) {
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(20.dp),
            ) {
                Text(
                    text = "No completed files in this category yet.",
                    style = LunaTypography.Body,
                    color = colors.muted,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = completed,
                    key = { it.id },
                ) { item ->
                    LunaCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp),
                        onClick = { onOpenItem(item) },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val icon = when (item.category) {
                                MediaCategory.VIDEO -> Icons.Rounded.Movie
                                MediaCategory.PHOTO -> Icons.Rounded.Image
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(LunaShapes.Inner)
                                    .background(colors.tile),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = colors.ok,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = LunaTypography.CardTitle,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${formatBytes(item.totalBytes)} · ${item.savedFolder}",
                                    style = LunaTypography.Meta,
                                    color = colors.muted,
                                )
                            }
                            LunaStatusPill(status = item.status)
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
    val bgModifier = if (selected) {
        Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF6E527A), Color(0xFF28212C))))
    } else {
        Modifier.background(colors.card)
    }
    Box(
        modifier = Modifier
            .clip(LunaShapes.Control)
            .then(bgModifier)
            .border(1.dp, if (selected) Color(0x2EFFFFFF) else colors.line, LunaShapes.Control)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip,
            color = if (selected) Color.White else colors.muted,
        )
    }
}
