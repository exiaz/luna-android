package com.luna.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.components.LunaProgressBar
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.LunaUiState
import com.luna.android.ui.model.formatBytes
import com.luna.android.ui.model.formatSpeedMb
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun HomeScreen(
    uiState: LunaUiState,
    onOpenAddUrl: () -> Unit,
    onOpenSniffer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLiveQueue: () -> Unit,
    onOpenFiles: () -> Unit,
    onTogglePauseAll: () -> Unit,
    onTogglePrimaryPause: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Top Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF2D2234), Color(0xFF17121A)),
                        ),
                    )
                    .border(1.dp, Color(0x40D8B4E8), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DarkMode,
                    contentDescription = "Luna",
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(LunaShapes.Control)
                    .background(colors.tile)
                    .border(1.dp, colors.line, LunaShapes.Control)
                    .clickable(onClick = onOpenAddUrl)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.faint,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "Paste link or search...",
                    style = LunaTypography.Body,
                    color = colors.faint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            TopHeaderIconButton(
                icon = Icons.Rounded.Language,
                contentDescription = "Web Media Sniffer",
                onClick = onOpenSniffer,
            )
            TopHeaderIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Settings",
                onClick = onOpenSettings,
            )
        }

        // 2. Hero Card
        LunaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column {
                    Text(
                        text = "Active Speed",
                        style = LunaTypography.CardTitle,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${uiState.activeCount} downloads running · ${uiState.totalSegments} segs",
                        style = LunaTypography.Meta,
                        color = colors.muted,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(LunaShapes.Inner)
                        .background(colors.tile)
                        .border(1.dp, colors.line, LunaShapes.Inner)
                        .clickable(onClick = onOpenAddUrl),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add URL",
                        tint = colors.text,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = buildAnnotatedString {
                    append(formatSpeedMb(uiState.totalSpeedBytesPerSec))
                    withStyle(
                        SpanStyle(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.muted,
                        ),
                    ) {
                        append(" MB/s")
                    }
                },
                style = LunaTypography.HeroSpeed,
                color = colors.text,
            )

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Downloads/Luna · 48.2 GB free",
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
                val isRunning = uiState.activeCount > 0
                Box(
                    modifier = Modifier
                        .clip(LunaShapes.Chip)
                        .background(if (isRunning) colors.okBg else colors.warnBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (isRunning) "Running" else "Paused",
                        style = LunaTypography.Chip,
                        color = if (isRunning) colors.ok else colors.warn,
                    )
                }
            }
        }

        // 3. 2-Col Bento Row (Storage + Categories)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LunaCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                onClick = onOpenFiles,
            ) {
                Text(
                    text = "Storage",
                    style = LunaTypography.CardTitle,
                    color = colors.text,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "14.8 GB this week",
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(colors.tile),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(Modifier.weight(0.46f).height(8.dp).background(colors.accent))
                    Box(Modifier.weight(0.24f).height(8.dp).background(colors.photo))
                    Box(Modifier.weight(0.20f).height(8.dp).background(colors.ok))
                    Box(Modifier.weight(0.10f).height(8.dp).background(colors.warn))
                }
            }

            LunaCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                onClick = onOpenFiles,
            ) {
                Text(
                    text = "Categories",
                    style = LunaTypography.CardTitle,
                    color = colors.text,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Video · Photo · Files",
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CategoryBadge("V", colors.accent, colors.onAccent)
                    CategoryBadge("P", colors.photo, Color(0xFF0D223A))
                    CategoryBadge("F", colors.ok, Color(0xFF0A2B18))
                    CategoryBadge("Z", colors.warn, Color(0xFF2B1F08))
                }
            }
        }

        // 4. Asymmetric Control + Action Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(LunaShapes.Tile)
                        .clickable(onClick = onTogglePauseAll),
                    shape = LunaShapes.Tile,
                    color = colors.card,
                    border = BorderStroke(1.dp, colors.line),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (uiState.activeCount > 0) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Pause or Resume All",
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(LunaShapes.Tile)
                        .clickable(onClick = onOpenAddUrl),
                    shape = LunaShapes.Tile,
                    color = colors.card,
                    border = BorderStroke(1.dp, colors.line),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add URL",
                            tint = colors.text,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            LunaCard(
                modifier = Modifier.weight(1f),
                shape = LunaShapes.Tile,
                contentPadding = PaddingValues(14.dp),
                onClick = onOpenLiveQueue,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(LunaShapes.Inner)
                        .background(colors.tile),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ShowChart,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Live Queue",
                    style = LunaTypography.CardTitle,
                    color = colors.text,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${uiState.activeCount} active · ${uiState.pausedCount} paused",
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
            }

            LunaCard(
                modifier = Modifier.weight(1f),
                shape = LunaShapes.Tile,
                contentPadding = PaddingValues(14.dp),
                onClick = onOpenSniffer,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(LunaShapes.Inner)
                        .background(colors.tile),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = colors.photo,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "IG & Social",
                    style = LunaTypography.CardTitle,
                    color = colors.text,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Reels, carousel, video",
                    style = LunaTypography.Meta,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 5. Bottom Feature Card (Primary Active Download)
        uiState.primaryActiveItem?.let { item ->
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = LunaTypography.CardTitle,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(3.dp))
                        val speedOrState = if (item.status == DownloadStatus.DOWNLOADING) {
                            "${formatSpeedMb(item.speedBytesPerSec)} MB/s · ${item.etaLabel}"
                        } else {
                            "Paused"
                        }
                        Text(
                            text = "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)} · $speedOrState",
                            style = LunaTypography.Meta,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        LunaProgressBar(progress = item.progress)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(LunaShapes.Inner)
                                    .background(colors.accent)
                                    .clickable { onTogglePrimaryPause(item.id) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = if (item.status == DownloadStatus.DOWNLOADING) "Pause" else "Resume",
                                    style = LunaTypography.Chip,
                                    color = colors.onAccent,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(LunaShapes.Inner)
                                    .background(colors.tile)
                                    .border(1.dp, colors.line, LunaShapes.Inner)
                                    .clickable(onClick = onOpenLiveQueue)
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = "Details",
                                    style = LunaTypography.Chip,
                                    color = colors.text,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    // Subtle Moon Orb Accent (radial gradient Canvas, no blur)
                    Canvas(modifier = Modifier.size(64.dp)) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    colors.accent.copy(alpha = 0.42f),
                                    colors.accent2.copy(alpha = 0.16f),
                                    Color.Transparent,
                                ),
                            ),
                        )
                        drawCircle(
                            color = colors.accent.copy(alpha = 0.25f),
                            radius = size.minDimension * 0.28f,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopHeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(LunaShapes.Inner)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun CategoryBadge(
    letter: String,
    bg: Color,
    fg: Color,
) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
        )
    }
}
