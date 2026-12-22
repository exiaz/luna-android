package com.luna.android.ui.components

import androidx.compose.ui.res.stringResource
import com.luna.android.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.formatSpeedMb
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import kotlin.math.roundToInt

/**
 * Interactive in-app Dynamic Island capsule shown when an active or paused transfer exists
 * while the user is browsing another tab (Browser, Library, Settings).
 */
@Composable
fun DynamicIslandBar(
    item: DownloadItem?,
    visible: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onTogglePause: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    AnimatedVisibility(
        visible = visible && item != null,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier,
    ) {
        if (item == null) return@AnimatedVisibility
        val isPaused = item.status == DownloadStatus.PAUSED
        val isQueued = item.status == DownloadStatus.QUEUED
        val statusLabel = when {
            isPaused -> stringResource(R.string.status_paused)
            isQueued -> stringResource(R.string.status_queued)
            else -> stringResource(R.string.status_downloading)
        }
        val pct = (item.progress * 100f).roundToInt().coerceIn(0, 100)
        val badgeText = when {
            isPaused -> "II $pct%"
            isQueued -> "$pct%"
            else -> "↓ $pct%"
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .animateContentSize(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ),
            shape = RoundedCornerShape(24.dp),
            color = colors.island,
            border = BorderStroke(1.dp, colors.islandEdge),
            shadowElevation = 10.dp,
        ) {
            if (!expanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onToggleExpand)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "$statusLabel · ${item.name}",
                        style = LunaTypography.Body.copy(fontWeight = FontWeight.Medium),
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.accent)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = badgeText,
                            style = LunaTypography.Chip.copy(fontWeight = FontWeight.Bold),
                            color = colors.onAccent,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(LunaShapes.Chip)
                                .border(1.dp, colors.line, LunaShapes.Chip)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = statusLabel,
                                style = LunaTypography.Chip,
                                color = colors.text,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(colors.tile)
                                .clickable(role = Role.Button, onClick = onToggleExpand),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.island_collapse),
                                tint = colors.text,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Text(
                        text = item.name,
                        style = LunaTypography.CardTitle.copy(fontSize = 15.sp),
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    LunaProgressBar(progress = item.progress, height = 5.dp)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val progressLabel = if (isPaused || isQueued) "$pct%" else {
                            "$pct% · ${formatSpeedMb(item.speedBytesPerSec)} MB/s"
                        }
                        Text(
                            text = progressLabel,
                            style = LunaTypography.Meta,
                            color = colors.muted,
                        )
                        Text(
                            text = if (isPaused || isQueued) statusLabel else item.etaLabel,
                            style = LunaTypography.Meta,
                            color = colors.muted,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onTogglePause(item.id) },
                            shape = LunaShapes.Control,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent,
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = if (isPaused) stringResource(R.string.action_resume) else stringResource(R.string.action_pause),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        OutlinedButton(
                            onClick = { onOpenDetail(item.id) },
                            shape = LunaShapes.Control,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.action_open_details), color = colors.text)
                        }
                    }
                }
            }
        }
    }
}
