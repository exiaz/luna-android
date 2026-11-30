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
}
