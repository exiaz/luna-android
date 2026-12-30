package com.luna.android.ui.screens

import android.app.AppOpsManager
import android.os.Build
import android.os.Process
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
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
import com.luna.android.R
import com.luna.android.advanced.AdvancedQuality
import com.luna.android.appearance.AppIcon
import com.luna.android.mornye.MornyeEngineState
import com.luna.android.mornye.MornyeLinkDevice
import com.luna.android.mornye.MornyeLinkStatus
import com.luna.android.mornye.MornyePairingInfo
import com.luna.android.storage.FolderSettings
import com.luna.android.storage.MediaKind
import com.luna.android.storage.PhotoDownloadFormat
import com.luna.android.storage.SocialPlatform
import com.luna.android.ui.components.LocalOverlayInsets
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.components.openBatterySettings
import com.luna.android.ui.components.rememberIgnoringBatteryOptimizations
import com.luna.android.ui.model.LunaUiState
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import com.luna.android.update.AppUpdateRow
import java.util.Locale
import okhttp3.OkHttpClient

private enum class BadgeTone { NEUTRAL, OK, WARN, ACCENT }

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
    updateClient: OkHttpClient? = null,
) {
    val colors = LunaTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val versionLabel = "v${com.luna.android.BuildConfig.VERSION_NAME.substringBefore('-')}"
    var editing by remember { mutableStateOf<MediaKind?>(null) }
    var expandedSection by rememberSaveable { mutableStateOf<String?>(null) }

    fun toggleSection(key: String) {
        expandedSection = if (expandedSection == key) null else key
    }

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

    val ignoringBatteryOptimizations = rememberIgnoringBatteryOptimizations()

    val appOp = "android:read_clipboard_in_background"
    val bgClipboardPermGranted = runCatching {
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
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

        if (updateClient != null) AppUpdateRow(updateClient)

        // 1. Icon & custom logo
        SettingsDropdownSection(
            title = stringResource(R.string.section_appearance),
            summary = if (customLogo != null) stringResource(R.string.custom_gallery_photo) else stringResource(R.string.icon_preset, currentIcon.label),
            badge = if (iconNeedsRestart) stringResource(R.string.action_restart) else currentIcon.label,
            badgeTone = if (iconNeedsRestart) BadgeTone.WARN else BadgeTone.NEUTRAL,
            expanded = expandedSection == "appearance",
            onToggle = { toggleSection("appearance") },
        ) {
            AppearanceContent(
                currentIcon = currentIcon,
                customLogo = customLogo,
                needsRestart = iconNeedsRestart,
                onSelectIcon = onSelectIcon,
                onPickPhoto = onPickPhoto,
                onRestart = onRestart,
            )
        }

        // 2. Accounts
        val accountsSummary = if (signedInPlatforms.isEmpty()) {
            stringResource(R.string.accounts_summary)
        } else {
            signedInPlatforms.joinToString(", ") { it.label }
        }
        SettingsDropdownSection(
            title = stringResource(R.string.section_accounts),
            summary = accountsSummary,
            badge = "${signedInPlatforms.size}/${SocialPlatform.entries.size}",
            badgeTone = if (signedInPlatforms.isNotEmpty()) BadgeTone.OK else BadgeTone.NEUTRAL,
            expanded = expandedSection == "accounts",
            onToggle = { toggleSection("accounts") },
        ) {
            AccountsContent(
                signedIn = signedInPlatforms,
                onSignIn = onSignIn,
                onSignOut = onSignOut,
            )
        }

        // 3. Download engine (yt-dlp)
        val engineSummary = when {
            !engineSupported -> stringResource(R.string.engine_na_device)
            engineEnabled -> "${selectedQuality.label} · ${selectedQuality.outputFormat.uppercase(Locale.ROOT)}" +
                (if (allowPlaylist) " · ${stringResource(R.string.engine_playlists)}" else "")
            else -> stringResource(R.string.engine_disabled)
        }
        SettingsDropdownSection(
            title = stringResource(R.string.section_download_engine),
            summary = engineSummary,
            badge = when {
                !engineSupported -> "N/A"
                engineEnabled -> stringResource(R.string.state_on)
                else -> stringResource(R.string.state_off)
            },
            badgeTone = if (engineSupported && engineEnabled) BadgeTone.OK else BadgeTone.NEUTRAL,
            expanded = expandedSection == "ytdlp",
            onToggle = { toggleSection("ytdlp") },
        ) {
            EngineContent(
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
        }

        // 4. Mornye Music Engine
        if (mornyeSupported) {
            val mornyeSummary = buildString {
                append(
                    when (mornyeState) {
                        MornyeEngineState.ACTIVE -> stringResource(R.string.music_engine_active)
                        MornyeEngineState.IDLE -> stringResource(R.string.engine_idle)
                        MornyeEngineState.UNAVAILABLE -> stringResource(R.string.state_unavailable)
                    },
                )
                append(" · ")
                append(if (mornyeLinkStatus.running) stringResource(R.string.link_port, mornyeLinkStatus.port.toString()) else stringResource(R.string.link_off))
            }
            SettingsDropdownSection(
                title = stringResource(R.string.section_music_engine),
                summary = mornyeSummary,
                badge = when (mornyeState) {
                    MornyeEngineState.ACTIVE -> stringResource(R.string.state_active)
                    MornyeEngineState.IDLE -> stringResource(R.string.state_idle)
                    MornyeEngineState.UNAVAILABLE -> stringResource(R.string.state_off)
                },
                badgeTone = if (mornyeState == MornyeEngineState.ACTIVE) BadgeTone.OK else BadgeTone.NEUTRAL,
                expanded = expandedSection == "mornye",
                onToggle = { toggleSection("mornye") },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mornye_engine_version, com.luna.android.BuildConfig.MORNYE_VERSION) + " · " + when (mornyeState) {
                            MornyeEngineState.ACTIVE -> stringResource(R.string.mornye_running)
                            MornyeEngineState.IDLE -> "${stringResource(R.string.engine_idle)} · LGPL-3.0"
                            MornyeEngineState.UNAVAILABLE -> stringResource(R.string.state_unavailable)
                        },
                        style = LunaTypography.Meta,
                        color = colors.muted,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenMornyeExtensions) {
                        Text(stringResource(R.string.ext_many), color = colors.accent)
                    }
                }
                Spacer(Modifier.height(4.dp))
                SettingSwitchRow(
                    title = "Mornye Link",
                    subtitle = if (mornyeLinkStatus.running) stringResource(R.string.link_listening, mornyeLinkStatus.port.toString()) else stringResource(R.string.link_pair),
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
                                Text(stringResource(R.string.pairing_pin), style = LunaTypography.Meta, color = colors.muted)
                                Text(
                                    text = mornyePairingInfo.pin,
                                    style = LunaTypography.PageTitle.copy(fontSize = 22.sp, letterSpacing = 4.sp),
                                    color = colors.accent,
                                )
                            }
                        }
                    } else {
                        TextButton(onClick = onBeginMornyePairing) {
                            Text(stringResource(R.string.pairing_generate), color = colors.accent)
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
                                    if (dev.connected) stringResource(R.string.state_connected) else stringResource(R.string.state_paired),
                                    style = LunaTypography.Meta,
                                    color = if (dev.connected) colors.ok else colors.muted,
                                )
                            }
                            TextButton(onClick = { onRevokeMornyeDevice(dev.deviceId) }) {
                                Text(stringResource(R.string.action_revoke), color = colors.err)
                            }
                        }
                    }
                }
            }
        }

        // 5. Storage & speed
        val storageSummary = buildString {
            append(uiState.photoFormat.label)
            append(" · " + stringResource(R.string.storage_summary, uiState.maxParallelDownloads, uiState.segmentsPerFile))
            if (uiState.speedLimitEnabled) append(" · ${uiState.speedLimitMbps} MB/s")
        }
        SettingsDropdownSection(
            title = stringResource(R.string.section_engine_storage),
            summary = storageSummary,
            badge = if (folders.platformSubfolders) stringResource(R.string.badge_subfolders) else null,
            badgeTone = BadgeTone.NEUTRAL,
            expanded = expandedSection == "storage",
            onToggle = { toggleSection("storage") },
        ) {
            MediaKind.entries.forEach { kind ->
                FolderRow(kind = kind, path = folders.pathFor(kind), onChange = { editing = kind })
            }
            Spacer(Modifier.height(4.dp))
            SettingSwitchRow(
                title = stringResource(R.string.platform_subfolders),
                subtitle = stringResource(R.string.platform_subfolders_sub),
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
                                if (!selected) Modifier.border(1.dp, colors.line, LunaShapes.Chip) else Modifier,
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
                subtitle = stringResource(R.string.speed_limit_sub),
                checked = uiState.speedLimitEnabled,
                onCheckedChange = onToggleSpeedLimit,
            )
            if (uiState.speedLimitEnabled) {
                Spacer(Modifier.height(8.dp))
                SettingNumberOptions(
                    label = stringResource(R.string.label_download_speed),
                    options = listOf(2, 5, 10, 20),
                    selected = uiState.speedLimitMbps,
                    onSelect = onSelectSpeedLimitMbps,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.rule))
            Spacer(Modifier.height(10.dp))
            SettingInfoRow(label = stringResource(R.string.label_video_format), value = "MP4")
        }

        // 6. Battery & notifications
        val notifNeedsAttention = !hasNotificationPermission || !ignoringBatteryOptimizations
        val notifSummary = buildList {
            add(if (liveNotificationEnabled) stringResource(R.string.sum_live_on) else stringResource(R.string.sum_live_off))
            if (dynamicIslandEnabled) add(stringResource(R.string.sum_island))
            if (uiState.wifiOnly) add(stringResource(R.string.label_wifi_only))
        }.joinToString(" · ")
        SettingsDropdownSection(
            title = stringResource(R.string.section_battery_notifications),
            summary = notifSummary,
            badge = if (notifNeedsAttention) stringResource(R.string.badge_check) else stringResource(R.string.badge_ready),
            badgeTone = if (notifNeedsAttention) BadgeTone.WARN else BadgeTone.OK,
            expanded = expandedSection == "notifications",
            onToggle = { toggleSection("notifications") },
        ) {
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
                        text = stringResource(R.string.live_permission_sub),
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
                subtitle = stringResource(R.string.island_sub),
                checked = dynamicIslandEnabled,
                onCheckedChange = onToggleDynamicIsland,
            )
            Spacer(Modifier.height(10.dp))
            SettingSwitchRow(
                title = stringResource(R.string.label_wifi_only),
                subtitle = stringResource(R.string.wifi_only_sub),
                checked = uiState.wifiOnly,
                onCheckedChange = onToggleWifiOnly,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !ignoringBatteryOptimizations) {
                        openBatterySettings(context)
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

        // 7. Quick grab clipboard monitor
        SettingsDropdownSection(
            title = stringResource(R.string.section_quick_grab),
            summary = if (bgClipboardPermGranted) stringResource(R.string.clip_ready) else stringResource(R.string.clip_needs_adb),
            badge = when {
                bgClipboardPermGranted && uiState.backgroundClipboardMonitor -> stringResource(R.string.state_active)
                bgClipboardPermGranted -> stringResource(R.string.badge_ready)
                else -> "ADB"
            },
            badgeTone = if (bgClipboardPermGranted) BadgeTone.OK else BadgeTone.WARN,
            expanded = expandedSection == "quick_grab",
            onToggle = { toggleSection("quick_grab") },
        ) {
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
                        .background(if (bgClipboardPermGranted) colors.okBg else colors.warnBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (bgClipboardPermGranted) stringResource(R.string.permission_granted) else stringResource(R.string.needs_adb),
                        style = LunaTypography.Chip,
                        color = if (bgClipboardPermGranted) colors.ok else colors.warn,
                    )
                }
                if (!bgClipboardPermGranted) {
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
                            text = stringResource(if (copiedAdb) R.string.action_copied else R.string.action_copy),
                            style = LunaTypography.Chip,
                            color = colors.accent,
                        )
                    }
                }
            }
            if (!bgClipboardPermGranted) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = adbCmd,
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
            }
        }

        Spacer(Modifier.height(LocalOverlayInsets.current.calculateBottomPadding() + 12.dp))
    }
}

@Composable
private fun SettingsDropdownSection(
    title: String,
    summary: String,
    badge: String?,
    badgeTone: BadgeTone,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LunaTheme.colors
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "settings_chevron",
    )
    LunaCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (expanded) colors.accent.copy(alpha = 0.45f) else colors.line,
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = LunaTypography.CardTitle.copy(fontSize = 15.sp),
                    color = if (expanded) colors.accent else colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summary,
                    style = LunaTypography.Meta,
                    color = colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!badge.isNullOrBlank()) {
                    val (bg, fg) = when (badgeTone) {
                        BadgeTone.OK -> colors.okBg to colors.ok
                        BadgeTone.WARN -> colors.warnBg to colors.warn
                        BadgeTone.ACCENT -> colors.accentSoft to colors.accent
                        BadgeTone.NEUTRAL -> colors.tile to colors.muted
                    }
                    Box(
                        modifier = Modifier
                            .clip(LunaShapes.Chip)
                            .background(bg)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(text = badge, style = LunaTypography.Chip, color = fg)
                    }
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (expanded) colors.accentSoft else colors.tile),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (expanded) stringResource(R.string.action_collapse) else stringResource(R.string.action_expand),
                        tint = if (expanded) colors.accent else colors.muted,
                        modifier = Modifier.size(18.dp).rotate(chevronRotation),
                    )
                }
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(1.dp)
                        .background(colors.rule),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                    content = content,
                )
            }
        }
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
                    .heightIn(min = 44.dp)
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
            Text(text = stringResource(kind.labelRes()), style = LunaTypography.CardTitle, color = colors.text)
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
        title = { Text(stringResource(R.string.folder_title, stringResource(kind.labelRes())), style = LunaTypography.CardTitle, color = colors.text) },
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
                    label = { Text(stringResource(R.string.label_subfolder)) },
                )
                val preview = FolderSettings().with(kind, root, sub).pathFor(kind)
                Text(text = preview, style = LunaTypography.Meta, color = colors.muted)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(root, sub) }) { Text(stringResource(R.string.action_save), color = colors.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), color = colors.muted) } },
    )
}

private fun MediaKind.labelRes(): Int = when (this) {
    MediaKind.VIDEO -> R.string.cat_video
    MediaKind.PHOTO -> R.string.cat_photos
    MediaKind.AUDIO -> R.string.sticker_pick_audio
    MediaKind.FILE -> R.string.cat_files
}
