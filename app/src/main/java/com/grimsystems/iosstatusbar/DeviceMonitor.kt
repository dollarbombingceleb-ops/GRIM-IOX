package com.grimsystems.iosstatusbar

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/** null / -1 means "Android did not tell us"; nothing is invented. */
data class DeviceState(
    val battery: Int = -1,
    val charging: Boolean = false,
    val full: Boolean = false,
    val saver: Boolean = false,
    val wifiLevel: Int? = null,
    val cellLevel: Int? = null,
    val noSim: Boolean = false,
    val airplane: Boolean = false,
    val networkType: String? = null,
)

class DeviceMonitor(private val context: Context, private val onChange: (DeviceState) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var state = DeviceState()
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private var telephonyCallback: Any? = null
    private var started = false

    private fun update(change: DeviceState.() -> DeviceState) {
        main.post {
            val next = state.change()
            state = next
            if (started) onChange(next)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> readBattery(intent)
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> update { copy(saver = power.isPowerSaveMode) }
                else -> readRadio()
            }
        }
    }

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) {
            val strength = caps.signalStrength
            val level = if (strength == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) 3 else {
                @Suppress("DEPRECATION")
                (WifiManager.calculateSignalLevel(strength, 3) + 1)
            }
            update { copy(wifiLevel = level) }
        }

        override fun onLost(n: Network) = update { copy(wifiLevel = null) }
    }

    fun start() {
        if (started) return
        started = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction("android.intent.action.SIM_STATE_CHANGED")
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)?.let(::readBattery)
        update { copy(saver = power.isPowerSaveMode) }
        connectivity.registerNetworkCallback(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), network
        )
        listenCellular()
        readRadio()
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { context.unregisterReceiver(receiver) }
        runCatching { connectivity.unregisterNetworkCallback(network) }
        val cb = telephonyCallback ?: return
        if (Build.VERSION.SDK_INT >= 31) telephony?.unregisterTelephonyCallback(cb as TelephonyCallback)
        else @Suppress("DEPRECATION") telephony?.listen(cb as PhoneStateListener, PhoneStateListener.LISTEN_NONE)
    }

    private fun readBattery(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        update {
            copy(
                battery = if (level < 0 || scale <= 0) -1 else level * 100 / scale,
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING,
                full = status == BatteryManager.BATTERY_STATUS_FULL,
            )
        }
    }

    private fun readRadio() {
        val airplane = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        val noSim = telephony == null || telephony.simState == TelephonyManager.SIM_STATE_ABSENT
        val type = networkType()
        update { copy(airplane = airplane, noSim = noSim, networkType = type, cellLevel = if (airplane || noSim) null else cellLevel) }
    }

    private fun networkType(): String? {
        val tm = telephony ?: return null
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null
        val type = runCatching { tm.dataNetworkType }.getOrNull() ?: return null
        return when (type) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_LTE -> "4G"
            TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
            TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS -> "E"
            else -> null
        }
    }

    private fun onSignal(s: SignalStrength) {
        val type = networkType()
        update { copy(cellLevel = if (airplane || noSim) null else s.level, networkType = type) }
    }

    private fun listenCellular() {
        val tm = telephony ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                val cb = object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener {
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) = onSignal(signalStrength)
                }
                tm.registerTelephonyCallback(context.mainExecutor, cb)
                telephonyCallback = cb
            } else {
                @Suppress("DEPRECATION")
                val cb = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) = onSignal(signalStrength)
                }
                @Suppress("DEPRECATION")
                tm.listen(cb, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS)
                telephonyCallback = cb
            }
        }
    }
}
