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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luna.android.R
import com.luna.android.extractor.ExtractedMedia
import com.luna.android.extractor.VideoVariant
import com.luna.android.ui.model.formatBytes
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun PostMediaPickerDialog(
    items: List<ExtractedMedia>,
    knownIndices: Set<Int> = emptySet(),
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
                        selectedIndices = knownIndices.associateWith { false },
                        knownIndices = knownIndices,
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
    selectedIndices: Map<Int, Boolean> = emptyMap(),
    knownIndices: Set<Int> = emptySet(),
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
                    text = stringResource(R.string.picker_title, selectedCount, items.size),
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
                            .clickable(role = Role.Button) {
                                visibleIndices.forEach { selection[keys[it]] = !allVisibleSelected }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when (activeFilter) {
                                SnifferMediaFilter.ALL -> if (allVisibleSelected) stringResource(R.string.picker_deselect_all) else stringResource(R.string.picker_select_all)
                                else -> if (allVisibleSelected) stringResource(R.string.picker_deselect_visible) else stringResource(R.string.picker_select_visible)
                            },
                            style = LunaTypography.Chip,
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
                            contentDescription = stringResource(R.string.action_close),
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
                        SnifferFilterChip(stringResource(option.labelRes()), activeFilter == option) { filter = option }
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
                    val selectedMedia = item.withSelectedVideo(selectedVideoUrls[keys[index]])
                    val isSelected = isSelected(index)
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
                            .toggleable(value = isSelected, role = Role.Checkbox) { selection[keys[index]] = it }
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
                                    fontSize = 13.sp,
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
                            text = item.fileName.ifBlank { "${stringResource(if (item.isVideo) R.string.cat_video else R.string.media_photo)} ${index + 1}" },
                            style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = buildString {
                            if ((selectedMedia.width ?: 0) > 0 && (selectedMedia.height ?: 0) > 0) {
                                append("${selectedMedia.width} × ${selectedMedia.height}")
                            } else {
                                append(stringResource(R.string.resolution_unknown))
                            }
                            item.videoVariants.firstOrNull { it.url == selectedMedia.url }?.sizeBytes?.let {
                                append(" · ${formatBytes(it)}")
                            }
                        }
                        Text(
                            text = meta,
                            style = LunaTypography.Meta.copy(fontFeatureSettings = "tnum"),
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (index in knownIndices) {
                            Text(
                                text = stringResource(R.string.duplicate_badge),
                                style = LunaTypography.Meta,
                                color = colors.warn,
                            )
                        }
                        if (item.videoVariants.size > 1) {
                            VideoQualityMenu(item.videoVariants, selectedMedia.url) {
                                selectedVideoUrls[keys[index]] = it
                            }
                        }
                    }
                }
            }

            if (selectedCount == 0) {
                Text(
                    text = stringResource(R.string.picker_select_one),
                    style = LunaTypography.Meta,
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
                    Text(stringResource(R.string.action_cancel), color = colors.text, maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = {
                        val chosen = items.mapIndexedNotNull { index, item ->
                            item.takeIf { isSelected(index) }?.withSelectedVideo(selectedVideoUrls[keys[index]])
                        }
                        onConfirm(chosen)
                    },
                    enabled = selectedCount > 0,
                    shape = LunaShapes.Control,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                    ),
                    modifier = Modifier.weight(1.3f).heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_download_count, selectedCount),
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
    val selectedLabel = if (current == variants.first()) stringResource(R.string.quality_best) else "${current.width} × ${current.height}"
    Box {
        TextButton(onClick = { expanded = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text(stringResource(R.string.quality_selected, selectedLabel), color = LunaTheme.colors.accent, fontSize = 13.sp)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = LunaTheme.colors.panel,
        ) {
            variants.forEachIndexed { index, variant ->
                val label = buildString {
                    if (index == 0) append(stringResource(R.string.quality_best))
                    if (variant.width != null && variant.height != null) {
                        if (index == 0) append(" · ")
                        append("${variant.width} × ${variant.height}")
                    }
                    variant.sizeBytes?.let { append(" · ${formatBytes(it)}") }
                }
                DropdownMenuItem(
                    text = { Text(label, color = LunaTheme.colors.text) },
                    trailingIcon = if (variant.url == current.url) {
                        { Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.state_selected), tint = LunaTheme.colors.accent) }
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
