package com.grimsystems.iosstatusbar

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.core.content.ContextCompat

/**
 * Owns the overlay window. With [aboveSystemBar] (accessibility window type) the bar is drawn over
 * Android's. Without it, the bar sits underneath and is only visible once Shizuku has blanked the
 * native icons.
 */
class BarController(private val context: Context, private val aboveSystemBar: Boolean) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private var view: BarView? = null
    private var probe: View? = null
    private var fullscreen = false
    var onFullscreen: (Boolean) -> Unit = {}
    private val monitor = DeviceMonitor(context) { view?.device = it }
    private val prefs = context.getSharedPreferences("grim", Context.MODE_PRIVATE)
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != "hiddenBoot") {
            refresh()
            if (key == "deepHide" || key == "enabled") syncNative()
        }
    }
    private val nativeListener: () -> Unit = { refresh() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> syncNative()
                else -> view?.invalidate()
            }
        }
    }

    fun start() {
        NativeBar.init(context)
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        NativeBar.listen(nativeListener)
        val filter = IntentFilter().apply {
            listOf(Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT).forEach(::addAction)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        addProbe()
        refresh()
        syncNative()
    }

    fun stop() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        NativeBar.unlisten(nativeListener)
        runCatching { context.unregisterReceiver(receiver) }
        detach()
        probe?.let { runCatching { wm.removeView(it) } }
        probe = null
        // When the accessibility bar takes over from the overlay one, leave the icons hidden.
        val handingOver = !aboveSystemBar && Prefs.enabled(context) && Engine.accessibilityOn(context)
        if (!handingOver) NativeBar.apply(false)
    }

    /** The lock screen covers a normal overlay, so give the native icons back while locked. */
    private fun syncNative() {
        val locked = !aboveSystemBar && keyguard.isKeyguardLocked
        NativeBar.apply(Prefs.enabled(context) && !locked)
    }

    fun refresh() {
        if (!Prefs.enabled(context)) {
            if (view != null) {
                detach()
                NativeBar.apply(false)
            }
            return
        }
        val nativeHidden = NativeBar.hidden ||
            (NativeBar.status(context) != ShizukuStatus.READY && !aboveSystemBar && Prefs.hiddenThisBoot(context))
        // Never cover Android's indicators with a strip: until they are confirmed hidden, draw nothing.
        if (!nativeHidden) {
            detach()
            return
        }
        val wasMissing = view == null
        val v = view ?: attach() ?: return
        val s = Prefs.load(context)
        // The Island takes the middle, so the clock moves to the left.
        v.settings = if (Prefs.island(context)) s.copy(timeCentered = false) else s
        v.visibility = if (fullscreen && v.settings.hideFullscreen) View.GONE else View.VISIBLE
        runCatching { wm.updateViewLayout(v, barParams()) }
        if (wasMissing) syncNative()
    }

    fun onConfigurationChanged(@Suppress("UNUSED_PARAMETER") config: Configuration) {
        view?.let { runCatching { wm.updateViewLayout(it, barParams()) }; it.invalidate() }
    }

    private fun barHeight(): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val h = if (id > 0) context.resources.getDimensionPixelSize(id) else 0
        return if (h > 0) h else (28 * context.resources.displayMetrics.density).toInt()
    }

    private val type get() =
        if (aboveSystemBar) LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else LayoutParams.TYPE_APPLICATION_OVERLAY

    private val passThrough =
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE

    private fun barParams() = LayoutParams(
        LayoutParams.MATCH_PARENT, barHeight(), type,
        passThrough or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 30) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun attach(): BarView? {
        val v = BarView(context)
        return runCatching {
            wm.addView(v, barParams())
            view = v
            monitor.start()
            v
        }.getOrNull()
    }

    /** A 1px invisible window that learns whether the foreground app has hidden the status bar. */
    private fun addProbe() {
        val p = View(context)
        p.setOnApplyWindowInsetsListener { _, insets ->
            val full = if (Build.VERSION.SDK_INT >= 30) !insets.isVisible(WindowInsets.Type.statusBars())
            else @Suppress("DEPRECATION") (insets.systemWindowInsetTop == 0)
            if (full != fullscreen) {
                fullscreen = full
                p.post { refresh(); onFullscreen(full) }
            }
            insets
        }
        val lp = LayoutParams(1, LayoutParams.MATCH_PARENT, type, passThrough, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        runCatching { wm.addView(p, lp); probe = p }
    }

    private fun detach() {
        monitor.stop()
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }
}
