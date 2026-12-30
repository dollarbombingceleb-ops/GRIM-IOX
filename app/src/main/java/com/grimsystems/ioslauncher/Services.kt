package com.grimsystems.ioslauncher

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.PendingIntent
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.runtime.mutableStateOf

data class Alert(val key: String, val app: String, val title: String, val text: String, val time: Long,
                 val open: PendingIntent?, val clearable: Boolean)

fun Context.settingsPrefs(): SharedPreferences = getSharedPreferences("launcher", Context.MODE_PRIVATE)
fun Context.passcodeSet() = settingsPrefs().getString("pin", null) != null

/** Shared between the two services and the screens. Everything stays in memory on this phone. */
object Hub {
    var overlayOn = mutableStateOf(false)
    val alerts = mutableStateOf<List<Alert>>(emptyList())
    var listener: NotificationListenerService? = null
    var island: ((String) -> Unit)? = null
}

class Alerts : NotificationListenerService() {
    override fun onListenerConnected() { Hub.listener = this; refresh() }
    override fun onListenerDisconnected() { Hub.listener = null; Hub.alerts.value = emptyList() }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
        if (sbn == null || sbn.isOngoing) return
        val alert = Hub.alerts.value.firstOrNull { it.key == sbn.key } ?: return
        // Only the app name appears while locked.
        Hub.island?.invoke(if (settingsPrefs().getBoolean("locked", false)) alert.app else "${alert.app}: ${alert.title}")
    }

    private fun refresh() {
        val list = runCatching { activeNotifications?.toList() }.getOrNull() ?: return
        Hub.alerts.value = list.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 && it.packageName != packageName }
            .map { s ->
                val x = s.notification.extras
                val app = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(s.packageName, 0)).toString() }
                    .getOrDefault(s.packageName)
                Alert(s.key, app, x.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: app,
                    x.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: "", s.postTime, s.notification.contentIntent, s.isClearable)
            }.sortedByDescending { it.time }
    }
}

/**
 * Draws the Dynamic Island over the status bar and opens the panels. It reads no screen content.
 * Long-press the island to reach Android's own notification shade.
 */
class Overlay : AccessibilityService() {
    private var strip: View? = null
    private val main = Handler(Looper.getMainLooper())

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> lock()
                Intent.ACTION_POWER_CONNECTED -> {
                    val level = c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    Hub.island?.invoke("⚡ Charging $level%")
                }
            }
        }
    }

    private fun lock() {
        if (!passcodeSet()) return
        settingsPrefs().edit().putBoolean("locked", true).apply()
        show(LockActivity::class.java)
    }

    private fun show(target: Class<*>, panel: String? = null) {
        runCatching {
            startActivity(Intent(this, target).putExtra("panel", panel)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
    }

    override fun onServiceConnected() {
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_POWER_CONNECTED) }
        registerReceiver(screen, filter)
        addStrip()
        Hub.overlayOn.value = true
    }

    private fun addStrip() {
        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val height = maxOf(if (id > 0) resources.getDimensionPixelSize(id) else 0, px(32))
        val black = GradientDrawable().apply {
            setColor(Color.BLACK); cornerRadius = height.toFloat(); setStroke(px(1), 0x33FFFFFF)
        }
        val island = TextView(this).apply {
            background = black; setTextColor(Color.WHITE); textSize = 12f; gravity = Gravity.CENTER
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(px(12), 0, px(12), 0)
        }
        val small = px(96)
        val root = FrameLayout(this)
        root.addView(island, FrameLayout.LayoutParams(small, height - px(6), Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = px(3) })
        fun resize(width: Int, text: String) {
            island.text = text
            island.layoutParams = (island.layoutParams as FrameLayout.LayoutParams).also { it.width = width }
        }
        val collapse = Runnable { resize(small, "") }
        Hub.island = { message ->
            main.post {
                resize((resources.displayMetrics.widthPixels * 0.82f).toInt(), message)
                main.removeCallbacks(collapse); main.postDelayed(collapse, 3500)
            }
        }
        var x = 0f; var y = 0f; var done = false
        val shade = Runnable {
            done = true
            if (!settingsPrefs().getBoolean("locked", false)) {
                shadeAllowedUntil = android.os.SystemClock.elapsedRealtime() + 15_000
                performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            }
        }
        root.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x = e.rawX; y = e.rawY; done = false; main.postDelayed(shade, 600) }
                MotionEvent.ACTION_MOVE -> if (!done && e.rawY - y > px(14)) {
                    done = true; main.removeCallbacks(shade)
                    if (!settingsPrefs().getBoolean("locked", false))
                        show(PanelActivity::class.java, if (x > view.width * 0.62f) "control" else "alerts")
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> main.removeCallbacks(shade)
            }
            true
        }
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, height + px(8),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        getSystemService(WindowManager::class.java).addView(root, params)
        strip = root
    }

    private var shadeAllowedUntil = 0L
    private var replacedAt = 0L

    /** If Android's own shade opens anyway, close it and show ours instead. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (event.packageName != "com.android.systemui" || !settingsPrefs().getBoolean("replaceShade", true)) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now < shadeAllowedUntil || now - replacedAt < 800) return
        // Leave Android's lock screen, volume, power and recent-apps windows alone.
        if (getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) return
        val name = "${event.className} ${event.text.joinToString(" ")} ${event.contentDescription}".lowercase()
        val quick = listOf("quick settings", "quicksettings", "control center", "controlcenter").any { it in name }
        if (!quick && listOf("notification shade", "notificationshade", "notification panel", "notificationpanel").none { it in name }) return
        replacedAt = now
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        else performGlobalAction(GLOBAL_ACTION_BACK)
        if (!settingsPrefs().getBoolean("locked", false))
            main.postDelayed({ show(PanelActivity::class.java, if (quick) "control" else "alerts") }, 180)
    }
    override fun onInterrupt() {}
    override fun onDestroy() {
        Hub.island = null
        Hub.overlayOn.value = false
        strip?.let { getSystemService(WindowManager::class.java).removeView(it) }
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }
}
