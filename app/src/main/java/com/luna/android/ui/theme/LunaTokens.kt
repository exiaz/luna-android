package com.luna.android.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class LunaColors(
    val ground: Color = Color(0xFF070609),
    val panel: Color = Color(0xFF0E0B0F),
    val card: Color = Color(0xFF110E13),
    val tile: Color = Color(0xFF1C181E),
    val hover: Color = Color(0xFF251F28),
    val line: Color = Color(0x14FFFFFF),
    val rule: Color = Color(0x12FFFFFF),
    val accent: Color = Color(0xFFD8B4E8),
    val accent2: Color = Color(0xFFBB89D2),
    val onAccent: Color = Color(0xFF1A0F1F),
    val accentSoft: Color = Color(0x29D8B4E8),
    val text: Color = Color(0xFFF5F1F7),
    val muted: Color = Color(0xFFBFB6C3),
    val faint: Color = Color(0xFF9C91A1),
    val photo: Color = Color(0xFFA9D0FA),
    val ok: Color = Color(0xFF6FE0A0),
    val okBg: Color = Color(0xFF163323),
    val warn: Color = Color(0xFFF0CE85),
    val warnBg: Color = Color(0xFF33291A),
    val err: Color = Color(0xFFEF8197),
    val errBg: Color = Color(0xFF3A1D24),
    val island: Color = Color(0xFF050407),
    val islandEdge: Color = Color(0x3DD8B4E8),
)

object LunaShapes {
    val Card = RoundedCornerShape(20.dp)
    val Tile = RoundedCornerShape(14.dp)
    val Control = RoundedCornerShape(12.dp)
    val Inner = RoundedCornerShape(10.dp)
    val Chip = RoundedCornerShape(8.dp)
}

val LocalLunaColors = staticCompositionLocalOf { LunaColors() }
