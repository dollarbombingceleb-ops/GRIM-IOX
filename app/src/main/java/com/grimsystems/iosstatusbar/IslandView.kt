package com.grimsystems.iosstatusbar

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import androidx.core.content.res.ResourcesCompat
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** The black pill. Width and height follow damped springs toward their targets. */
class IslandView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val face: Typeface? = ResourcesCompat.getFont(context, R.font.inter_semibold)
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; fontFeatureSettings = "tnum" }
    private val rect = RectF()
    private val clip = Path()

    var activity: Activity? = null
        private set
    var expanded = false
        private set
    private var w = 0f
    private var h = 0f
    private var vw = 0f
    private var vh = 0f
    private var alphaIn = 1f
    private var targetW = 0f
    private var targetH = 0f
    private var last = 0L

    var onTap: () -> Unit = {}
    var onSettled: () -> Unit = {}

    fun show(a: Activity?, expand: Boolean, width: Float, height: Float) {
        if (a?.key != activity?.key || expand != expanded) alphaIn = 0f
        activity = a
        expanded = expand
        targetW = width
        targetH = height
        if (w == 0f) { w = width; h = height }
        last = 0L
        postInvalidateOnAnimation()
    }

    /** The space the window must have while animating. */
    fun extentW() = maxOf(w, targetW)
    fun extentH() = maxOf(h, targetH)

    private fun step() {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else min((now - last) / 1e9f, 0.032f)
        last = now
        val moving = abs(targetW - w) > 0.5f || abs(targetH - h) > 0.5f || abs(vw) > 5 || abs(vh) > 5
        if (moving) {
            vw += (380f * (targetW - w) - 30f * vw) * dt
            vh += (380f * (targetH - h) - 30f * vh) * dt
            w += vw * dt
            h += vh * dt
        } else if (w != targetW || h != targetH) {
            w = targetW
            h = targetH
            vw = 0f
            vh = 0f
            post(onSettled)
        }
        alphaIn = min(1f, alphaIn + dt * 5)
        if (moving || alphaIn < 1f) postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        step()
        val left = (width - w) / 2f
        rect.set(left, 0f, left + w, h)
        val r = min(h / 2f, 36 * dp)
        canvas.drawRoundRect(rect, r, r, pill)
        val a = activity ?: return
        clip.reset()
        clip.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        val alpha = (alphaIn * 255).toInt()
        if (expanded) drawExpanded(canvas, a, alpha) else drawCompact(canvas, a, alpha)
        canvas.restore()

        // Timers tick and the equaliser moves; everything else stays still.
        if (a.playing) postInvalidateDelayed(60)
        else if (a.since > 0 && (a.kind == Kind.RECORDING || a.kind == Kind.CALL)) postInvalidateDelayed(500)
    }

    private fun accent(a: Activity) = when (a.kind) {
        Kind.RECORDING -> 0xFFFF3B30.toInt()
        Kind.CALL -> 0xFF34C759.toInt()
        Kind.CHARGE -> if (a.level <= 20 && a.title == "Low battery") 0xFFFF3B30.toInt() else 0xFF34C759.toInt()
        else -> Color.WHITE
    }

    private fun drawLead(c: Canvas, a: Activity, cx: Float, cy: Float, size: Float, alpha: Int) {
        val icon = a.icon
        when {
            a.kind == Kind.RECORDING -> {
                ink.color = accent(a)
                ink.alpha = (alpha * (0.7f + 0.3f * sin(System.currentTimeMillis() / 350.0).toFloat())).toInt()
                c.drawCircle(cx, cy, size * 0.3f, ink)
            }
            icon != null -> {
                val half = (size / 2).toInt()
                clip.reset()
                clip.addRoundRect(cx - half, cy - half, cx + half, cy + half, size / 4, size / 4, Path.Direction.CW)
                c.save()
                c.clipPath(clip)
                icon.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
                icon.alpha = alpha
                icon.draw(c)
                c.restore()
            }
            else -> {
                ink.color = accent(a)
                ink.alpha = alpha
                val u = size / 16f
                val p = Path()
                p.moveTo(cx + 1.5f * u, cy - 7 * u); p.lineTo(cx - 4 * u, cy + u); p.lineTo(cx - 0.5f * u, cy + u)
                p.lineTo(cx - 1.5f * u, cy + 7 * u); p.lineTo(cx + 4 * u, cy - u); p.lineTo(cx + 0.5f * u, cy - u)
                p.close()
                c.drawPath(p, ink)
            }
        }
    }

    private fun trailingText(a: Activity) = when {
        a.since > 0 && (a.kind == Kind.RECORDING || a.kind == Kind.CALL) -> Priority.timer(System.currentTimeMillis() - a.since)
        a.kind == Kind.CHARGE -> a.subtitle
        a.kind == Kind.CALL -> a.subtitle
        else -> ""
    }

    private fun drawTrailing(c: Canvas, a: Activity, right: Float, cy: Float, alpha: Int) {
        if (a.kind == Kind.MUSIC) {
            ink.color = 0xFF30D158.toInt()
            ink.alpha = alpha
            val t = System.currentTimeMillis() / 130.0
            for (i in 0..3) {
                val bar = if (a.playing) 4 * dp + 12 * dp * abs(sin(t * (0.7 + i * 0.23) + i)).toFloat() else 4 * dp
                val x = right - (4 - i) * 5 * dp
                c.drawRoundRect(x, cy - bar / 2, x + 3 * dp, cy + bar / 2, 2 * dp, 2 * dp, ink)
            }
            return
        }
        val s = trailingText(a)
        text.textSize = 14 * dp
        text.color = accent(a)
        text.alpha = alpha
        c.drawText(s, right - text.measureText(s), cy - (text.ascent() + text.descent()) / 2, text)
    }

    private fun drawCompact(c: Canvas, a: Activity, alpha: Int) {
        val cy = h / 2
        drawLead(c, a, rect.left + 18 * dp, cy, 20 * dp, alpha)
        drawTrailing(c, a, rect.right - 12 * dp, cy, alpha)
    }

    private fun drawExpanded(c: Canvas, a: Activity, alpha: Int) {
        // Content sits low so the camera at the top centre does not cover it.
        val cy = h - 34 * dp
        drawLead(c, a, rect.left + 36 * dp, cy, 40 * dp, alpha)
        val right = rect.right - 20 * dp
        val trailing = when (a.kind) { Kind.MUSIC -> 44 * dp; Kind.RECORDING, Kind.CHARGE -> 60 * dp; else -> 0f }
        if (a.kind == Kind.MUSIC) {
            ink.color = Color.WHITE
            ink.alpha = alpha
            val x = right - 16 * dp
            if (a.playing) {
                c.drawRoundRect(x - 8 * dp, cy - 10 * dp, x - 2 * dp, cy + 10 * dp, 2 * dp, 2 * dp, ink)
                c.drawRoundRect(x + 2 * dp, cy - 10 * dp, x + 8 * dp, cy + 10 * dp, 2 * dp, 2 * dp, ink)
            } else {
                val p = Path()
                p.moveTo(x - 7 * dp, cy - 11 * dp); p.lineTo(x + 11 * dp, cy); p.lineTo(x - 7 * dp, cy + 11 * dp); p.close()
                c.drawPath(p, ink)
            }
        } else if (trailing > 0) drawTrailing(c, a, right, cy, alpha)

        val start = rect.left + 66 * dp
        val max = (right - trailing - start - 8 * dp).coerceAtLeast(0f)
        val second = if (a.kind == Kind.RECORDING) "In progress" else if (a.kind == Kind.CHARGE) "" else a.subtitle
        fun line(s: String, size: Float, color: Int, y: Float) {
            text.textSize = size
            text.color = color
            text.alpha = alpha
            val cut = TextUtils.ellipsize(s, text, max, TextUtils.TruncateAt.END)
            c.drawText(cut, 0, cut.length, start, y, text)
        }
        if (second.isEmpty()) line(a.title, 15 * dp, Color.WHITE, cy + 5 * dp)
        else {
            line(a.title, 15 * dp, Color.WHITE, cy - 3 * dp)
            line(second, 13 * dp, 0xFF9A9AA0.toInt(), cy + 16 * dp)
        }
    }

    /** True if the last tap landed on the play/pause button. */
    var tappedControl = false
        private set

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            tappedControl = expanded && activity?.kind == Kind.MUSIC && event.x > (width + w) / 2 - 64 * dp
            onTap()
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
