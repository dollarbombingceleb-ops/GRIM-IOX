package com.grimsystems.iosstatusbar

/** Pure functions, unit tested. */
object Logic {
    // android.app.StatusBarManager DISABLE_* values
    const val DISABLE_NOTIFICATION_ICONS = 0x00020000
    const val DISABLE_SYSTEM_INFO = 0x00100000
    const val DISABLE_CLOCK = 0x00800000
    const val HIDE_MASK = DISABLE_NOTIFICATION_ICONS or DISABLE_SYSTEM_INFO or DISABLE_CLOCK

    private val disabled = Regex("mDisabled1\\s*=\\s*0x([0-9a-fA-F]+)")

    /** True only if `dumpsys statusbar` reports that clock and system icons are really disabled. */
    fun nativeIconsHidden(dump: String): Boolean {
        val mask = disabled.findAll(dump).fold(0L) { acc, m -> acc or m.groupValues[1].toLong(16) }
        val needed = (DISABLE_SYSTEM_INFO or DISABLE_CLOCK).toLong()
        return mask and needed == needed
    }

    fun timePattern(format: TimeFormat, system24: Boolean): String {
        val h24 = when (format) {
            TimeFormat.H24 -> true
            TimeFormat.H12 -> false
            TimeFormat.SYSTEM -> system24
        }
        return if (h24) "HH:mm" else "h:mm"
    }

    /** iOS battery colours: green charging, yellow power saver, red at 20% or less. */
    fun batteryColor(percent: Int, charging: Boolean, saver: Boolean, ink: Int): Int = when {
        charging -> 0xFF34C759.toInt()
        saver -> 0xFFFFCC00.toInt()
        percent <= 20 -> 0xFFFF3B30.toInt()
        else -> ink
    }
}
