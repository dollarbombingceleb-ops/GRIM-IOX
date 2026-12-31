package com.grimsystems.iosstatusbar

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

object Engine {
    fun accessibilityOn(c: Context): Boolean {
        val me = ComponentName(c, StatusBarAccessibilityService::class.java)
        val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return list.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    /** Start whichever engine the granted permissions allow, or stop everything. */
    fun sync(c: Context) {
        NativeBar.init(c)
        val overlay = Intent(c, OverlayService::class.java)
        if (Prefs.enabled(c) && !accessibilityOn(c) && Settings.canDrawOverlays(c)) {
            runCatching { ContextCompat.startForegroundService(c, overlay) }
        } else {
            c.stopService(overlay)
            if (!Prefs.enabled(c)) NativeBar.apply(false)
        }
    }
}

class StatusBarAccessibilityService : AccessibilityService() {
    private var controller: BarController? = null

    override fun onServiceConnected() {
        stopService(Intent(this, OverlayService::class.java))
        controller = BarController(this, aboveSystemBar = true).also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfigurationChanged(newConfig)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        controller?.stop()
        controller = null
        return false
    }
}

class OverlayService : Service() {
    private var controller: BarController? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) Prefs.setEnabled(this, false)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("bar", "Status bar", NotificationManager.IMPORTANCE_MIN))
        val stop = PendingIntent.getService(this, 1, Intent(this, OverlayService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, "bar")
            .setSmallIcon(R.drawable.ic_bar)
            .setContentTitle("GRIM status bar is running")
            .addAction(Notification.Action.Builder(null, "Turn off and restore", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, notification)
        if (!Prefs.enabled(this) || !Settings.canDrawOverlays(this)) {
            NativeBar.init(this)
            NativeBar.apply(false)
            stopSelf()
            return START_NOT_STICKY
        }
        if (controller == null) controller = BarController(this, aboveSystemBar = false).also { it.start() }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        controller?.stop()
        controller = null
        super.onDestroy()
    }

    private companion object { const val STOP = "stop" }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Engine.sync(context)
}

class BarTileService : TileService() {
    override fun onStartListening() = render()

    override fun onClick() {
        Prefs.setEnabled(this, !Prefs.enabled(this))
        Engine.sync(this)
        render()
    }

    private fun render() {
        qsTile?.apply {
            state = if (Prefs.enabled(this@BarTileService)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }
}
