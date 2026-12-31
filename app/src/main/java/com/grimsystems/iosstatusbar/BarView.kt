package com.grimsystems.iosstatusbar

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.text.format.DateFormat
import android.view.View
import androidx.core.content.res.ResourcesCompat
import java.util.Date
import kotlin.math.PI
import kotlin.math.sin

/** Draws the whole bar with original vector shapes on a Canvas. */
class BarView(context: Context) : View(context) {
    var settings = BarSettings()
        set(v) { field = v; invalidate() }
    var device = DeviceState()
        set(v) { field = v; invalidate() }

    private val dp = resources.displayMetrics.density
    private val face = ResourcesCompat.getFont(context, R.font.inter_semibold)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; fontFeatureSettings = "tnum, ss01" }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val path = Path()
    private val rect = RectF()

    private fun darkTheme() =
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun darkBar() = when (settings.appearance) {
        Appearance.DARK -> true
        Appearance.LIGHT -> false
        Appearance.AUTO -> darkTheme()
    }

    override fun onDraw(canvas: Canvas) {
        val s = settings
        val dark = darkBar()
        val ink = if (dark) Color.WHITE else Color.BLACK
        // A faint halo keeps indicators readable on busy wallpapers without any background.
        val halo = if (dark) 0x66000000 else 0x66FFFFFF
        text.setShadowLayer(2 * dp, 0f, 0f, halo)
        fill.setShadowLayer(2 * dp, 0f, 0f, halo)

        val cy = height / 2f + s.verticalOffset * dp
        // Keep clear of rounded screen corners.
        val corner = if (android.os.Build.VERSION.SDK_INT >= 31)
            rootWindowInsets?.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0 else 0
        val pad = maxOf(s.sidePadding * dp, corner * 0.35f)
        val gap = s.spacing * dp
        val u = dp * s.iconScale

        text.color = ink
        text.textSize = 16.5f * dp * s.textScale
        val time = DateFormat.format(Logic.timePattern(s.timeFormat, DateFormat.is24HourFormat(context)), Date()).toString()
        val baseline = cy - (text.ascent() + text.descent()) / 2f

        var right = width - pad
        right = drawBattery(canvas, right, cy, u, ink) - gap

        if (s.timeCentered) {
            canvas.drawText(time, (width - text.measureText(time)) / 2f, baseline, text)
            var left = pad
            left += drawCellular(canvas, left, cy, u, ink, gap)
            drawWifi(canvas, left, cy, u, ink)
        } else {
            canvas.drawText(time, pad + 6 * dp, baseline, text)
            device.wifiLevel?.let { right -= WIFI_W * u; drawWifi(canvas, right, cy, u, ink); right -= gap }
            val w = cellularWidth(u)
            if (w > 0) drawCellular(canvas, right - w, cy, u, ink, 0f)
        }

        if (s.animations && device.charging && isShown) postInvalidateDelayed(80)
    }

    private fun label(): String? = when {
        device.airplane || !settings.showCellular -> null
        device.noSim -> "No SIM"
        settings.showNetworkType && device.wifiLevel == null -> device.networkType
        else -> null
    }

    private fun smallText(ink: Int) {
        text.color = ink
        text.textSize = 12f * dp * settings.iconScale
    }

    private fun cellularWidth(u: Float): Float {
        if (!settings.showCellular) return 0f
        if (device.airplane) return 14 * u
        val saved = text.textSize
        text.textSize = 12f * dp * settings.iconScale
        val labelWidth = label()?.let { text.measureText(it) } ?: 0f
        text.textSize = saved
        val bars = if (device.cellLevel != null) 17 * u else 0f
        return bars + labelWidth + if (bars > 0 && labelWidth > 0) 3 * u else 0f
    }

    /** Draws at [left] and returns the width used plus trailing gap. */
    private fun drawCellular(c: Canvas, left: Float, cy: Float, u: Float, ink: Int, gap: Float): Float {
        val total = cellularWidth(u)
        if (total <= 0) return 0f
        if (device.airplane) {
            drawPlane(c, left + 7 * u, cy, u, ink)
            return total + gap
        }
        var x = left
        device.cellLevel?.let { level ->
            val bottom = cy + 5.5f * u
            val heights = floatArrayOf(4.5f, 6.5f, 8.7f, 11f)
            for (i in 0..3) {
                fill.color = ink
                fill.alpha = if (i < level) 255 else 80
                rect.set(x + i * 4.6f * u, bottom - heights[i] * u, x + i * 4.6f * u + 3.2f * u, bottom)
                c.drawRoundRect(rect, u, u, fill)
            }
            x += 20 * u
        }
        label()?.let {
            val saved = text.textSize
            smallText(ink)
            c.drawText(it, x, cy - (text.ascent() + text.descent()) / 2f, text)
            text.textSize = saved
        }
        return total + gap
    }

    private fun drawWifi(c: Canvas, left: Float, cy: Float, u: Float, ink: Int) {
        val level = device.wifiLevel ?: return
        val ox = left + WIFI_W * u / 2f
        val oy = cy + 5.8f * u
        fun arc(outer: Float, inner: Float, on: Boolean) {
            path.reset()
            rect.set(ox - outer * u, oy - outer * u, ox + outer * u, oy + outer * u)
            path.arcTo(rect, 225f, 90f, true)
            if (inner > 0) {
                rect.set(ox - inner * u, oy - inner * u, ox + inner * u, oy + inner * u)
                path.arcTo(rect, 315f, -90f, false)
            } else path.lineTo(ox, oy)
            path.close()
            fill.color = ink
            fill.alpha = if (on) 255 else 80
            c.drawPath(path, fill)
        }
        arc(11.8f, 9f, level >= 3)
        arc(7.8f, 5f, level >= 2)
        arc(3.8f, 0f, level >= 1)
    }

    private fun drawPlane(c: Canvas, cx: Float, cy: Float, u: Float, ink: Int) {
        val pts = floatArrayOf(
            7f, 0f, 5.6f, -1f, 2f, -1f, -1f, -6f, -2.5f, -6f, -1f, -1f, -4.5f, -1f, -6f, -3f, -7f, -3f, -6f, 0f,
            -7f, 3f, -6f, 3f, -4.5f, 1f, -1f, 1f, -2.5f, 6f, -1f, 6f, 2f, 1f, 5.6f, 1f,
        )
        path.reset()
        path.moveTo(cx + pts[0] * u, cy + pts[1] * u)
        for (i in 2 until pts.size step 2) path.lineTo(cx + pts[i] * u, cy + pts[i + 1] * u)
        path.close()
        fill.color = ink
        c.drawPath(path, fill)
    }

    /** Draws right-aligned at [right]; returns the new right edge. */
    private fun drawBattery(c: Canvas, right: Float, cy: Float, u: Float, ink: Int): Float {
        val d = device
        if (d.battery < 0) return right
        val s = settings
        val inside = s.showPercent && s.percentInside
        val w = (if (inside) 26f else 24f) * u
        val h = (if (inside) 13f else 12f) * u
        val nub = right - 2.2f * u
        val bodyRight = nub
        val left = bodyRight - w
        val color = Logic.batteryColor(d.battery, d.charging || d.full, d.saver, ink)
        val pulse = if (s.animations && d.charging)
            (200 + 55 * sin(System.currentTimeMillis() % 1600 / 1600.0 * 2 * PI)).toInt() else 255

        fill.color = ink
        fill.alpha = 100
        rect.set(bodyRight + 0.8f * u, cy - 2.2f * u, right, cy + 2.2f * u)
        c.drawRoundRect(rect, u, u, fill)

        if (inside) {
            val layer = c.saveLayer(left, cy - h / 2, bodyRight, cy + h / 2, null)
            rect.set(left, cy - h / 2, bodyRight, cy + h / 2)
            fill.color = ink
            fill.alpha = 100
            c.drawRoundRect(rect, 4f * u, 4f * u, fill)
            c.save()
            c.clipRect(left, cy - h / 2, left + w * d.battery / 100f, cy + h / 2)
            fill.color = color
            fill.alpha = pulse
            c.drawRoundRect(rect, 4f * u, 4f * u, fill)
            c.restore()
            clear.textSize = 11f * u
            val num = d.battery.toString()
            val bolt = if (d.charging) 6 * u else 0f
            val x = left + (w - clear.measureText(num) - bolt) / 2f
            c.drawText(num, x, cy - (clear.ascent() + clear.descent()) / 2f, clear)
            if (d.charging) drawBolt(c, x + clear.measureText(num) + 3 * u, cy, 0.7f * u, clear)
            c.restoreToCount(layer)
            return left
        }

        fill.style = Paint.Style.STROKE
        fill.strokeWidth = 1.1f * u
        fill.color = ink
        fill.alpha = 100
        rect.set(left, cy - h / 2, bodyRight, cy + h / 2)
        c.drawRoundRect(rect, 3.6f * u, 3.6f * u, fill)
        fill.style = Paint.Style.FILL
        fill.color = color
        fill.alpha = pulse
        val inset = 2f * u
        rect.set(left + inset, cy - h / 2 + inset, left + inset + (w - 2 * inset) * d.battery / 100f, cy + h / 2 - inset)
        c.drawRoundRect(rect, 2f * u, 2f * u, fill)
        if (d.charging) {
            fill.color = ink
            fill.alpha = 255
            drawBolt(c, left + w / 2, cy, u, fill)
        }
        if (!s.showPercent) return left
        val saved = text.textSize
        smallText(ink)
        val label = "${d.battery}%"
        val x = left - 4 * u - text.measureText(label)
        c.drawText(label, x, cy - (text.ascent() + text.descent()) / 2f, text)
        text.textSize = saved
        return x
    }

    private fun drawBolt(c: Canvas, cx: Float, cy: Float, u: Float, paint: Paint) {
        path.reset()
        path.moveTo(cx + 1.5f * u, cy - 7 * u)
        path.lineTo(cx - 4 * u, cy + u)
        path.lineTo(cx - 0.5f * u, cy + u)
        path.lineTo(cx - 1.5f * u, cy + 7 * u)
        path.lineTo(cx + 4 * u, cy - u)
        path.lineTo(cx + 0.5f * u, cy - u)
        path.close()
        c.drawPath(path, paint)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) invalidate()
    }

    private companion object { const val WIFI_W = 17f }
}
