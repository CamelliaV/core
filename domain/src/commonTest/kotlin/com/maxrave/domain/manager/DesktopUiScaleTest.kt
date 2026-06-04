package com.maxrave.domain.manager

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopUiScaleTest {
    @Test
    fun `default desktop ui scale is 150 percent`() {
        assertEquals(1.5f, DesktopUiScale.DEFAULT)
    }

    @Test
    fun `normalizes scale to supported desktop range`() {
        assertEquals(DesktopUiScale.MIN, DesktopUiScale.normalize(0.5f))
        assertEquals(1.25f, DesktopUiScale.normalize(1.25f))
        assertEquals(DesktopUiScale.MAX, DesktopUiScale.normalize(3.0f))
    }

    @Test
    fun `parses decimal and percent scale values`() {
        assertEquals(1.5f, DesktopUiScale.parse("1.5"))
        assertEquals(1.5f, DesktopUiScale.parse("150"))
        assertEquals(1.5f, DesktopUiScale.parse("150%"))
    }

    @Test
    fun `rejects invalid scale values`() {
        assertNull(DesktopUiScale.parse(""))
        assertNull(DesktopUiScale.parse("large"))
        assertNull(DesktopUiScale.parse("NaN"))
    }

    @Test
    fun `formats scale as whole percent`() {
        assertEquals("150%", DesktopUiScale.format(1.5f))
    }
}
