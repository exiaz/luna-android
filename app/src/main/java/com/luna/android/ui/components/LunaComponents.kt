package com.luna.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import com.luna.android.ui.theme.LunaIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.storage.PhotoDownloadFormat
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.LunaTab
import com.luna.android.ui.model.formatSpeedMb
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun LunaCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = LunaShapes.Card,
    backgroundColor: Color = LunaTheme.colors.card,
    borderColor: Color = LunaTheme.colors.line,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier
        ),
        shape = shape,
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun LunaEmptyState(
    text: String,
    ctaLabel: String,
    onCta: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    LunaCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        Text(text = text, style = LunaTypography.Body, color = colors.muted)
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(LunaShapes.Inner)
                .background(colors.accent)
                .clickable(role = Role.Button, onClick = onCta)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(text = ctaLabel, style = LunaTypography.Chip, color = colors.onAccent)
        }
    }
}

@Composable
fun LunaProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
    startColor: Color = LunaTheme.colors.accent2,
    endColor: Color = LunaTheme.colors.accent,
) {
    val clamped = progress.coerceIn(0f, 1f)
    // Drawn, not laid out: a progress tick only redraws this box.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(LunaTheme.colors.tile)
            .drawBehind {
                val w = size.width * clamped
                if (w <= 0f) return@drawBehind
                if (startColor == endColor) {
                    drawRect(endColor, size = Size(w, size.height))
                } else {
                    drawRect(
                        Brush.horizontalGradient(listOf(startColor, endColor), endX = w),
                        size = Size(w, size.height),
                    )
                }
            },
    )
}

@Composable
fun LunaStatusPill(
    status: DownloadStatus,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val (label, fg, bg) = when (status) {
        DownloadStatus.DOWNLOADING -> Triple("Downloading", colors.accent, colors.accentSoft)
        DownloadStatus.PAUSED -> Triple("Paused", colors.warn, colors.warnBg)
        DownloadStatus.COMPLETED -> Triple("Done", colors.ok, colors.okBg)
        DownloadStatus.FAILED -> Triple("Failed", colors.err, colors.errBg)
    }
    Box(
        modifier = modifier
            .clip(LunaShapes.Chip)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip,
            color = fg,
        )
    }
}

/** Speed strip: a normal card above the list (never floating over rows). */
@Composable
fun LiveControlBar(
    totalSpeedBytesPerSec: Long,
    activeCount: Int,
    totalSegments: Int,
    speedLimitEnabled: Boolean,
    speedLimitLabel: String,
    onToggleSpeedLimit: () -> Unit,
    onTogglePauseAll: () -> Unit,
    onAddUrl: () -> Unit,
    modifier: Modifier = Modifier,
    pausedCount: Int = 1,
) {
    val colors = LunaTheme.colors
    val hasActive = activeCount > 0

    LunaCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buildAnnotatedString {
                        append(formatSpeedMb(totalSpeedBytesPerSec))
                        withStyle(
                            SpanStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.muted),
                        ) { append(" MB/s") }
                    },
                    style = LunaTypography.CardTitle.copy(
                        fontSize = 22.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.accent,
                    maxLines = 1,
                )
                Text(
                    text = "$activeCount active · $totalSegments ${if (totalSegments == 1) "segment" else "segments"}",
                    style = LunaTypography.Meta,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ControlButton(
                label = if (speedLimitEnabled) speedLimitLabel else "Limit",
                description = if (speedLimitEnabled) "Speed limit on, $speedLimitLabel" else "Speed limit off",
                highlighted = speedLimitEnabled,
                onClick = onToggleSpeedLimit,
            )
            // Nothing to pause or resume: hide the button instead of offering a no-op.
            if (hasActive || pausedCount > 0) {
                ControlButton(
                    label = if (hasActive) "Pause all" else "Resume all",
                    description = if (hasActive) "Pause all downloads" else "Resume all downloads",
                    primary = true,
                    onClick = onTogglePauseAll,
                )
            }
            ControlButton(
                icon = Icons.Rounded.Add,
                description = "Add link",
                onClick = onAddUrl,
            )
        }
    }
}

/** 40dp visual button inside a 48dp touch target. */
@Composable
private fun ControlButton(
    description: String,
    onClick: () -> Unit,
    label: String? = null,
    icon: ImageVector? = null,
    primary: Boolean = false,
    highlighted: Boolean = false,
) {
    val colors = LunaTheme.colors
    val bg = when {
        primary -> colors.accent
        highlighted -> colors.accentSoft
        else -> colors.tile
    }
    val fg = when {
        primary -> colors.onAccent
        highlighted -> colors.accent
        else -> colors.text
    }
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(40.dp)
                .sizeIn(minWidth = 40.dp)
                .clip(LunaShapes.Control)
                .background(bg)
                .then(if (primary) Modifier else Modifier.border(1.dp, colors.line, LunaShapes.Control))
                .padding(horizontal = if (label != null) 12.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            }
            if (label != null) {
                Text(text = label, style = LunaTypography.Chip.copy(fontSize = 13.sp), color = fg, maxLines = 1)
            }
        }
    }
}

/** One solid 72dp bar docked at the bottom, plus the system navigation-bar inset. */
@Composable
fun LunaBottomNav(
    selectedTab: LunaTab,
    activeCount: Int,
    onSelectTab: (LunaTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.panel)
            .drawBehind {
                drawLine(
                    color = colors.line,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .navigationBarsPadding()
            .height(72.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavTabItem(
            label = LunaTab.HOME.label,
            icon = Icons.Rounded.Home,
            selected = selectedTab == LunaTab.HOME,
            badgeCount = 0,
            onClick = { onSelectTab(LunaTab.HOME) },
            modifier = Modifier.weight(1f),
        )
        NavTabItem(
            label = LunaTab.LIVE.label,
            icon = LunaIcons.ShowChart,
            selected = selectedTab == LunaTab.LIVE,
            badgeCount = activeCount,
            onClick = { onSelectTab(LunaTab.LIVE) },
            modifier = Modifier.weight(1f),
        )
        NavTabItem(
            label = LunaTab.FILES.label,
            icon = LunaIcons.Folder,
            selected = selectedTab == LunaTab.FILES,
            badgeCount = 0,
            onClick = { onSelectTab(LunaTab.FILES) },
            modifier = Modifier.weight(1f),
        )
        NavTabItem(
            label = LunaTab.SETTINGS.label,
            icon = Icons.Rounded.Settings,
            selected = selectedTab == LunaTab.SETTINGS,
            badgeCount = 0,
            onClick = { onSelectTab(LunaTab.SETTINGS) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun NavTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = LunaTheme.colors
    Column(
        modifier = modifier
            .fillMaxHeight()
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // M3-style small indicator behind the icon.
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 30.dp)
                .clip(RoundedCornerShape(15.dp))
                .then(if (selected) Modifier.background(colors.accentSoft) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.accent else colors.faint,
                modifier = Modifier.size(20.dp),
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 4.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .padding(horizontal = 5.dp),
                ) {
                    Text(
                        text = badgeCount.toString(),
                        style = LunaTypography.Chip.copy(fontSize = 10.sp, lineHeight = 14.sp),
                        color = colors.onAccent,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = LunaTypography.Chip,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.text else colors.faint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AddUrlDialog(
    photoFormat: PhotoDownloadFormat = PhotoDownloadFormat.ORIGINAL,
    onSelectPhotoFormat: (PhotoDownloadFormat) -> Unit = {},
    onDismiss: () -> Unit,
    onAddUrl: (String) -> Unit,
) {
    val colors = LunaTheme.colors
    val clipboard = LocalClipboardManager.current
    var urlText by remember {
        val initial = com.luna.android.extractor.UrlExtractor
            .extractFirstHttpUrl(clipboard.getText()?.text)
            .orEmpty()
        mutableStateOf(initial)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        titleContentColor = colors.text,
        textContentColor = colors.muted,
        shape = LunaShapes.Card,
        title = {
            Text(
                text = "New download",
                style = LunaTypography.PageTitle.copy(fontSize = 18.sp),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Paste a direct file link or a social media link (Instagram, TikTok, X).",
                    style = LunaTypography.Body,
                    color = colors.muted,
                )
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    placeholder = {
                        Text(
                            text = "https://...",
                            color = colors.faint,
                        )
                    },
                    singleLine = true,
                    shape = LunaShapes.Control,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.line,
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        focusedContainerColor = colors.tile,
                        unfocusedContainerColor = colors.tile,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        val pasted = clipboard.getText()?.text.orEmpty()
                        if (pasted.isNotBlank()) {
                            urlText = pasted.trim()
                        }
                    },
                    shape = LunaShapes.Control,
                    border = BorderStroke(1.dp, colors.line),
                ) {
                    Icon(
                        imageVector = LunaIcons.ContentPaste,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Paste from clipboard", color = colors.text, fontSize = 12.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Photo format:",
                            style = LunaTypography.Meta,
                            color = colors.muted,
                        )
                        PhotoDownloadFormat.entries.forEach { format ->
                            val selected = photoFormat == format
                            Box(
                                modifier = Modifier
                                    .clip(LunaShapes.Chip)
                                    .background(if (selected) colors.accent else colors.tile)
                                    .then(
                                        if (!selected) Modifier.border(1.dp, colors.line, LunaShapes.Chip) else Modifier
                                    )
                                    .clickable { onSelectPhotoFormat(format) }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = format.label,
                                    style = LunaTypography.Chip,
                                    color = if (selected) colors.onAccent else colors.text,
                                )
                            }
                        }
                    }
                    Text(
                        text = "Video: MP4",
                        style = LunaTypography.Meta,
                        color = colors.muted,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (urlText.isNotBlank()) {
                        onAddUrl(urlText)
                        onDismiss()
                    }
                },
                enabled = urlText.isNotBlank(),
                shape = LunaShapes.Control,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                ),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Download", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
    )
}
