package com.luna.android.island

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luna.android.ui.theme.LunaIcons
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import com.luna.android.ui.theme.tnum

@Composable
internal fun IslandOverlayContent(
    state: IslandState,
    callbacks: IslandCallbacks,
    animationsEnabled: Boolean,
) {
    LunaTheme {
        var expanded by remember(state.mode) { mutableStateOf(false) }
        val content: @Composable (IslandMode) -> Unit = { mode ->
            when (mode) {
                IslandMode.ACTIVE -> ActiveIsland(
                    state, callbacks, expanded, onToggleExpanded = { expanded = !expanded },
                )
                IslandMode.COMPLETE -> CompleteIsland(state, callbacks.onOpen)
                IslandMode.FAILED -> FailedIsland(state, callbacks.onOpen, callbacks.onRetry)
                IslandMode.HIDDEN -> Unit
            }
        }
        if (animationsEnabled) {
            Box(modifier = Modifier.animateContentSize(tween(durationMillis = 160))) {
                Crossfade(
                    targetState = state.mode,
                    animationSpec = tween(durationMillis = 120),
                    content = content,
                )
            }
        } else {
            content(state.mode)
        }
    }
}

@Composable
private fun ActiveIsland(
    state: IslandState,
    callbacks: IslandCallbacks,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    val colors = LunaTheme.colors
    val progress = if (state.progress.isFinite()) state.progress.coerceIn(0f, 1f) else 0f
    if (expanded) {
        Column(
            modifier = Modifier
                .width(340.dp)
                .islandSurface(28)
                .clickable(onClickLabel = "Collapse", onClick = onToggleExpanded)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                state.title, color = colors.text, style = LunaTypography.CardTitle,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (state.subtitle.isNotBlank()) {
                Text(
                    state.subtitle, color = colors.muted, style = LunaTypography.Body,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = colors.accent,
                trackColor = colors.tile,
            )
            Row(
                modifier = Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IslandAction(
                    icon = if (state.paused) Icons.Rounded.PlayArrow else LunaIcons.Pause,
                    label = if (state.paused) "Resume" else "Pause",
                    onClick = callbacks.onTogglePause,
                )
                IslandAction(Icons.Rounded.Close, "Cancel", callbacks.onCancel)
            }
        }
    } else {
        Row(
            modifier = Modifier
                .size(width = 236.dp, height = 40.dp)
                .islandSurface(20)
                .clickable(onClickLabel = "Expand", onClick = onToggleExpanded)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                progress = progress,
                modifier = Modifier.size(24.dp),
                color = colors.accent,
                trackColor = colors.tile,
                strokeWidth = 3.dp,
            )
            Text(
                text = if (state.paused) "Paused" else state.speedLabel,
                modifier = Modifier.weight(1f),
                color = colors.text,
                style = LunaTypography.CardTitle.tnum(),
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun IslandAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(colors.tile)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = colors.text)
    }
}

@Composable
private fun CompleteIsland(state: IslandState, onOpen: () -> Unit) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier
            .width(330.dp)
            .heightIn(min = 60.dp)
            .islandSurface(30)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(32.dp).background(colors.ok, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.panel)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text("Done", color = colors.text, style = LunaTypography.CardTitle)
            Text(
                text = listOf(state.title, state.subtitle).filter { it.isNotBlank() }.joinToString(" \u00B7 "),
                color = colors.muted,
                style = LunaTypography.Meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .background(colors.accent)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Open", color = colors.onAccent, style = LunaTypography.CardTitle)
        }
    }
}

@Composable
private fun FailedIsland(state: IslandState, onOpen: () -> Unit, onRetry: () -> Unit) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier
            .width(330.dp)
            .heightIn(min = 60.dp)
            .islandSurface(30)
            .clickable(onClickLabel = "Open Luna", onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(32.dp).background(colors.err, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = colors.panel)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text("Failed", color = colors.text, style = LunaTypography.CardTitle)
            Text(
                text = listOf(state.title, state.subtitle).filter { it.isNotBlank() }.joinToString(" · "),
                color = colors.muted,
                style = LunaTypography.Meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.canRetry) {
            Box(
                modifier = Modifier
                    .widthIn(min = 48.dp)
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Retry", color = colors.onAccent, style = LunaTypography.CardTitle)
            }
        }
    }
}

@Composable
private fun Modifier.islandSurface(radius: Int): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    val colors = LunaTheme.colors
    return clip(shape).background(colors.island).border(1.dp, colors.islandEdge, shape)
}
