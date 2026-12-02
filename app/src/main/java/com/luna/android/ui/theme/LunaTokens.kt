package com.luna.android.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class LunaColors(
    val ground: Color = Color(0xFF16171A),
    val panel: Color = Color(0xFF1D1E22),
    val card: Color = Color(0xFF26282E),
    val tile: Color = Color(0xFF2D3038),
    val hover: Color = Color(0xFF353944),
    val line: Color = Color(0x26FFFFFF),
    val rule: Color = Color(0x1AFFFFFF),
    val accent: Color = Color(0xFFD3F569),
    val accent2: Color = Color(0xFFB8E246),
    val onAccent: Color = Color(0xFF141C0B),
    val accentSoft: Color = Color(0x26D3F569),
    val cobaltStart: Color = Color(0xFF3B52D4),
    val cobaltEnd: Color = Color(0xFF2D40B0),
    val text: Color = Color(0xFFFAF9F5),
    val muted: Color = Color(0xFFD0D4D9),
    val faint: Color = Color(0xFF9EA4AE),
    val photo: Color = Color(0xFFA9D0FA),
    val ok: Color = Color(0xFF6FE0A0),
    val okBg: Color = Color(0xFF163323),
    val warn: Color = Color(0xFFF0CE85),
    val warnBg: Color = Color(0xFF33291A),
    val err: Color = Color(0xFFEF8197),
    val errBg: Color = Color(0xFF3A1D24),
    val island: Color = Color(0xEB0A0B0E),
    val islandEdge: Color = Color(0x33FFFFFF),
)

object LunaShapes {
    val Card = RoundedCornerShape(22.dp)
    val Tile = RoundedCornerShape(16.dp)
    val Control = RoundedCornerShape(24.dp)
    val Inner = RoundedCornerShape(12.dp)
    val Chip = RoundedCornerShape(14.dp)
}

val LocalLunaColors = staticCompositionLocalOf { LunaColors() }
