package com.grimsystems.iosstatusbar

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    /** Bumped whenever permissions or Shizuku state may have changed. */
    private var tick by mutableIntStateOf(0)
    private val nativeListener: () -> Unit = { tick++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        NativeBar.init(this)
        setContent { App() }
    }

    override fun onResume() {
        super.onResume()
        NativeBar.listen(nativeListener)
        Engine.sync(this)
        tick++
    }

    override fun onPause() {
        NativeBar.unlisten(nativeListener)
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        tick++
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }
    }

    private val appUri get() = Uri.parse("package:$packageName")

    @Composable
    private fun App() {
        val dark = isSystemInDarkTheme()
        val colors = if (dark) darkColorScheme(
            primary = Color(0xFF0A84FF), onPrimary = Color.White, background = Color.Black,
            surface = Color(0xFF1C1C1E), onBackground = Color.White, onSurface = Color.White,
        ) else lightColorScheme(
            primary = Color(0xFF007AFF), background = Color(0xFFF2F2F7), surface = Color.White,
        )
        var onboarded by remember { mutableStateOf(Prefs.onboarded(this)) }
        var settings by remember { mutableStateOf(Prefs.load(this)) }
        var enabled by remember(tick) { mutableStateOf(Prefs.enabled(this)) }

        fun save(s: BarSettings) { settings = s; Prefs.save(this, s) }
        fun custom(s: BarSettings) = save(s.copy(preset = Preset.CUSTOM))

        MaterialTheme(colorScheme = colors) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("GRIM iOS STATUS BAR", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("Your Android. The iPhone experience.", color = Color.Gray)
                    Preview(settings)

                    if (!onboarded) {
                        Text("This app replaces only your status bar. Grant each permission below, then continue. You can turn it off at any time.")
                        Setup()
                        Compatibility()
                        Button({ Prefs.setOnboarded(this@MainActivity); onboarded = true }, Modifier.fillMaxWidth()) { Text("Continue") }
                        return@Column
                    }

                    Section("Replacement") {
                        Toggle("Enable GRIM status bar", enabled) {
                            enabled = it
                            Prefs.setEnabled(this@MainActivity, it)
                            Engine.sync(this@MainActivity)
                        }
                        Text(modeText(), color = Color.Gray, fontSize = 13.sp)
                        OutlinedButton({
                            enabled = false
                            Prefs.setEnabled(this@MainActivity, false)
                            Engine.sync(this@MainActivity)
                            NativeBar.apply(false)
                        }) { Text("Restore Android status bar now") }
                    }

                    IslandSection()
                    Section("Preset") {
                        Choices(Preset.entries, settings.preset, ::presetName) { save(settings.withPreset(it)) }
                    }
                    Section("Appearance") {
                        Choices(Appearance.entries, settings.appearance, { it.name.lowercase().replaceFirstChar(Char::uppercase) }) { save(settings.copy(appearance = it)) }
                        Text("Auto follows the phone's light/dark theme. Android does not let an overlay see the colours behind it.", color = Color.Gray, fontSize = 13.sp)
                    }
                    Section("Clock") {
                        Choices(TimeFormat.entries, settings.timeFormat, { mapOf(TimeFormat.SYSTEM to "System", TimeFormat.H12 to "12-hour", TimeFormat.H24 to "24-hour")[it]!! }) { save(settings.copy(timeFormat = it)) }
                        Toggle("Centre the time", settings.timeCentered) { custom(settings.copy(timeCentered = it)) }
                        Slide("Text size", settings.textScale, 0.75f..1.3f) { custom(settings.copy(textScale = it)) }
                    }
                    Section("Icons") {
                        Toggle("Battery percentage", settings.showPercent) { custom(settings.copy(showPercent = it)) }
                        Toggle("Percentage inside battery", settings.percentInside) { custom(settings.copy(percentInside = it)) }
                        Toggle("Cellular signal", settings.showCellular) { custom(settings.copy(showCellular = it)) }
                        Toggle("4G / 5G label (needs Phone permission)", settings.showNetworkType) {
                            custom(settings.copy(showNetworkType = it))
                            if (it) requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 2)
                        }
                        Slide("Icon size", settings.iconScale, 0.75f..1.3f) { custom(settings.copy(iconScale = it)) }
                    }
                    Section("Position") {
                        Slide("Side margin", settings.sidePadding, 0f..48f) { custom(settings.copy(sidePadding = it)) }
                        Slide("Vertical position", settings.verticalOffset, -8f..8f) { custom(settings.copy(verticalOffset = it)) }
                        Slide("Icon spacing", settings.spacing, 2f..12f) { custom(settings.copy(spacing = it)) }
                    }
                    Section("Behaviour") {
                        Toggle("Charging animation", settings.animations) { save(settings.copy(animations = it)) }
                        Toggle("Hide in full-screen apps", settings.hideFullscreen) { save(settings.copy(hideFullscreen = it)) }
                        Toggle("Compatibility hiding", settings.deepHide) { save(settings.copy(deepHide = it)) }
                        Text("Use only if native icons stay visible. It changes a system setting that survives reboot; turning the bar off restores it.", color = Color.Gray, fontSize = 13.sp)
                    }
                    Setup()
                    Compatibility()
                }
            }
        }
    }

    private fun presetName(p: Preset) = when (p) {
        Preset.CLASSIC -> "Classic iPhone"
        Preset.PRO -> "iPhone Pro"
        Preset.MINIMAL -> "Minimal iOS"
        Preset.CUSTOM -> "Custom"
    }

    private fun modeText(): String {
        tick
        val a11y = Engine.accessibilityOn(this)
        val overlay = Settings.canDrawOverlays(this)
        val shizuku = NativeBar.status(this) == ShizukuStatus.READY
        val mode = when {
            shizuku && (a11y || overlay) -> "Ready: native icons are hidden and the GRIM bar takes their place."
            NativeBar.hidden -> "Native icons hidden."
            else -> "The GRIM bar stays off until Shizuku hides Android's icons, so you never see a black strip or doubled icons."
        }
        return if (NativeBar.message.isEmpty()) mode else "$mode\n${NativeBar.message}"
    }

    @Composable
    private fun IslandSection() {
        var on by remember(tick) { mutableStateOf(Prefs.island(this)) }
        var report by remember { mutableStateOf("") }
        fun turn(v: Boolean) {
            on = v
            Prefs.setIsland(this, v)
            Engine.sync(this)
        }
        fun demo(kind: Kind, title: String, sub: String, level: Int = -1) {
            if (!on) turn(true)
            val now = System.currentTimeMillis()
            Hub.put(Activity("preview", kind, title, sub, since = now - 1000, expiresAt = now + 8000,
                expandedUntil = now + 3500, playing = kind == Kind.MUSIC, level = level))
        }
        Section("Dynamic Island") {
            Toggle("Enable Dynamic Island", on, ::turn)
            Text("Previews are samples shown for 8 seconds.", color = Color.Gray, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ demo(Kind.RECORDING, "Preview: recording", "") }) { Text("Record") }
                OutlinedButton({ demo(Kind.MUSIC, "Preview track", "Sample artist") }) { Text("Music") }
                OutlinedButton({ demo(Kind.CHARGE, "Preview: charging", "80%", 80) }) { Text("Charge") }
            }
            Step("Notification access (calls, music, alerts)", Access.notifications(this@MainActivity), "Allow") {
                open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            Text("To record your screen with the Island in it, choose Entire screen, not A single app. Tapping works when the Accessibility overlay is on.", color = Color.Gray, fontSize = 13.sp)
        }
        Section("Troubleshooting") {
            Text("Shizuku: ${NativeBar.status(this@MainActivity).name.lowercase().replace('_', ' ')}")
            Text(NativeBar.message.ifEmpty { "No hide attempt yet." }, color = Color.Gray, fontSize = 13.sp)
            if (report.isNotEmpty()) Text(report, fontSize = 12.sp)
            OutlinedButton({ NativeBar.report { report = it } }) { Text("Check native bar flags") }
            OutlinedButton({ Prefs.restart(this@MainActivity); Engine.sync(this@MainActivity) }) { Text("Restart interface") }
        }
    }

    @Composable
    private fun Setup() {
        tick
        val shizuku = NativeBar.status(this@MainActivity)
        Section("Permissions") {
            Step("1. Display over other apps", Settings.canDrawOverlays(this@MainActivity), "Allow") {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, appUri))
            }
            Step("2. Accessibility overlay (recommended)", Engine.accessibilityOn(this@MainActivity), "Open") {
                open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            Text("Only used to draw above Android's bar. It cannot read your screen. If Android says \"Restricted setting\", open App info, tap the three dots, Allow restricted settings.", color = Color.Gray, fontSize = 13.sp)
            OutlinedButton({ open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri)) }) { Text("App info") }
            Step("3. Shizuku (hides native icons)", shizuku == ShizukuStatus.READY, if (shizuku == ShizukuStatus.NOT_AUTHORISED) "Authorise" else "Get Shizuku") {
                if (shizuku == ShizukuStatus.NOT_AUTHORISED) NativeBar.requestPermission()
                else packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let(::open)
                    ?: open(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
            }
            Text(
                "Shizuku needs no root. Turn on Developer options (tap Build number 7 times), open Shizuku, choose Start via Wireless debugging (Android 11+), pair, tap Start, then return here and tap Authorise. After a reboot, start Shizuku again.",
                color = Color.Gray, fontSize = 13.sp,
            )
            val ignoring = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
            Step("4. Unrestricted battery (optional)", ignoring, "Allow") {
                open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, appUri))
            }
            if (Build.VERSION.SDK_INT >= 33) {
                Step("5. Notification (optional)", checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == 0, "Allow") {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                }
            }
        }
    }

    @Composable
    private fun Compatibility() {
        tick
        val s = NativeBar.status(this@MainActivity)
        fun yes(b: Boolean) = if (b) "Yes" else "No"
        Section("Compatibility check") {
            listOf(
                "Manufacturer" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "Overlay permission" to yes(Settings.canDrawOverlays(this@MainActivity)),
                "Accessibility overlay" to yes(Engine.accessibilityOn(this@MainActivity)),
                "Shizuku installed" to yes(s != ShizukuStatus.NOT_INSTALLED),
                "Shizuku running" to yes(s == ShizukuStatus.READY || s == ShizukuStatus.NOT_AUTHORISED),
                "Shizuku authorised" to yes(s == ShizukuStatus.READY),
                "Native icons hidden" to if (NativeBar.hidden) "Confirmed" else "Not confirmed",
            ).forEach { (k, v) ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(k); Text(v, color = Color.Gray) }
            }
        }
    }

    @Composable
    private fun Preview(settings: BarSettings) {
        var state by remember { mutableStateOf(DeviceState()) }
        DisposableEffect(Unit) {
            val monitor = DeviceMonitor(applicationContext) { state = it }
            monitor.start()
            onDispose { monitor.stop() }
        }
        val backgrounds = listOf(
            SolidColor(Color.White) to Appearance.LIGHT,
            SolidColor(Color.Black) to Appearance.DARK,
            Brush.horizontalGradient(listOf(Color(0xFF5E5CE6), Color(0xFFFF375F))) to Appearance.DARK,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            backgrounds.forEach { (brush, look) ->
                AndroidView(
                    factory = { BarView(it) },
                    update = {
                        it.settings = if (settings.appearance == Appearance.AUTO) settings.copy(appearance = look) else settings
                        it.device = state
                    },
                    modifier = Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(12.dp)).background(brush),
                )
            }
        }
    }

    @Composable
    private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
        Column {
            Text(title.uppercase(), color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }

    @Composable
    private fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Switch(value, change)
        }
    }

    @Composable
    private fun Slide(label: String, value: Float, range: ClosedFloatingPointRange<Float>, change: (Float) -> Unit) {
        Column {
            Text(label)
            Slider(value, change, valueRange = range)
        }
    }

    @Composable
    private fun <T> Choices(options: List<T>, selected: T, name: (T) -> String, pick: (T) -> Unit) {
        options.forEach { o ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(o == selected, { pick(o) })
                Text(name(o))
            }
        }
    }

    @Composable
    private fun Step(label: String, done: Boolean, action: String, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            if (done) Text("Done", color = Color(0xFF34C759)) else TextButton(onClick) { Text(action) }
        }
    }
}
