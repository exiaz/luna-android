package com.luna.android.ui.screens

import android.app.AppOpsManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.ImageBitmap
import com.luna.android.R
import com.luna.android.advanced.AdvancedQuality
import com.luna.android.appearance.AppIcon
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.mornye.MornyeEngineState
import com.luna.android.mornye.MornyeLinkDevice
import com.luna.android.mornye.MornyeLinkStatus
import com.luna.android.mornye.MornyePairingInfo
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
    mornyeSupported: Boolean = false,
    mornyeState: MornyeEngineState = MornyeEngineState.UNAVAILABLE,
    mornyeVersion: String = "",
    mornyeUpdateStatus: String? = null,
    mornyeCheckingUpdate: Boolean = false,
    hasMornyeUpdate: Boolean = false,
    onCheckMornyeUpdate: () -> Unit = {},
    onDownloadMornyeUpdate: () -> Unit = {},
    mornyeLinkStatus: MornyeLinkStatus = MornyeLinkStatus(),
    mornyePairingInfo: MornyePairingInfo? = null,
    mornyeLinkDevices: List<MornyeLinkDevice> = emptyList(),
    onOpenMornyeExtensions: () -> Unit = {},
    onToggleMornyeLink: () -> Unit = {},
    onBeginMornyePairing: () -> Unit = {},
    onRevokeMornyeDevice: (String) -> Unit = {},
    dynamicIslandEnabled: Boolean = true,
    onToggleDynamicIsland: () -> Unit = {},
    liveNotificationEnabled: Boolean = true,
    onToggleLiveNotification: () -> Unit = {},
    onToggleWifiOnly: () -> Unit,
    onToggleBackgroundClipboard: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleSpeedLimit: () -> Unit = {},
    onSelectSpeedLimitMbps: (Int) -> Unit = {},
    onSelectMaxParallel: (Int) -> Unit = {},
    onSelectSegmentsPerFile: (Int) -> Unit = {},
    selectedQuality: AdvancedQuality = AdvancedQuality.BEST,
    allowPlaylist: Boolean = false,
    onSelectQuality: (AdvancedQuality) -> Unit = {},
    onToggleAllowPlaylist: () -> Unit = {},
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
            val titlePrefix = stringResource(R.string.settings_title_prefix)
            val titleAccent = stringResource(R.string.settings_title_accent)
            Text(
                text = buildAnnotatedString {
                    append(titlePrefix)
                    append(' ')
                    withStyle(SpanStyle(color = colors.accent)) {
                        append(titleAccent)
                    }
                },
                style = LunaTypography.PageTitle.copy(fontSize = 28.sp, lineHeight = 31.sp),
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
            selectedQuality = selectedQuality,
            allowPlaylist = allowPlaylist,
            onSelectQuality = onSelectQuality,
            onToggleAllowPlaylist = onToggleAllowPlaylist,
        )

        if (mornyeSupported) {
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
                        Text("Mornye Engine", style = LunaTypography.CardTitle, color = colors.accent)
                        if (mornyeVersion.isNotBlank()) {
                            Text(
                                stringResource(R.string.mornye_engine_version, mornyeVersion),
                                style = LunaTypography.Meta,
                                color = colors.muted,
                            )
                        }
                        Text(
                            text = when (mornyeState) {
                                MornyeEngineState.ACTIVE -> "Sidecar active · libluna_mornye.so"
                                MornyeEngineState.IDLE -> "Idle · 0 MB · LGPL-3.0"
                                MornyeEngineState.UNAVAILABLE -> "Unavailable"
                            },
                            style = LunaTypography.Meta,
                            color = colors.muted,
                        )
                    }
                    TextButton(onClick = onOpenMornyeExtensions) {
                        Text("Extensions", color = colors.accent)
                    }
                }
                mornyeUpdateStatus?.let {
                    Text(it, style = LunaTypography.Meta, color = colors.muted)
                }
                Row {
                    TextButton(onClick = onCheckMornyeUpdate, enabled = !mornyeCheckingUpdate) {
                        Text(stringResource(
                            if (mornyeCheckingUpdate) R.string.mornye_update_checking else R.string.mornye_update_check,
                        ))
                    }
                    if (hasMornyeUpdate) {
                        TextButton(onClick = onDownloadMornyeUpdate) {
                            Text(stringResource(R.string.mornye_update_download))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow(
                    title = "Mornye Link",
                    subtitle = if (mornyeLinkStatus.running) "Listening on port ${mornyeLinkStatus.port}" else "Pair with Luna Desktop",
                    checked = mornyeLinkStatus.running,
                    onCheckedChange = { onToggleMornyeLink() },
                )
                if (mornyeLinkStatus.running) {
                    Spacer(Modifier.height(6.dp))
                    if (mornyePairingInfo != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(LunaShapes.Tile)
                                .background(colors.panel)
                                .border(1.dp, colors.accent, LunaShapes.Tile)
                                .padding(10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Pairing PIN", style = LunaTypography.Meta, color = colors.muted)
                                Text(
                                    text = mornyePairingInfo.pin,
                                    style = LunaTypography.PageTitle.copy(fontSize = 22.sp, letterSpacing = 4.sp),
                                    color = colors.accent,
                                )
                            }
                        }
                    } else {
                        TextButton(onClick = onBeginMornyePairing) {
                            Text("Generate Pairing PIN", color = colors.accent)
                        }
                    }
                    mornyeLinkDevices.forEach { dev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, style = LunaTypography.CardTitle.copy(fontSize = 13.sp), color = colors.text)
                                Text(
                                    if (dev.connected) "Connected" else "Paired",
                                    style = LunaTypography.Meta,
                                    color = if (dev.connected) colors.ok else colors.muted,
                                )
                            }
                            TextButton(onClick = { onRevokeMornyeDevice(dev.deviceId) }) {
                                Text("Revoke", color = colors.err)
                            }
                        }
                    }
                }
            }
        }

        // Engine & Storage Card
        LunaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Text(
                text = stringResource(R.string.section_engine_storage),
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
            Text(
                text = stringResource(R.string.label_photo_format),
                style = LunaTypography.Body,
                color = colors.muted,
            )
            Spacer(Modifier.height(6.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PhotoDownloadFormat.entries.forEach { format ->
                    val selected = uiState.photoFormat == format
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(LunaShapes.Chip)
                            .background(if (selected) colors.accent else colors.tile)
                            .then(
                                if (!selected) Modifier.border(1.dp, colors.line, LunaShapes.Chip) else Modifier
                            )
                            .selectable(selected = selected, role = Role.RadioButton) { onSelectPhotoFormat(format) }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = format.label,
                            style = LunaTypography.Chip,
                            color = if (selected) colors.onAccent else colors.text,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingNumberOptions(
                label = stringResource(R.string.label_parallel_downloads),
                options = listOf(1, 2, 3, 4, 5),
                selected = uiState.maxParallelDownloads,
                onSelect = onSelectMaxParallel,
            )
            Spacer(Modifier.height(8.dp))
            SettingNumberOptions(
                label = stringResource(R.string.label_segments_per_file),
                options = listOf(4, 8, 12, 16),
                selected = uiState.segmentsPerFile,
                onSelect = onSelectSegmentsPerFile,
            )
            Spacer(Modifier.height(8.dp))
            SettingSwitchRow(
                title = stringResource(R.string.label_speed_limit),
                subtitle = "Set a maximum download speed",
                checked = uiState.speedLimitEnabled,
                onCheckedChange = onToggleSpeedLimit,
            )
            if (uiState.speedLimitEnabled) {
                Spacer(Modifier.height(8.dp))
                SettingNumberOptions(
                    label = "Download speed (MB/s)",
                    options = listOf(2, 5, 10, 20),
                    selected = uiState.speedLimitMbps,
                    onSelect = onSelectSpeedLimitMbps,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.rule),
            )
            Spacer(Modifier.height(10.dp))
            SettingInfoRow(label = "Video format", value = "MP4")
        }

        // Network & Notifications Card
        val batteryContext = LocalContext.current
        val ignoringBatteryOptimizations = remember(batteryContext) {
            runCatching {
                batteryContext.getSystemService(PowerManager::class.java)
                    ?.isIgnoringBatteryOptimizations(batteryContext.packageName) == true
            }.getOrDefault(true)
        }
        LunaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Text(
                text = stringResource(R.string.section_battery_notifications),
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
                        text = stringResource(R.string.label_live_notification),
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
                        text = stringResource(if (hasNotificationPermission) R.string.status_allowed else R.string.status_tap_to_allow),
                        style = LunaTypography.Chip,
                        color = if (hasNotificationPermission) colors.ok else colors.warn,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingSwitchRow(
                title = stringResource(R.string.label_live_notification_toggle),
                subtitle = stringResource(R.string.subtitle_live_notification_toggle),
                checked = liveNotificationEnabled,
                onCheckedChange = onToggleLiveNotification,
            )
            Spacer(Modifier.height(10.dp))
            SettingSwitchRow(
                title = stringResource(R.string.label_dynamic_island),
                subtitle = "Show live transfer pill while browsing other tabs",
                checked = dynamicIslandEnabled,
                onCheckedChange = onToggleDynamicIsland,
            )
            Spacer(Modifier.height(10.dp))
            SettingSwitchRow(
                title = stringResource(R.string.label_wifi_only),
                subtitle = "Pause active downloads on mobile data",
                checked = uiState.wifiOnly,
                onCheckedChange = onToggleWifiOnly,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !ignoringBatteryOptimizations) {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { batteryContext.startActivity(intent) }.onFailure {
                            val appIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", batteryContext.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { batteryContext.startActivity(appIntent) }
                        }
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.label_battery_unrestricted),
                        style = LunaTypography.CardTitle,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.subtitle_battery_unrestricted),
                        style = LunaTypography.Meta,
                        color = colors.muted,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(LunaShapes.Chip)
                        .background(if (ignoringBatteryOptimizations) colors.okBg else colors.warnBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (ignoringBatteryOptimizations) R.string.status_unrestricted else R.string.status_optimized,
                        ),
                        style = LunaTypography.Chip,
                        color = if (ignoringBatteryOptimizations) colors.ok else colors.warn,
                    )
                }
            }
        }

        // Quick Grab Clipboard Monitor
        if (FlavorCapabilities.supportsBackgroundClipboard) {
            val context = LocalContext.current
            val clipboard = LocalClipboardManager.current
            val appOp = "android:read_clipboard_in_background"
            val permissionGranted = runCatching {
                val appOps = context.getSystemService(AppOpsManager::class.java)
                val uid = Process.myUid()
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOps?.unsafeCheckOpNoThrow(appOp, uid, context.packageName)
                } else {
                    appOps?.checkOpNoThrow(appOp, uid, context.packageName)
                }
                mode == AppOpsManager.MODE_ALLOWED
            }.getOrDefault(false)
            val adbCmd = "adb shell appops set ${context.packageName} READ_CLIPBOARD_IN_BACKGROUND allow"
            var copiedAdb by remember { mutableStateOf(false) }
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.section_quick_grab),
                    style = LunaTypography.CardTitle,
                    color = colors.accent,
                )
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow(
                    title = stringResource(R.string.label_bg_clipboard),
                    subtitle = stringResource(R.string.subtitle_bg_clipboard_no_adb),
                    checked = uiState.backgroundClipboardMonitor,
                    onCheckedChange = onToggleBackgroundClipboard,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(LunaShapes.Chip)
                            .background(if (permissionGranted) colors.okBg else colors.warnBg)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = if (permissionGranted) "Permission granted" else "Needs ADB / Shizuku",
                            style = LunaTypography.Chip,
                            color = if (permissionGranted) colors.ok else colors.warn,
                        )
                    }
                    if (!permissionGranted) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clip(LunaShapes.Chip)
                                .background(colors.tile)
                                .border(1.dp, colors.line, LunaShapes.Chip)
                                .clickable {
                                    clipboard.setText(AnnotatedString(adbCmd))
                                    copiedAdb = true
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (copiedAdb) "Copied" else stringResource(R.string.action_copy),
                                style = LunaTypography.Chip,
                                color = colors.accent,
                            )
                        }
                    }
                }
                if (!permissionGranted) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = adbCmd,
                        style = LunaTypography.Meta,
                        color = colors.muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(LocalOverlayInsets.current.calculateBottomPadding() + 12.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingNumberOptions(
    label: String,
    options: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = LunaTheme.colors
    Text(text = label, style = LunaTypography.Body, color = colors.muted)
    Spacer(Modifier.height(4.dp))
    FlowRow(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .clip(LunaShapes.Chip)
                    .background(if (isSelected) colors.accent else colors.tile)
                    .then(if (isSelected) Modifier else Modifier.border(1.dp, colors.line, LunaShapes.Chip))
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) })
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.toString(),
                    style = LunaTypography.Chip,
                    color = if (isSelected) colors.onAccent else colors.text,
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
            Text(
                text = path,
                style = LunaTypography.Meta,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(text = stringResource(R.string.action_change), style = LunaTypography.Chip, color = colors.accent)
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
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    kind.allowedRoots.forEach { option ->
                        val selected = option == root
                        Box(
                            modifier = Modifier
                                .clip(LunaShapes.Chip)
                                .background(if (selected) colors.accent else colors.tile)
                                .clickable { root = option }
                                .heightIn(min = 40.dp)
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
