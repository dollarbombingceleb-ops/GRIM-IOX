package com.grimsystems.iosstatusbar

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import rikka.shizuku.Shizuku
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, NOT_AUTHORISED, READY }

/** Single point of contact with Shizuku. [hidden] is only true after the shell process confirmed it. */
object NativeBar {
    private const val REQUEST = 41
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val token = Binder()
    private var shell: IGrimShell? = null
    private var binding = false
    private var wanted = false
    private lateinit var app: Context
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    @Volatile var hidden = false
        private set
    @Volatile var message = ""
        private set

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky { apply(wanted); changed() }
        Shizuku.addBinderDeadListener { shell = null; binding = false; changed() }
        Shizuku.addRequestPermissionResultListener { _, _ -> apply(wanted); changed() }
    }

    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }
    private fun changed() { main.post { listeners.forEach { it() } } }

    fun status(context: Context): ShizukuStatus {
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!running) {
            val installed = runCatching { context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0) }.isSuccess
            return if (installed) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
        }
        val granted = runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        return if (granted) ShizukuStatus.READY else ShizukuStatus.NOT_AUTHORISED
    }

    fun requestPermission() {
        runCatching { if (Shizuku.pingBinder()) Shizuku.requestPermission(REQUEST) }
    }

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(app.packageName, GrimShellService::class.java.name))
            .daemon(true).processNameSuffix("shell").version(BuildConfig.VERSION_CODE).debuggable(false)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            shell = IGrimShell.Stub.asInterface(service)
            binding = false
            apply(wanted)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            shell = null
            binding = false
        }
    }

    fun capturing(result: (Boolean) -> Unit) {
        val s = shell ?: return
        io.execute {
            val on = runCatching { s.capturing() }.getOrNull() ?: return@execute
            main.post { result(on) }
        }
    }

    fun report(result: (String) -> Unit) {
        val s = shell ?: return result("Shizuku service not connected")
        io.execute {
            val r = runCatching { s.report() }.getOrElse { "Failed: ${it.message}" }
            main.post { result(r) }
        }
    }

    /** Ask for the native icons to be hidden or restored. Safe to call repeatedly. */
    fun apply(hide: Boolean) {
        wanted = hide
        if (status(app) != ShizukuStatus.READY) {
            // Without Shizuku nothing can be changed or verified.
            hidden = false
            changed()
            return
        }
        val s = shell
        if (s == null) {
            if (!binding) {
                binding = true
                runCatching { Shizuku.bindUserService(args, connection) }
                    .onFailure { binding = false; message = "Shizuku service failed: ${it.message}" }
            }
            return
        }
        val deep = Prefs.load(app).deepHide
        io.execute {
            runCatching {
                if (hide) {
                    hidden = s.hide(token, deep)
                    message = if (hidden) "Android confirmed the native icons are hidden."
                    else "This phone ignored the hide request. Try Compatibility hiding."
                } else {
                    s.restore()
                    hidden = false
                    message = "Native status bar restored."
                }
                Prefs.setHiddenThisBoot(app, hidden)
            }.onFailure { message = "Shizuku call failed: ${it.message}" }
            changed()
        }
    }
}
