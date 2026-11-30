package com.luna.android.island

import android.content.Context

object IslandOverlayProvider {
    fun isAvailable(context: Context): Boolean = false

    fun create(context: Context, callbacks: IslandCallbacks): IslandOverlay = object : IslandOverlay {
        override fun update(state: IslandState) = Unit
        override fun hide() = Unit
        override fun release() = Unit
    }
}
