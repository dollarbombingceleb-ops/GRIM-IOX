package com.grimsystems.iosstatusbar

import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat

/** Feeds notifications, calls, screen-recorder notices and media sessions into [Hub]. */
class ActivityNotificationService : NotificationListenerService() {
    private var sessions: MediaSessionManager? = null
    private val watched = mutableMapOf<MediaController, MediaController.Callback>()
    private val alerted = mutableSetOf<String>()
    private val me by lazy { ComponentName(this, ActivityNotificationService::class.java) }

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    override fun onListenerConnected() {
        sessions = getSystemService(MediaSessionManager::class.java)
        runCatching {
            sessions?.addOnActiveSessionsChangedListener(sessionsChanged, me, Handler(Looper.getMainLooper()))
            watch(sessions?.getActiveSessions(me).orEmpty())
        }
        runCatching { activeNotifications?.forEach { handle(it, fresh = false) } }
    }

    override fun onListenerDisconnected() {
        sessions?.removeOnActiveSessionsChangedListener(sessionsChanged)
        watch(emptyList())
        Hub.removeAll("n:")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn, fresh = true)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        alerted.remove(sbn.key)
        Hub.remove("n:${sbn.key}")
    }

    private fun handle(sbn: StatusBarNotification, fresh: Boolean) {
        val n = sbn.notification
        val x = n.extras
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = x.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val key = "n:${sbn.key}"
        val now = System.currentTimeMillis()
        val icon = runCatching { packageManager.getApplicationIcon(sbn.packageName) }.getOrNull()
        val app = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault("")

        if (Priority.isScreenRecorder(sbn.packageName, n.channelId.orEmpty(), "$title $text", sbn.isOngoing)) {
            val old = Hub.get(key)
            val started = old?.since ?: n.`when`.takeIf { it in (now - 86_400_000)..now } ?: now
            Hub.put(Activity(key, Kind.RECORDING, "Screen recording", since = started,
                expandedUntil = old?.expandedUntil ?: (now + 3000), open = n.contentIntent))
            return
        }
        if (sbn.packageName == packageName) return

        if (n.category == Notification.CATEGORY_CALL) {
            val active = x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
            val status = when {
                active -> "On call"
                n.fullScreenIntent != null -> "Incoming call"
                else -> "Calling"
            }
            val old = Hub.get(key)
            Hub.put(Activity(key, Kind.CALL, title.ifEmpty { app }, status, icon, since = if (active) n.`when` else 0,
                expandedUntil = if (status == "Incoming call") now + 30_000 else old?.expandedUntil ?: (now + 3000),
                open = n.fullScreenIntent ?: n.contentIntent))
            return
        }

        if (!fresh || sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.category == Notification.CATEGORY_TRANSPORT) return
        if (n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 && sbn.key in alerted) return
        val ranking = Ranking()
        if (!currentRanking.getRanking(sbn.key, ranking) || ranking.importance < NotificationManager.IMPORTANCE_DEFAULT) return
        if (!ranking.matchesInterruptionFilter()) return
        alerted.add(sbn.key)
        val kind = if (ranking.importance >= NotificationManager.IMPORTANCE_HIGH) Kind.IMPORTANT else Kind.NOTICE
        Hub.put(Activity(key, kind, title.ifEmpty { app }, text.ifEmpty { app }, icon, since = now,
            expiresAt = now + 5000, expandedUntil = now + 5000, open = n.contentIntent))
    }

    private fun watch(list: List<MediaController>) {
        watched.forEach { (c, cb) -> c.unregisterCallback(cb) }
        watched.clear()
        list.forEach { c ->
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = publishMedia()
                override fun onMetadataChanged(metadata: MediaMetadata?) = publishMedia()
                override fun onSessionDestroyed() = publishMedia()
            }
            c.registerCallback(cb, Handler(Looper.getMainLooper()))
            watched[c] = cb
        }
        publishMedia()
    }

    private fun publishMedia() {
        val c = watched.keys.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: watched.keys.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED && Hub.get("music") != null }
        if (c == null) { Hub.remove("music"); return }
        val m = c.metadata
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        val old = Hub.get("music")
        val title = m?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Playing"
        val now = System.currentTimeMillis()
        val art = m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val icon = art?.let { android.graphics.drawable.BitmapDrawable(resources, it) }
            ?: runCatching { packageManager.getApplicationIcon(c.packageName) }.getOrNull()
        Hub.put(Activity(
            "music", Kind.MUSIC, title, m?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(), icon,
            since = old?.since ?: now,
            // A paused player leaves the Island after 30 seconds.
            expiresAt = if (playing) Long.MAX_VALUE else now + 30_000,
            expandedUntil = if (old?.title != title) now + 3000 else old.expandedUntil,
            playing = playing, open = c.sessionActivity,
            action = { if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play() },
        ))
    }
}

/** Charging, full and low-battery moments from the system battery broadcast. */
class BatteryMonitor(private val context: Context) {
    private var plugged: Boolean? = null
    private var wasFull = false
    private var wasLow = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = read(i)
    }

    private fun read(i: Intent) {
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val raw = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        if (raw < 0 || scale <= 0) return
        val level = raw * 100 / scale
        val nowPlugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val full = nowPlugged && i.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_FULL
        val low = !nowPlugged && level <= 20
        fun show(title: String) {
            val now = System.currentTimeMillis()
            Hub.put(Activity("battery", Kind.CHARGE, title, "$level%", since = now, expiresAt = now + 4500,
                expandedUntil = now + 4500, level = level))
        }
        when {
            full && !wasFull && plugged != null -> show("Fully charged")
            nowPlugged && plugged == false -> show("Charging")
            low && !wasLow -> show("Low battery")
            !nowPlugged && plugged == true -> Hub.remove("battery")
        }
        plugged = nowPlugged
        wasFull = full
        wasLow = low
    }

    fun start() {
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_EXPORTED)
            ?.let(::read)
    }

    fun stop() { runCatching { context.unregisterReceiver(receiver) }; Hub.remove("battery") }
}

/**
 * Android 14 has no public "is the screen being recorded" callback. With Shizuku we ask the system's
 * media projection service; without it we rely on the recorder's notification.
 */
class ProjectionMonitor(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    private var running = false

    private val poll = object : Runnable {
        override fun run() {
            if (!running) return
            if (power.isInteractive) NativeBar.capturing { on ->
                if (!running) return@capturing
                if (on) {
                    if (Hub.get("projection") == null) {
                        val now = System.currentTimeMillis()
                        Hub.put(Activity("projection", Kind.RECORDING, "Screen capture", since = now, expandedUntil = now + 3000))
                    }
                } else Hub.remove("projection")
            }
            main.postDelayed(this, 2000)
        }
    }

    fun start() { if (!running) { running = true; main.post(poll) } }
    fun stop() { running = false; main.removeCallbacks(poll); Hub.remove("projection") }
}

object Access {
    fun notifications(c: Context): Boolean {
        val me = ComponentName(c, ActivityNotificationService::class.java)
        return Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == me }
    }
}
