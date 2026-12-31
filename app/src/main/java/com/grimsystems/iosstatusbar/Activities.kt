package com.grimsystems.iosstatusbar

import android.app.PendingIntent
import android.graphics.drawable.Drawable
import java.util.concurrent.CopyOnWriteArraySet

/** Declaration order is priority order: the first kind wins the Island. */
enum class Kind { CALL, RECORDING, IMPORTANT, MUSIC, CHARGE, NOTICE }

data class Activity(
    val key: String,
    val kind: Kind,
    val title: String,
    val subtitle: String = "",
    val icon: Drawable? = null,
    /** Wall-clock start for timers, or 0. */
    val since: Long = 0,
    val expiresAt: Long = Long.MAX_VALUE,
    val expandedUntil: Long = 0,
    val playing: Boolean = false,
    val level: Int = -1,
    val open: PendingIntent? = null,
    val action: (() -> Unit)? = null,
)

object Priority {
    fun pick(all: Collection<Activity>, now: Long): Activity? =
        all.filter { it.expiresAt > now }.minWithOrNull(compareBy<Activity> { it.kind.ordinal }.thenByDescending { it.since })

    fun isScreenRecorder(pkg: String, channel: String, text: String, ongoing: Boolean): Boolean {
        if (!ongoing) return false
        val p = pkg.lowercase()
        val ch = channel.lowercase()
        val t = text.lowercase()
        return "screenrecord" in p || "screenrecorder" in p || "screen_record" in ch || "screenrecord" in ch ||
            ("screen" in t && "record" in t && (p == "com.android.systemui" || "record" in p))
    }

    /** `dumpsys media_projection` names the projection type when something captures the screen. */
    fun isCapturing(dump: String) = "TYPE_SCREEN_CAPTURE" in dump

    fun timer(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
}

/** All monitors publish here. Main thread only. */
object Hub {
    private val items = LinkedHashMap<String, Activity>()
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    fun put(a: Activity) { items[a.key] = a; changed() }
    fun remove(key: String) { if (items.remove(key) != null) changed() }
    fun get(key: String) = items[key]
    fun removeAll(prefix: String) { if (items.keys.removeAll { it.startsWith(prefix) }) changed() }

    fun current(now: Long = System.currentTimeMillis()): Activity? {
        items.values.removeAll { it.expiresAt <= now }
        return Priority.pick(items.values, now)
    }

    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }
    private fun changed() { listeners.forEach { it() } }
}
