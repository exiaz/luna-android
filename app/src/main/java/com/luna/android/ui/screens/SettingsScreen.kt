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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.ImageBitmap
import com.luna.android.appearance.AppIcon
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.storage.FolderSettings
import com.luna.android.storage.MediaKind
import com.luna.android.storage.SocialPlatform
import com.luna.android.storage.PhotoDownloadFormat
import com.luna.android.ui.components.LocalOverlayInsets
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
    folders: FolderSettings = FolderSettings(),
    onChangeFolders: (FolderSettings) -> Unit = {},
    currentIcon: AppIcon = AppIcon.LILAC,
    customLogo: ImageBitmap? = null,
    iconNeedsRestart: Boolean = false,
    onSelectIcon: (AppIcon) -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onRestart: () -> Unit = {},
    signedInPlatforms: Set<SocialPlatform> = emptySet(),
    onSignIn: (SocialPlatform) -> Unit = {},
    onSignOut: (SocialPlatform) -> Unit = {},
    engineSupported: Boolean = false,
    engineEnabled: Boolean = false,
    engineVersion: String? = null,
    engineUpdateStatus: String? = null,
    engineUpdating: Boolean = false,
    onToggleEngine: () -> Unit = {},
    onUpdateEngine: () -> Unit = {},
    dynamicIslandEnabled: Boolean = true,
    onToggleDynamicIsland: () -> Unit = {},
    onToggleWifiOnly: () -> Unit,
    onToggleBackgroundClipboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val versionLabel = "v${com.luna.android.BuildConfig.VERSION_NAME.substringBefore('-')}"
    var editing by remember { mutableStateOf<MediaKind?>(null) }
    editing?.let { kind ->
        FolderDialog(
            kind = kind,
            current = folders.pathFor(kind),
            onDismiss = { editing = null },
            onSave = { root, sub ->
                onChangeFolders(folders.with(kind, root, sub))
                editing = null
            },
        )
    }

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
                    text = versionLabel,
                    style = LunaTypography.Chip,
                    color = colors.accent,
                )
            }
        }

        AppearanceCard(
            currentIcon = currentIcon,
            customLogo = customLogo,
            needsRestart = iconNeedsRestart,
            onSelectIcon = onSelectIcon,
            onPickPhoto = onPickPhoto,
            onRestart = onRestart,
        )

        AccountsCard(
            signedIn = signedInPlatforms,
            onSignIn = onSignIn,
            onSignOut = onSignOut,
        )

        EngineCard(
            supported = engineSupported,
            enabled = engineEnabled,
            version = engineVersion,
            updateStatus = engineUpdateStatus,
            updating = engineUpdating,
            onToggle = onToggleEngine,
            onUpdate = onUpdateEngine,
        )

        // Engine & Storage Card
        LunaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Text(
                text = "Engine & storage",
                style = LunaTypography.CardTitle,
                color = colors.accent,
            )
            Spacer(Modifier.height(10.dp))
            MediaKind.entries.forEach { kind ->
                FolderRow(kind = kind, path = folders.pathFor(kind), onChange = { editing = kind })
            }
            SettingSwitchRow(
                title = "Platform subfolders",
                subtitle = "e.g. Movies/Luna/Instagram",
                checked = folders.platformSubfolders,
                onCheckedChange = { onChangeFolders(folders.copy(platformSubfolders = !folders.platformSubfolders)) },
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Photo format",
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
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Info (read-only)",
                style = LunaTypography.Meta,
                color = colors.faint,
            )
            Spacer(Modifier.height(6.dp))
            SettingInfoRow(label = "Video format", value = "MP4")
            Spacer(Modifier.height(8.dp))
            SettingInfoRow(label = "Max parallel downloads", value = "3")
            Spacer(Modifier.height(8.dp))
            SettingInfoRow(label = "Segments per file", value = "8 (1–16 adaptive)")
        }

        // Network & Notifications Card
        LunaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Text(
                text = "Battery & notifications",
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
                        text = "Live notification permission",
                        style = LunaTypography.CardTitle,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Needed for real-time progress, speed, ETA and Live Updates on large files",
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
                        text = if (hasNotificationPermission) "Allowed" else "Tap to allow",
                        style = LunaTypography.Chip,
                        color = if (hasNotificationPermission) colors.ok else colors.warn,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingSwitchRow(
                title = "In-app Dynamic Island",
                subtitle = "Show live transfer pill while browsing other tabs",
                checked = dynamicIslandEnabled,
                onCheckedChange = onToggleDynamicIsland,
            )
            Spacer(Modifier.height(10.dp))
            SettingSwitchRow(
                title = "Wi-Fi only",
                subtitle = "Pause active downloads on mobile data",
                checked = uiState.wifiOnly,
                onCheckedChange = onToggleWifiOnly,
            )
        }

        // Quick Grab Clipboard Monitor
        if (FlavorCapabilities.supportsBackgroundClipboard) {
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Text(
                    text = "Quick grab",
                    style = LunaTypography.CardTitle,
                    color = colors.accent,
                )
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow(
                    title = "Background clipboard monitor",
                    subtitle = "Uses ADB / Shizuku READ_CLIPBOARD_IN_BACKGROUND (no Accessibility)",
                    checked = uiState.backgroundClipboardMonitor,
                    onCheckedChange = onToggleBackgroundClipboard,
                )
            }
        }
        Spacer(Modifier.height(LocalOverlayInsets.current.calculateBottomPadding() + 12.dp))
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

@Composable
private fun FolderRow(kind: MediaKind, path: String, onChange: () -> Unit) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = kind.label, style = LunaTypography.CardTitle, color = colors.text)
            Text(text = path, style = LunaTypography.Meta, color = colors.muted)
        }
        Text(text = "Change", style = LunaTypography.Chip, color = colors.accent)
    }
}

@Composable
private fun FolderDialog(
    kind: MediaKind,
    current: String,
    onDismiss: () -> Unit,
    onSave: (root: String, subfolder: String) -> Unit,
) {
    val colors = LunaTheme.colors
    val currentRoot = current.substringBefore('/')
    var root by remember { mutableStateOf(currentRoot) }
    var sub by remember { mutableStateOf(current.substringAfter('/', "")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = { Text("${kind.label} folder", style = LunaTypography.CardTitle, color = colors.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    kind.allowedRoots.forEach { option ->
                        val selected = option == root
                        Box(
                            modifier = Modifier
                                .clip(LunaShapes.Chip)
                                .background(if (selected) colors.accent else colors.tile)
                                .clickable { root = option }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = option,
                                style = LunaTypography.Chip,
                                color = if (selected) colors.onAccent else colors.text,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = sub,
                    onValueChange = { sub = it },
                    singleLine = true,
                    label = { Text("Subfolder") },
                )
                val preview = FolderSettings().with(kind, root, sub).pathFor(kind)
                Text(text = preview, style = LunaTypography.Meta, color = colors.muted)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(root, sub) }) { Text("Save", color = colors.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = colors.muted) } },
    )
}
