package com.luna.android.appearance

import org.junit.Assert.assertEquals
import org.junit.Test

class AppIconTest {
    @Test
    fun launcherPresetsHaveUniqueAliasesAndStartWithLilac() {
        val icons = AppIcon.values()

        assertEquals(3, icons.size)
        assertEquals(icons.size, icons.map { it.aliasName }.toSet().size)
        assertEquals(AppIcon.LILAC, icons.first())
    }

    @Test
    fun aliasClassNamesUseTheNamespaceNotTheApplicationId() {
        assertEquals("com.luna.android.icon.IconLilac", AppIconSwitcher.aliasClassName(AppIcon.LILAC))
        assertEquals("com.luna.android.icon.IconGlow", AppIconSwitcher.aliasClassName(AppIcon.GLOW))
    }
}
