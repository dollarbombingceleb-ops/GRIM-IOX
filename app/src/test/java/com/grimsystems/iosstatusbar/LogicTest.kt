package com.grimsystems.iosstatusbar

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @Test fun detectsHiddenIcons() {
        assertTrue(Logic.nativeIconsHidden("  mDisabled1=0x920000\n  mDisabled2=0x0"))
        assertFalse(Logic.nativeIconsHidden("  mDisabled1=0x0"))
        assertFalse(Logic.nativeIconsHidden("  mDisabled1=0x800000"))
        assertFalse(Logic.nativeIconsHidden("Permission Denial"))
    }

    @Test fun timeFormats() {
        assertEquals("HH:mm", Logic.timePattern(TimeFormat.H24, false))
        assertEquals("h:mm", Logic.timePattern(TimeFormat.H12, true))
        assertEquals("HH:mm", Logic.timePattern(TimeFormat.SYSTEM, true))
    }

    @Test fun batteryColours() {
        assertEquals(0xFF34C759.toInt(), Logic.batteryColor(10, true, true, -1))
        assertEquals(0xFFFF3B30.toInt(), Logic.batteryColor(20, false, false, -1))
        assertEquals(-1, Logic.batteryColor(21, false, false, -1))
    }

    @Test fun presetsKeepUserAppearance() {
        val s = BarSettings(appearance = Appearance.DARK).withPreset(Preset.CLASSIC)
        assertEquals(Appearance.DARK, s.appearance)
        assertTrue(s.timeCentered)
    }
}
