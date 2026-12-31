package com.grimsystems.iosstatusbar

import android.app.KeyguardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams

class IslandController(private val context: Context, private val interactiveType: Boolean) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val dp = context.resources.displayMetrics.density
    private var view: IslandView? = null
    private var userExpanded = ""
    private var userCollapsed = ""
    var fullscreen = false
        set(v) { field = v; render() }

    private val battery = BatteryMonitor(context)
    private val projection = ProjectionMonitor(context)
    private val listener: () -> Unit = { render() }
    private val tick = Runnable { render() }

    fun start() {
        Hub.listen(listener)
        battery.start()
        projection.start()
        render()
    }

    fun stop() {
        Hub.unlisten(listener)
        battery.stop()
        projection.stop()
        main.removeCallbacks(tick)
        detach()
    }

    private fun detach() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }

    private fun attach(): IslandView? {
        val v = IslandView(context)
        v.onTap = ::tapped
        v.onSettled = { view?.let(::resize) }
        return runCatching { wm.addView(v, params(1, 1)); view = v; v }.getOrNull()
    }

    /** Distance from the top and pill height, fitted around a camera cutout when there is one. */
    private fun geometry(): Pair<Int, Float> {
        var h = 30 * dp
        var top = 5 * dp
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val bounds = wm.currentWindowMetrics.windowInsets.displayCutout?.boundingRectTop
            val screen = context.resources.displayMetrics.widthPixels
            if (bounds != null && !bounds.isEmpty && kotlin.math.abs(bounds.centerX() - screen / 2) < screen / 8) {
                h = maxOf(h, bounds.height() + 4 * dp).coerceAtMost(38 * dp)
                top = (bounds.centerY() - h / 2).coerceAtLeast(0f)
            }
        }
        return top.toInt() to h
    }

    private fun render() {
        main.removeCallbacks(tick)
        val now = System.currentTimeMillis()
        val a = Hub.current(now)
        val s = Prefs.load(context)
        val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val essential = a?.kind == Kind.CALL || a?.kind == Kind.RECORDING
        val locked = keyguard.isKeyguardLocked
        if (!Prefs.island(context) || (a == null && (landscape || (fullscreen && s.hideFullscreen))) ||
            (a != null && !essential && fullscreen && landscape)
        ) {
            detach()
        } else {
            val v = view ?: attach() ?: return
            val screen = context.resources.displayMetrics.widthPixels
            val (_, base) = geometry()
            val expand = a != null && !landscape && a.key != userCollapsed && (a.key == userExpanded || a.expandedUntil > now)
            // Never show message text on the lock screen.
            val shown = if (a != null && locked && (a.kind == Kind.IMPORTANT || a.kind == Kind.NOTICE))
                a.copy(title = "Notification", subtitle = "Unlock to view") else a
            val width = when {
                a == null -> 108 * dp
                expand -> minOf(screen - 20 * dp, 380 * dp)
                else -> 196 * dp
            }
            v.show(shown, expand, width, if (expand) maxOf(88 * dp, base + 58 * dp) else base)
            resize(v)
        }
        // Wake up when the next expansion or activity runs out.
        val next = listOfNotNull(a?.expiresAt, a?.expandedUntil).filter { it > now && it != Long.MAX_VALUE }.minOrNull()
        if (next != null) main.postDelayed(tick, next - now + 20)
    }

    private fun resize(v: IslandView) {
        runCatching { wm.updateViewLayout(v, params(v.extentW().toInt(), v.extentH().toInt())) }
        v.invalidate()
    }

    private fun tapped() {
        val v = view ?: return
        val a = Hub.current() ?: return
        when {
            v.tappedControl -> a.action?.invoke()
            !v.expanded -> { userExpanded = a.key; userCollapsed = ""; render(); main.postDelayed({ userExpanded = ""; render() }, 6000) }
            else -> {
                if (!keyguard.isKeyguardLocked) runCatching { a.open?.send() }
                userExpanded = ""
                userCollapsed = a.key
                render()
            }
        }
    }

    fun onConfigurationChanged() = render()

    private fun params(w: Int, h: Int) = LayoutParams(
        w, h,
        if (interactiveType) LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        y = geometry().first
        if (Build.VERSION.SDK_INT >= 30) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
}

/** Owns both halves of the interface inside whichever service is running. */
class Host(private val context: Context, private val accessibility: Boolean) {
    private var bar: BarController? = null
    private var island: IslandController? = null
    private val prefs = context.getSharedPreferences("grim", Context.MODE_PRIVATE)
    private val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "restart") { stop(); start() }
        if (key == "island" || key == "enabled") sync()
    }

    fun start() {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        bar = BarController(context, accessibility).also { b ->
            b.onFullscreen = { island?.fullscreen = it }
            b.start()
        }
        sync()
    }

    private fun sync() {
        val wanted = Prefs.island(context)
        if (wanted && island == null) island = IslandController(context, accessibility).also { it.start() }
        if (!wanted) { island?.stop(); island = null }
    }

    fun onConfigurationChanged(c: Configuration) {
        bar?.onConfigurationChanged(c)
        island?.onConfigurationChanged()
    }

    fun stop() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        island?.stop()
        bar?.stop()
        island = null
        bar = null
    }
}
