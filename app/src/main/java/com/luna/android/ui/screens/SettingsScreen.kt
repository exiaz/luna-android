package com.luna.android.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.storage.PhotoDownloadFormat
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.model.LunaUiState
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun SettingsScreen(
    uiState: LunaUiState,
    hasNotificationPermission: Boolean = true,
    onRequestNotificationPermission: () -> Unit = {},
    onSelectPhotoFormat: (PhotoDownloadFormat) -> Unit = {},
    onToggleWifiOnly: () -> Unit,
    onToggleDynamicIsland: () -> Unit,
    onToggleBackgroundClipboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val flavorLabel = FlavorCapabilities.distributionLabel

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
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
                    append("Luna ")
                    withStyle(SpanStyle(color = colors.accent)) {
                        append("settings")
                    }
                },
                style = LunaTypography.PageTitle,
                color = colors.text,
            )
            Box(
                modifier = Modifier
                    .clip(LunaShapes.Chip)
                    .background(colors.accentSoft)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = flavorLabel,
                    style = LunaTypography.Chip,
                    color = colors.accent,
                )
            }
        }

        // Engine & Storage Card
        LunaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Text(
                text = "Engine & Storage",
                style = LunaTypography.CardTitle,
                color = colors.accent,
            )
            Spacer(Modifier.height(10.dp))
            SettingInfoRow(label = "Default Folder", value = "Downloads/Luna")
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Photo Format",
                    style = LunaTypography.Body,
                    color = colors.muted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PhotoDownloadFormat.entries.forEach { format ->
                        val selected = uiState.photoFormat == format
                        Box(
                            modifier = Modifier
                                .clip(LunaShapes.Chip)
                                .background(if (selected) colors.accent else colors.tile)
                                .then(
                                    if (!selected) Modifier.border(1.dp, colors.line, LunaShapes.Chip) else Modifier
                                )
                                .clickable { onSelectPhotoFormat(format) }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = format.label,
                                style = LunaTypography.Chip,
                                color = if (selected) colors.onAccent else colors.text,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            SettingInfoRow(label = "Video Format", value = "MP4")
            Spacer(Modifier.height(8.dp))
            SettingInfoRow(label = "Max Parallel Downloads", value = "3")
            Spacer(Modifier.height(8.dp))
            SettingInfoRow(label = "Max Segments / File", value = "8 (1–16 adaptive)")
            Spacer(Modifier.height(8.dp))
            SettingInfoRow(label = "Theme", value = "Luna v3 Dark")
        }

        // Network & Notifications Card
        LunaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Text(
                text = "Battery & Notifications",
                style = LunaTypography.CardTitle,
                color = colors.accent,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !hasNotificationPermission, onClick = onRequestNotificationPermission),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Notification Permission",
                        style = LunaTypography.CardTitle,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Required for download progress and completion alerts",
                        style = LunaTypography.Meta,
                        color = colors.muted,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(LunaShapes.Chip)
                        .background(if (hasNotificationPermission) colors.okBg else colors.warnBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (hasNotificationPermission) "Granted" else "Tap to Allow",
                        style = LunaTypography.Chip,
                        color = if (hasNotificationPermission) colors.ok else colors.warn,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingSwitchRow(
                title = "Wi-Fi Only",
                subtitle = "Pause active downloads when on metered cellular",
                checked = uiState.wifiOnly,
                onCheckedChange = onToggleWifiOnly,
            )
            if (FlavorCapabilities.supportsDynamicIslandOverlay) {
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow(
                    title = "Dynamic Island Overlay (Opt-in)",
                    subtitle = "Show floating pill during active downloads (0% idle battery)",
                    checked = uiState.dynamicIslandOverlay,
                    onCheckedChange = onToggleDynamicIsland,
                )
            }
        }

        // Sideload-only Clipboard Monitor
        if (FlavorCapabilities.supportsBackgroundClipboard) {
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Text(
                    text = "Sideload Quick Grab",
                    style = LunaTypography.CardTitle,
                    color = colors.accent,
                )
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow(
                    title = "Background Clipboard Monitor",
                    subtitle = "Uses ADB / Shizuku READ_CLIPBOARD_IN_BACKGROUND (no Accessibility)",
                    checked = uiState.backgroundClipboardMonitor,
                    onCheckedChange = onToggleBackgroundClipboard,
                )
            }
        }
    }
}

@Composable
private fun SettingInfoRow(
    label: String,
    value: String,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = LunaTypography.Body,
            color = colors.muted,
        )
        Text(
            text = value,
            style = LunaTypography.Meta.copy(fontSize = LunaTypography.Body.fontSize),
            color = colors.text,
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: () -> Unit,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = LunaTypography.CardTitle,
                color = colors.text,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = LunaTypography.Meta,
                color = colors.muted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = { onCheckedChange() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.tile,
                uncheckedBorderColor = colors.line,
            ),
        )
    }
}
