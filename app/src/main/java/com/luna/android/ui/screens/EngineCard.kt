package com.luna.android.ui.screens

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.luna.android.R
import com.luna.android.advanced.AdvancedQuality
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import java.util.Locale

/**
 * Advanced engine (yt-dlp) settings. When the device cannot run the engine,
 * the card shows a short "not available" note instead.
 */
@Composable
fun EngineCard(
    supported: Boolean,
    enabled: Boolean,
    version: String?,
    updateStatus: String?,
    updating: Boolean,
    onToggle: () -> Unit,
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
    selectedQuality: AdvancedQuality = AdvancedQuality.BEST,
    allowPlaylist: Boolean = false,
    onSelectQuality: (AdvancedQuality) -> Unit = {},
    onToggleAllowPlaylist: () -> Unit = {},
) {
    val colors = LunaTheme.colors
    LunaCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Text(text = stringResource(R.string.section_download_engine), style = LunaTypography.CardTitle, color = colors.accent)
        Spacer(Modifier.height(10.dp))
        EngineContent(
            supported = supported,
            enabled = enabled,
            version = version,
            updateStatus = updateStatus,
            updating = updating,
            onToggle = onToggle,
            onUpdate = onUpdate,
            selectedQuality = selectedQuality,
            allowPlaylist = allowPlaylist,
            onSelectQuality = onSelectQuality,
            onToggleAllowPlaylist = onToggleAllowPlaylist,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EngineContent(
    supported: Boolean,
    enabled: Boolean,
    version: String?,
    updateStatus: String?,
    updating: Boolean,
    onToggle: () -> Unit,
    onUpdate: () -> Unit,
    selectedQuality: AdvancedQuality = AdvancedQuality.BEST,
    allowPlaylist: Boolean = false,
    onSelectQuality: (AdvancedQuality) -> Unit = {},
    onToggleAllowPlaylist: () -> Unit = {},
) {
    val colors = LunaTheme.colors
    if (!supported) {
        Text(text = stringResource(R.string.engine_unavailable), style = LunaTypography.CardTitle, color = colors.text)
        Text(
            text = stringResource(R.string.engine_not_included),
            style = LunaTypography.Meta,
            color = colors.muted,
        )
        return
    }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(text = stringResource(R.string.label_ytdlp_engine), style = LunaTypography.CardTitle, color = colors.text)
                Text(
                    text = stringResource(R.string.engine_sources),
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onAccent,
                    checkedTrackColor = colors.accent,
                    uncheckedThumbColor = colors.muted,
                    uncheckedTrackColor = colors.tile,
                    uncheckedBorderColor = colors.line,
                ),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(text = "yt-dlp", style = LunaTypography.CardTitle, color = colors.text)
                Text(
                    text = listOfNotNull(version?.let { stringResource(R.string.engine_version, it.removePrefix("yt-dlp").trim()) }, updateStatus)
                        .joinToString(" · ")
                        .ifEmpty { stringResource(R.string.engine_first_use) },
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(colors.tile)
                    .border(1.dp, colors.line, CircleShape)
                    .clickable(enabled = !updating, role = Role.Button, onClick = onUpdate)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(if (updating) R.string.action_updating else R.string.action_update),
                    style = LunaTypography.Chip,
                    color = colors.text,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.engine_size_note),
            style = LunaTypography.Meta,
            color = colors.muted,
        )
        if (enabled) {
            Spacer(Modifier.height(10.dp))
            Text(text = stringResource(R.string.label_quality), style = LunaTypography.Body, color = colors.muted)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AdvancedQuality.entries.forEach { quality ->
                    val selected = quality == selectedQuality
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(LunaShapes.Chip)
                            .background(if (selected) colors.accent else colors.tile)
                            .then(if (selected) Modifier else Modifier.border(1.dp, colors.line, LunaShapes.Chip))
                            .clickable(role = Role.RadioButton) { onSelectQuality(quality) }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = quality.label,
                            style = LunaTypography.Chip,
                            color = if (selected) colors.onAccent else colors.text,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            val mediaType = if (selectedQuality.audioOnly) "audio" else "video"
            val format = selectedQuality.outputFormat.uppercase(Locale.ROOT)
            Text(text = "Format: $format · $mediaType", style = LunaTypography.Meta, color = colors.faint)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = stringResource(R.string.label_allow_playlists), style = LunaTypography.Body, color = colors.text)
                Switch(
                    checked = allowPlaylist,
                    onCheckedChange = { onToggleAllowPlaylist() },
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
}
