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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.extractor.ExtractedMedia
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun PostMediaPickerDialog(
    items: List<ExtractedMedia>,
    onDismiss: () -> Unit,
    onConfirm: (List<ExtractedMedia>) -> Unit,
) {
    val selectedIndices = remember(items) {
        mutableStateMapOf<Int, Boolean>().apply {
            items.indices.forEach { put(it, true) }
        }
    }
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
                selectedIndices = selectedIndices,
                onDismiss = onDismiss,
                onConfirm = onConfirm,
            )
        }
    }
}

@Composable
internal fun PostMediaPickerSheet(
    items: List<ExtractedMedia>,
    selectedIndices: MutableMap<Int, Boolean>,
    onDismiss: () -> Unit,
    onConfirm: (List<ExtractedMedia>) -> Unit,
) {
    val colors = LunaTheme.colors
    val selectedCount = items.indices.count { selectedIndices[it] == true }
    val allSelected = selectedCount == items.size && items.isNotEmpty()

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
                        text = if (allSelected) "Deselect All" else "Select All",
                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.accent,
                        modifier = Modifier.clickable {
                            val targetState = !allSelected
                            items.indices.forEach { selectedIndices[it] = targetState }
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
                items(items.size, key = { "$it|${items[it].url}" }) { index ->
                    val item = items[index]
                    val isSelected = selectedIndices[index] == true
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
                            .clickable { selectedIndices[index] = !isSelected }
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
                                text = "Media #${index + 1} · ${if (item.isVideo) "Video HD" else "HD Photo"}",
                                style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildString {
                                if (item.width != null && item.height != null) {
                                    append("${item.width} × ${item.height}")
                                } else {
                                    append(if (item.isVideo) "MP4 HD" else "Original")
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
                            val chosen = items.filterIndexed { idx, _ -> selectedIndices[idx] == true }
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
