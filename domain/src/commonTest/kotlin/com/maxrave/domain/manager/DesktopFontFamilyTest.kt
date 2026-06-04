package com.maxrave.domain.manager

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopFontFamilyTest {
    @Test
    fun `default desktop font prefers simplified Chinese UI text`() {
        assertEquals(DesktopFontFamily.NOTO_SANS_SC, DesktopFontFamily.DEFAULT)
    }

    @Test
    fun `normalizes unsupported font names to the default`() {
        assertEquals(DesktopFontFamily.POPPINS, DesktopFontFamily.normalize("poppins"))
        assertEquals(DesktopFontFamily.DEFAULT, DesktopFontFamily.normalize(""))
        assertEquals(DesktopFontFamily.DEFAULT, DesktopFontFamily.normalize("missing-font"))
    }

    @Test
    fun `labels preset font families for settings display`() {
        assertEquals("Noto Sans SC", DesktopFontFamily.label(DesktopFontFamily.NOTO_SANS_SC))
        assertEquals("System default", DesktopFontFamily.label(DesktopFontFamily.SYSTEM))
    }
}
