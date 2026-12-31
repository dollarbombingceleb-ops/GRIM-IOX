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

    @Test fun islandPriority() {
        val music = Activity("m", Kind.MUSIC, "m")
        val rec = Activity("r", Kind.RECORDING, "r")
        val call = Activity("c", Kind.CALL, "c", expiresAt = 50)
        assertEquals("c", Priority.pick(listOf(music, rec, call), 10)?.key)
        assertEquals("r", Priority.pick(listOf(music, rec, call), 60)?.key)
        assertNull(Priority.pick(emptyList(), 0))
    }

    @Test fun recorderDetection() {
        assertTrue(Priority.isScreenRecorder("com.transsion.screenrecord", "x", "", true))
        assertTrue(Priority.isScreenRecorder("com.android.systemui", "screen_record", "", true))
        assertFalse(Priority.isScreenRecorder("com.transsion.screenrecord", "x", "Saved", false))
        assertFalse(Priority.isScreenRecorder("com.example.voice", "rec", "Recording audio", true))
        assertTrue(Priority.isCapturing("(a, uid=1): TYPE_SCREEN_CAPTURE"))
        assertFalse(Priority.isCapturing("Media Projection: null"))
        assertEquals("1:05", Priority.timer(65_000))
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
