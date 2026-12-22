package com.luna.android.ui.components

import androidx.compose.ui.res.stringResource
import com.luna.android.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import com.luna.android.ui.theme.LunaIcons
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
internal fun SnifferIconButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .clip(CircleShape)
            .background(Color(0x14FFFFFF))
            .border(1.dp, Color(0x22FFFFFF), CircleShape)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}

@Composable
internal fun SnifferFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .clip(LunaShapes.Chip)
            .background(if (selected) colors.accent else colors.tile)
            .then(
                if (!selected) Modifier.border(1.dp, colors.line, LunaShapes.Chip) else Modifier,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip,
            color = if (selected) colors.onAccent else colors.muted,
        )
    }
}

@Composable
internal fun DetectedMediaCard(
    item: DetectedMediaItem,
    isQueued: Boolean,
    onQueue: () -> Unit,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(LunaShapes.Tile)
            .background(colors.card)
            .border(1.dp, colors.line, LunaShapes.Tile)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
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
            if (item.isVideo) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0x99070609)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = colors.text,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xD1070609))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = if (item.isVideo) "VIDEO" else if (item.isAvatar) "AVATAR" else "PHOTO",
                    fontSize = 11.sp,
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
                text = item.author ?: item.sourceHost.ifBlank { stringResource(R.string.sniffer_web_media) },
                style = LunaTypography.CardTitle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.caption ?: if (item.isVideo) stringResource(R.string.sniffer_video_ready) else stringResource(R.string.sniffer_image_detected),
                style = LunaTypography.Meta,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val metaText = buildString {
                if (item.width != null && item.height != null) {
                    append("${item.width} × ${item.height}")
                } else {
                    append(if (item.isVideo) stringResource(R.string.media_video_mp4) else stringResource(R.string.media_photo))
                }
                if (item.sourceHost.isNotBlank()) {
                    append(" · ${item.sourceHost}")
                }
            }
            Text(
                text = metaText,
                style = LunaTypography.Meta.copy(fontFeatureSettings = "tnum"),
                color = colors.faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .clip(LunaShapes.Inner)
                .background(if (isQueued) colors.okBg else colors.accent)
                .then(
                    if (isQueued) Modifier.border(1.dp, Color(0x596FE0A0), LunaShapes.Inner) else Modifier,
                )
                .clickable(enabled = !isQueued, onClick = onQueue)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = if (isQueued) Icons.Rounded.Check else LunaIcons.Download,
                    contentDescription = null,
                    tint = if (isQueued) colors.ok else colors.onAccent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = if (isQueued) stringResource(R.string.status_queued) else stringResource(R.string.action_download),
                    style = LunaTypography.Chip.copy(fontWeight = FontWeight.Bold),
                    color = if (isQueued) colors.ok else colors.onAccent,
                )
            }
        }
    }
}

internal fun SnifferMediaFilter.labelRes(): Int = when (this) {
    SnifferMediaFilter.ALL -> R.string.cat_all
    SnifferMediaFilter.PHOTO -> R.string.cat_photos
    SnifferMediaFilter.VIDEO -> R.string.cat_video
}
