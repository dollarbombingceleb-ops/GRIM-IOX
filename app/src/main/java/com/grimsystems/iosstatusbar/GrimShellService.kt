package com.grimsystems.iosstatusbar

import android.content.Context
import android.os.IBinder
import androidx.annotation.Keep
import kotlin.system.exitProcess

/**
 * Runs as the shell user inside Shizuku. It watches the app: if the app dies
 * (crash, force stop, uninstall) the native status bar is restored.
 */
class GrimShellService() : IGrimShell.Stub() {
    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    private var client: IBinder? = null
    private val death = IBinder.DeathRecipient {
        restore()
        exitProcess(0)
    }

    private fun run(vararg cmd: String): String {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        return out.trim()
    }

    @Synchronized
    override fun hide(client: IBinder, deep: Boolean): Boolean {
        if (this.client != client) {
            runCatching { this.client?.unlinkToDeath(death, 0) }
            this.client = client
            client.linkToDeath(death, 0)
        }
        run("cmd", "statusbar", "send-disable-flag", "system-icons", "clock", "notification-icons")
        val flagged = Logic.nativeIconsHidden(run("dumpsys", "statusbar"))
        if (deep) blacklist() else unblacklist()
        return flagged || (deep && run("settings", "get", "secure", "icon_blacklist") == SLOTS)
    }

    @Synchronized
    override fun restore() {
        run("cmd", "statusbar", "send-disable-flag", "none")
        unblacklist()
    }

    /** Fallback for builds that ignore disable flags. The old value is kept in a setting. */
    private fun blacklist() {
        if (run("settings", "get", "secure", BACKUP) == "null") {
            val old = run("settings", "get", "secure", "icon_blacklist")
            run("settings", "put", "secure", BACKUP, if (old == "null" || old.isEmpty()) NONE else old)
        }
        run("settings", "put", "secure", "icon_blacklist", SLOTS)
    }

    private fun unblacklist() {
        val old = run("settings", "get", "secure", BACKUP)
        if (old == "null") return
        if (old == NONE) run("settings", "delete", "secure", "icon_blacklist")
        else run("settings", "put", "secure", "icon_blacklist", old)
        run("settings", "delete", "secure", BACKUP)
    }

    override fun capturing(): Boolean = Priority.isCapturing(run("dumpsys", "media_projection"))

    override fun report(): String = run("dumpsys", "statusbar").lines()
        .filter { "mDisabled" in it }.joinToString("\n") { it.trim() }.ifEmpty { "no disable flags reported" }

    override fun destroy() {
        restore()
        exitProcess(0)
    }

    private companion object {
        const val BACKUP = "grim_icon_blacklist_backup"
        const val NONE = "__none__"
        const val SLOTS = "clock,battery,wifi,mobile,airplane,bluetooth,volume,zen,alarm_clock,rotate,hotspot,vpn,nfc,location,cast,data_saver,headset,ethernet"
    }
}
