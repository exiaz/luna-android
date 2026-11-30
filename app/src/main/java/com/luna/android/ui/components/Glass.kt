package com.luna.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.luna.android.ui.theme.LunaTheme
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeChild

val LocalHazeState = compositionLocalOf<HazeState?> { null }
val LocalOverlayInsets = compositionLocalOf { PaddingValues(0.dp) }

@Composable
fun rememberLunaHazeState(): HazeState = remember { HazeState() }

fun Modifier.glassSurface(shape: Shape): Modifier = composed {
    val colors = LunaTheme.colors
    val hazeState = LocalHazeState.current
    val backdrop = if (hazeState == null) {
        Modifier.background(colors.card.copy(alpha = 0.72f))
    } else {
        Modifier.hazeChild(
            hazeState,
            shape,
            HazeDefaults.style(
                backgroundColor = colors.panel,
                tint = colors.card.copy(alpha = 0.55f),
                blurRadius = 24.dp,
                noiseFactor = 0.04f,
            ),
        )
    }
    clip(shape)
        .then(backdrop)
        .border(1.dp, colors.line, shape)
        .drawBehind {
            val highlightY = 1.5.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = 0.12f),
                start = Offset(0f, highlightY),
                end = Offset(size.width, highlightY),
                strokeWidth = 1.dp.toPx(),
            )
        }
}

@Composable
fun GlassPill(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.glassSurface(CircleShape).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
