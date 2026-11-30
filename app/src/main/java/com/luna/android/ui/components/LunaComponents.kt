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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(LunaTheme.colors.tile),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(height)
                .clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(startColor, endColor))),
        )
    }
}

@Composable
fun LunaStatusPill(
    status: DownloadStatus,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val (label, fg, bg) = when (status) {
        DownloadStatus.DOWNLOADING -> Triple("Berjalan", colors.accent, colors.accentSoft)
        DownloadStatus.PAUSED -> Triple("Dijeda", colors.warn, colors.warnBg)
        DownloadStatus.COMPLETED -> Triple("Selesai", colors.ok, colors.okBg)
        DownloadStatus.FAILED -> Triple("Gagal", colors.err, colors.errBg)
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
) {
    val colors = LunaTheme.colors
    val hasActive = activeCount > 0

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xF5161118))
            .border(1.dp, Color(0x47D8B4E8), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${formatSpeedMb(totalSpeedBytesPerSec)} MB/s",
                style = LunaTypography.CardTitle.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                color = colors.accent,
            )
            Text(
                text = "$activeCount aktif · $totalSegments segmen",
                style = LunaTypography.Meta,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlChipButton(
                label = if (speedLimitEnabled) "Batas: $speedLimitLabel" else "Batas: Mati",
                active = false,
                onClick = onToggleSpeedLimit,
            )
            ControlChipButton(
                label = if (hasActive) "Jeda Semua" else "Lanjutkan Semua",
                active = true,
                onClick = onTogglePauseAll,
            )
            ControlChipButton(
                label = "Tambah",
                active = false,
                onClick = onAddUrl,
            )
        }
    }
}

@Composable
private fun ControlChipButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    val bg = if (active) colors.accent else colors.tile
    val fg = if (active) colors.onAccent else colors.text
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(30.dp)
            .clip(LunaShapes.Inner)
            .background(bg)
            .then(
                if (!active) Modifier.border(1.dp, colors.line, LunaShapes.Inner) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun LunaBottomNav(
    selectedTab: LunaTab,
    activeCount: Int,
    onSelectTab: (LunaTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.panel)
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.rule),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavTabItem(
                label = LunaTab.HOME.label,
                icon = Icons.Rounded.Home,
                selected = selectedTab == LunaTab.HOME,
                badgeCount = 0,
                onClick = { onSelectTab(LunaTab.HOME) },
            )
            NavTabItem(
                label = LunaTab.LIVE.label,
        icon = LunaIcons.ShowChart,
                selected = selectedTab == LunaTab.LIVE,
                badgeCount = activeCount,
                onClick = { onSelectTab(LunaTab.LIVE) },
            )
            NavTabItem(
                label = LunaTab.FILES.label,
                icon = LunaIcons.Folder,
                selected = selectedTab == LunaTab.FILES,
                badgeCount = 0,
                onClick = { onSelectTab(LunaTab.FILES) },
            )
            NavTabItem(
                label = LunaTab.SETTINGS.label,
                icon = Icons.Rounded.Settings,
                selected = selectedTab == LunaTab.SETTINGS,
                badgeCount = 0,
                onClick = { onSelectTab(LunaTab.SETTINGS) },
            )
        }
    }
}

@Composable
private fun NavTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    val tint = if (selected) colors.accent else colors.faint

    Box(
        modifier = Modifier
            .clip(LunaShapes.Control)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
                if (badgeCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(start = 12.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = badgeCount.toString(),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onAccent,
                            style = LunaTypography.Chip,
                        )
                    }
                }
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = tint,
            )
        }
    }
}

@Composable
fun AddUrlDialog(
    photoFormat: PhotoDownloadFormat = PhotoDownloadFormat.JPG,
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
                text = "Unduhan Baru",
                style = LunaTypography.PageTitle.copy(fontSize = 18.sp),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Tempel tautan berkas langsung atau tautan sosial (Instagram, TikTok, X).",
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
                    Text("Tempel dari papan klip", color = colors.text, fontSize = 12.sp)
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
                            text = "Foto:",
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
                Text("Unduh", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = colors.muted)
            }
        },
    )
}
