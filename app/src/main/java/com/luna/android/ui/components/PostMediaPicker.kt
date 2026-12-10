package com.luna.android.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(onBack = onDismiss)
        var visible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { visible = true }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xA607090C))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(),
                exit = fadeOut(),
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
    }
}

@Composable
internal fun PostMediaPickerSheet(
    items: List<ExtractedMedia>,
    pendingDownloadUrls: Set<String> = emptySet(),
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
    fun selectedMedia(index: Int) = items[index].withSelectedVideo(selectedVideoUrls[keys[index]])
    fun isSelected(index: Int) = selection[keys[index]] ?: true

    val pendingMediaKeys = remember(pendingDownloadUrls) {
        pendingDownloadUrls.mapTo(mutableSetOf(), ::postMediaQueueKey)
    }
    fun isAlreadyQueued(media: ExtractedMedia) = postMediaQueueKey(media.url) in pendingMediaKeys

    val chosen = items.indices.filter(::isSelected).map(::selectedMedia).queueablePostMedia(pendingMediaKeys)
    val selectableVisibleIndices = visibleIndices.filterNot { isAlreadyQueued(selectedMedia(it)) }
    val selectedCount = chosen.size
    val allVisibleSelected = selectableVisibleIndices.isNotEmpty() && selectableVisibleIndices.all(::isSelected)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 620.dp),
        shape = RoundedCornerShape(26.dp),
        color = colors.panel,
        border = BorderStroke(1.dp, colors.line),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Select Media ($selectedCount/${items.size})",
                    style = LunaTypography.PageTitle.copy(fontSize = 18.sp),
                    color = colors.text,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(LunaShapes.Control)
                            .background(colors.tile)
                            .clickable(enabled = selectableVisibleIndices.isNotEmpty(), role = Role.Button) {
                                selectableVisibleIndices.forEach { selection[keys[it]] = !allVisibleSelected }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when (activeFilter) {
                                SnifferMediaFilter.ALL -> if (allVisibleSelected) "Deselect All" else "Select All"
                                else -> if (allVisibleSelected) "Deselect Visible" else "Select Visible"
                            },
                            style = LunaTypography.Chip.copy(fontSize = 12.sp),
                            color = colors.accent,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.tile)
                            .clickable(role = Role.Button, onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close media picker",
                            tint = colors.text,
                            modifier = Modifier.size(18.dp),
                        )
                    }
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

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(visibleIndices.size, key = { keys[visibleIndices[it]] }) { visibleIndex ->
                    val index = visibleIndices[visibleIndex]
                    val item = items[index]
                    val selectedMedia = selectedMedia(index)
                    val alreadyQueued = isAlreadyQueued(selectedMedia)
                    val isSelected = !alreadyQueued && isSelected(index)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isSelected) colors.accentSoft else colors.card)
                            .border(
                                1.dp,
                                if (isSelected) colors.accent else colors.line,
                                RoundedCornerShape(18.dp),
                            )
                            .toggleable(value = isSelected, enabled = !alreadyQueued, role = Role.Checkbox) {
                                selection[keys[index]] = it
                            }
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.tile),
                        ) {
                            NetworkThumbnail(
                                url = item.thumbnailUrl,
                                isVideo = item.isVideo,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .clip(LunaShapes.Chip)
                                    .background(Color(0xB8070609))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "#${index + 1} · ${if (item.isVideo) "MP4" else "JPG"}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.isVideo) colors.accent else colors.photo,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) colors.accent else Color(0x88000000))
                                    .border(
                                        1.5.dp,
                                        if (isSelected) colors.accent else Color(0xB3FFFFFF),
                                        CircleShape,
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
                        }

                        Text(
                            text = item.fileName.ifBlank { "${if (item.isVideo) "Video" else "Photo"} ${index + 1}" },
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
                        }
                        Text(
                            text = if (alreadyQueued) "Already in queue" else meta,
                            style = LunaTypography.Meta.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"),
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

            if (selectedCount == 0 && selectableVisibleIndices.isNotEmpty()) {
                Text(
                    text = "Select at least 1 media item to queue.",
                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                    color = colors.warn,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel)
                    .border(1.dp, colors.rule)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = LunaShapes.Control,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text("Cancel", color = colors.text, maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = { onConfirm(chosen) },
                    enabled = selectedCount > 0,
                    shape = LunaShapes.Control,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                    ),
                    modifier = Modifier.weight(1.3f).heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Download ($selectedCount)",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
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
        TextButton(onClick = { expanded = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text("Quality · $selectedLabel", color = LunaTheme.colors.accent, fontSize = 12.sp)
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

internal fun List<ExtractedMedia>.queueablePostMedia(pendingMediaKeys: Set<String>): List<ExtractedMedia> {
    val seen = pendingMediaKeys.toMutableSet()
    return filter { seen.add(postMediaQueueKey(it.url)) }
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
