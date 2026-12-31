package com.grimsystems.iosstatusbar

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

enum class Preset { CLASSIC, PRO, MINIMAL, CUSTOM }
enum class Appearance { AUTO, LIGHT, DARK }
enum class TimeFormat { SYSTEM, H12, H24 }

data class BarSettings(
    val preset: Preset = Preset.PRO,
    val appearance: Appearance = Appearance.AUTO,
    val timeFormat: TimeFormat = TimeFormat.SYSTEM,
    val timeCentered: Boolean = false,
    val showPercent: Boolean = true,
    val percentInside: Boolean = true,
    val showCellular: Boolean = true,
    val showNetworkType: Boolean = false,
    val iconScale: Float = 1f,
    val textScale: Float = 1f,
    val sidePadding: Float = 20f,
    val verticalOffset: Float = 0f,
    val spacing: Float = 5f,
    val animations: Boolean = true,
    val hideFullscreen: Boolean = true,
    val deepHide: Boolean = false,
) {
    fun withPreset(p: Preset): BarSettings = when (p) {
        Preset.CLASSIC -> copy(preset = p, timeCentered = true, showPercent = true, percentInside = false,
            showCellular = true, iconScale = 0.95f, textScale = 0.9f, sidePadding = 8f, spacing = 4f)
        Preset.PRO -> copy(preset = p, timeCentered = false, showPercent = true, percentInside = true,
            showCellular = true, iconScale = 1f, textScale = 1f, sidePadding = 20f, spacing = 5f)
        Preset.MINIMAL -> copy(preset = p, timeCentered = false, showPercent = false, percentInside = false,
            showCellular = false, iconScale = 0.9f, textScale = 0.9f, sidePadding = 18f, spacing = 6f)
        Preset.CUSTOM -> copy(preset = p)
    }
}

object Prefs {
    private fun sp(c: Context): SharedPreferences = c.getSharedPreferences("grim", Context.MODE_PRIVATE)

    fun load(c: Context): BarSettings {
        val p = sp(c)
        val d = BarSettings()
        return BarSettings(
            preset = enumOr(p.getString("preset", null), d.preset),
            appearance = enumOr(p.getString("appearance", null), d.appearance),
            timeFormat = enumOr(p.getString("timeFormat", null), d.timeFormat),
            timeCentered = p.getBoolean("timeCentered", d.timeCentered),
            showPercent = p.getBoolean("showPercent", d.showPercent),
            percentInside = p.getBoolean("percentInside", d.percentInside),
            showCellular = p.getBoolean("showCellular", d.showCellular),
            showNetworkType = p.getBoolean("showNetworkType", d.showNetworkType),
            iconScale = p.getFloat("iconScale", d.iconScale),
            textScale = p.getFloat("textScale", d.textScale),
            sidePadding = p.getFloat("sidePadding", d.sidePadding),
            verticalOffset = p.getFloat("verticalOffset", d.verticalOffset),
            spacing = p.getFloat("spacing", d.spacing),
            animations = p.getBoolean("animations", d.animations),
            hideFullscreen = p.getBoolean("hideFullscreen", d.hideFullscreen),
            deepHide = p.getBoolean("deepHide", d.deepHide),
        )
    }

    fun save(c: Context, s: BarSettings) {
        sp(c).edit()
            .putString("preset", s.preset.name).putString("appearance", s.appearance.name)
            .putString("timeFormat", s.timeFormat.name).putBoolean("timeCentered", s.timeCentered)
            .putBoolean("showPercent", s.showPercent).putBoolean("percentInside", s.percentInside)
            .putBoolean("showCellular", s.showCellular).putBoolean("showNetworkType", s.showNetworkType)
            .putFloat("iconScale", s.iconScale).putFloat("textScale", s.textScale)
            .putFloat("sidePadding", s.sidePadding).putFloat("verticalOffset", s.verticalOffset)
            .putFloat("spacing", s.spacing)
            .putBoolean("animations", s.animations).putBoolean("hideFullscreen", s.hideFullscreen)
            .putBoolean("deepHide", s.deepHide).apply()
    }

    fun enabled(c: Context) = sp(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("enabled", v).apply()
    fun island(c: Context) = sp(c).getBoolean("island", false)
    fun setIsland(c: Context, v: Boolean) = sp(c).edit().putBoolean("island", v).apply()
    fun restart(c: Context) = sp(c).edit().putLong("restart", System.nanoTime()).apply()
    fun onboarded(c: Context) = sp(c).getBoolean("onboarded", false)
    fun setOnboarded(c: Context) = sp(c).edit().putBoolean("onboarded", true).apply()

    private fun bootCount(c: Context) = Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, 0)

    /** Native disable flags live until reboot, so remember which boot they were set in. */
    fun setHiddenThisBoot(c: Context, hidden: Boolean) =
        sp(c).edit().putInt("hiddenBoot", if (hidden) bootCount(c) else -1).apply()
    fun hiddenThisBoot(c: Context) = sp(c).getInt("hiddenBoot", -1) == bootCount(c)

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}
