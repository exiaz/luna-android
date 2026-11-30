package com.luna.android.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * Extra bottom space screens must reserve. The dock is a normal layout sibling below the content,
 * so this is zero today; kept so screens that already read it keep compiling.
 */
val LocalOverlayInsets = compositionLocalOf { PaddingValues(0.dp) }
