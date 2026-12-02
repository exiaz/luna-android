package com.luna.android.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.luna.android.extractor.ExtractedMedia
import com.luna.android.extractor.VideoVariant
import com.luna.android.ui.model.formatBytes
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun PostMediaPickerDialog(
    items: List<ExtractedMedia>,
    onDismiss: () -> Unit,
    onConfirm: (List<ExtractedMedia>) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8070609))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        ) {
            PostMediaPickerSheet(
                items = items,
                onDismiss = onDismiss,
                onConfirm = onConfirm,
            )
        }
    }
}

@Composable
internal fun PostMediaPickerSheet(
    items: List<ExtractedMedia>,
    selectedIndices: Map<Int, Boolean> = emptyMap(),
    onDismiss: () -> Unit,
    onConfirm: (List<ExtractedMedia>) -> Unit,
) {
    val colors = LunaTheme.colors
    val keys = remember(items) { postMediaKeys(items) }
    val selection = remember(items.isEmpty()) { mutableStateMapOf<String, Boolean>() }
    val selectedVideoUrls = remember(items) { mutableStateMapOf<String, String>() }
    var filter by remember(items.isEmpty()) { mutableStateOf(SnifferMediaFilter.ALL) }
    val hasMixedMedia = remember(items) { items.any { it.isVideo } && items.any { !it.isVideo } }
    val activeFilter = if (hasMixedMedia) filter else SnifferMediaFilter.ALL
    val visibleIndices = remember(items, activeFilter) {
        when (activeFilter) {
            SnifferMediaFilter.ALL -> items.indices.toList()
            SnifferMediaFilter.PHOTO -> items.indices.filter { !items[it].isVideo }
            SnifferMediaFilter.VIDEO -> items.indices.filter { items[it].isVideo }
        }
    }
    fun isSelected(index: Int) = selection[keys[index]] ?: selectedIndices[index] ?: true
    val selectedCount = items.indices.count(::isSelected)
    val allVisibleSelected = visibleIndices.isNotEmpty() && visibleIndices.all(::isSelected)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        color = colors.panel,
        border = BorderStroke(1.dp, colors.accent),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF))
                    .align(Alignment.CenterHorizontally),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Select media ($selectedCount/${items.size})",
                    style = LunaTypography.CardTitle.copy(fontSize = 15.sp),
                    color = colors.text,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = when (activeFilter) {
                            SnifferMediaFilter.ALL -> if (allVisibleSelected) "Deselect All" else "Select All"
                            else -> if (allVisibleSelected) "Deselect Visible" else "Select Visible"
                        },
                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.accent,
                        modifier = Modifier.clickable {
                            visibleIndices.forEach { selection[keys[it]] = !allVisibleSelected }
                        },
                    )
                    Text(
                        text = "Close",
                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.muted,
                        modifier = Modifier.clickable(onClick = onDismiss),
                    )
                }
            }

            if (hasMixedMedia) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SnifferMediaFilter.entries.forEach { option ->
                        SnifferFilterChip(option.label, activeFilter == option) { filter = option }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.rule),
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visibleIndices.size, key = { keys[visibleIndices[it]] }) { visibleIndex ->
                    val index = visibleIndices[visibleIndex]
                    val item = items[index]
                    val selectedMedia = item.withSelectedVideo(selectedVideoUrls[keys[index]])
                    val isSelected = isSelected(index)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(LunaShapes.Tile)
                            .background(if (isSelected) colors.hover else colors.card)
                            .border(
                                1.dp,
                                if (isSelected) colors.accent else colors.line,
                                LunaShapes.Tile,
                            )
                            .toggleable(value = isSelected, role = Role.Checkbox) { selection[keys[index]] = it }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSelected) colors.accent else colors.tile)
                                .border(
                                    1.dp,
                                    if (isSelected) colors.accent else colors.line,
                                    RoundedCornerShape(6.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(LunaShapes.Inner)
                                .background(colors.tile)
                                .border(1.dp, colors.line, LunaShapes.Inner),
                            contentAlignment = Alignment.Center,
                        ) {
                            NetworkThumbnail(
                                url = item.thumbnailUrl,
                                isVideo = item.isVideo,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(3.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xD1070609))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = if (item.isVideo) "VIDEO" else "PHOTO",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (item.isVideo) colors.accent else colors.photo,
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "${if (item.isVideo) "Video" else "Photo"} ${index + 1}",
                                style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildString {
                                if ((selectedMedia.width ?: 0) > 0 && (selectedMedia.height ?: 0) > 0) {
                                    append("${selectedMedia.width} × ${selectedMedia.height}")
                                } else {
                                    append("Resolution unknown")
                                }
                                item.videoVariants.firstOrNull { it.url == selectedMedia.url }?.sizeBytes?.let {
                                    append(" · ${formatBytes(it)}")
                                }
                                if (!item.author.isNullOrBlank()) {
                                    append(" · @${item.author}")
                                }
                            }
                            Text(
                                text = meta,
                                style = LunaTypography.Meta.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.videoVariants.size > 1) {
                                VideoQualityMenu(item.videoVariants, selectedMedia.url) {
                                    selectedVideoUrls[keys[index]] = it
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel)
                    .border(1.dp, colors.rule)
                    .navigationBarsPadding()
                    .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(LunaShapes.Control)
                        .background(colors.tile)
                        .border(1.dp, colors.line, LunaShapes.Control)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Cancel",
                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1.4f)
                        .height(46.dp)
                        .clip(LunaShapes.Control)
                        .background(if (selectedCount > 0) colors.accent else colors.tile)
                        .clickable(enabled = selectedCount > 0) {
                            val chosen = items.mapIndexedNotNull { index, item ->
                                item.takeIf { isSelected(index) }?.withSelectedVideo(selectedVideoUrls[keys[index]])
                            }
                            onConfirm(chosen)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Download Selected ($selectedCount)",
                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.Bold),
                        color = if (selectedCount > 0) colors.onAccent else colors.muted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoQualityMenu(variants: List<VideoVariant>, selectedUrl: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = variants.firstOrNull { it.url == selectedUrl } ?: variants.first()
    val selectedLabel = if (current == variants.first()) "Best" else "${current.width} × ${current.height}"
    Box {
        TextButton(onClick = { expanded = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Text("Quality · $selectedLabel", color = LunaTheme.colors.accent)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = LunaTheme.colors.panel,
        ) {
            variants.forEachIndexed { index, variant ->
                val label = buildString {
                    if (index == 0) append("Best")
                    if (variant.width != null && variant.height != null) {
                        if (index == 0) append(" · ")
                        append("${variant.width} × ${variant.height}")
                    }
                    variant.sizeBytes?.let { append(" · ${formatBytes(it)}") }
                }
                DropdownMenuItem(
                    text = { Text(label, color = LunaTheme.colors.text) },
                    trailingIcon = if (variant.url == current.url) {
                        { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = LunaTheme.colors.accent) }
                    } else null,
                    onClick = {
                        onSelect(variant.url)
                        expanded = false
                    },
                )
            }
        }
    }
}

internal fun ExtractedMedia.withSelectedVideo(selectedUrl: String?): ExtractedMedia {
    if (!isVideo || selectedUrl == null || selectedUrl == url) return this
    val variant = videoVariants.firstOrNull { it.url == selectedUrl } ?: return this
    return copy(
        url = variant.url,
        fileName = variant.fileName,
        width = variant.width,
        height = variant.height,
        source = source?.copy(videoWidth = variant.width, videoHeight = variant.height),
    )
}

internal fun postMediaKeys(items: List<ExtractedMedia>): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return items.map { item ->
        val identity = "${item.isVideo}:${canonicalMediaKey(item.url)}"
        val index = occurrences.getOrDefault(identity, 0)
        occurrences[identity] = index + 1
        "$identity#$index"
    }
}
