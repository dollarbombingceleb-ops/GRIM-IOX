package com.grimsystems.ioslauncher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.*
import org.json.JSONArray

private val yellow = Color(0xFFFFD60A)

fun Context.open(action: String, data: Uri? = null) {
    runCatching { startActivity(Intent(action).apply { if (data != null) this.data = data }) }
        .onFailure { android.widget.Toast.makeText(this, "Not available on this phone", android.widget.Toast.LENGTH_SHORT).show() }
}

@Composable
fun Notes(onClose: () -> Unit) {
    val prefs = LocalContext.current.settingsPrefs()
    val notes = remember {
        val a = JSONArray(prefs.getString("notes", "[]"))
        mutableStateListOf<String>().apply { for (i in 0 until a.length()) add(a.getString(i)) }
    }
    var editing by remember { mutableIntStateOf(-1) }
    fun save() = prefs.edit().putString("notes", JSONArray(notes.toList()).toString()).apply()
    fun back() { if (editing >= 0) { if (notes[editing].isBlank()) notes.removeAt(editing); save(); editing = -1 } else onClose() }
    androidx.activity.compose.BackHandler { back() }
    Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp).imePadding()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            T(if (editing >= 0) "‹ Notes" else "‹ Home", 17, yellow, modifier = Modifier.clickable { back() }.padding(8.dp))
            T(if (editing >= 0) "Delete" else "New", 17, yellow, modifier = Modifier.clickable {
                if (editing >= 0) { notes.removeAt(editing); editing = -1; save() } else { notes.add(0, ""); editing = 0 }
            }.padding(8.dp))
        }
        if (editing >= 0) BasicTextField(notes[editing], { notes[editing] = it; save() }, Modifier.fillMaxSize().padding(8.dp),
            textStyle = TextStyle(color = Color.White, fontSize = 18.sp), cursorBrush = SolidColor(yellow))
        else {
            T("Notes", 34, Color.White, FontWeight.Bold, Modifier.padding(8.dp))
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                notes.forEachIndexed { i, n ->
                    Column(Modifier.fillMaxWidth().liquid(18.dp, 0.1f).clickable { editing = i }.padding(16.dp, 10.dp)) {
                        T(n.lineSequence().first().ifBlank { "New Note" }, 17, Color.White, FontWeight.SemiBold, lines = 1)
                        T(n.lineSequence().drop(1).joinToString(" ").ifBlank { "No additional text" }, 14, Color.Gray, lines = 1)
                    }
                }
                if (notes.isEmpty()) T("No Notes", 17, Color.Gray, modifier = Modifier.padding(8.dp))
            }
        }
    }
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp).liquid(22.dp, 0.11f), content = content)

@Composable
private fun Item(icon: String, color: Color, label: String, value: String = "›", onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(14.dp, 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).liquidColor(color), contentAlignment = Alignment.Center) { T(icon, 15, Color.White) }
        T(label, 17, Color.White, modifier = Modifier.padding(start = 14.dp).weight(1f))
        T(value, 15, Color.Gray)
    }

private fun Modifier.liquidColor(c: Color) = background(c, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))

@Composable
fun IosSettings(onClose: () -> Unit, onDefaultHome: () -> Unit) {
    val context = LocalContext.current
    val prefs = context.settingsPrefs()
    val audio = context.getSystemService(AudioManager::class.java)
    var page by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var first by remember { mutableStateOf("") }
    var entry by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    androidx.activity.compose.BackHandler { if (page.isEmpty()) onClose() else page = "" }

    Column(Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState()).padding(16.dp)) {
        T(if (page.isEmpty()) "‹ Home" else "‹ Settings", 17, Color(0xFF0A84FF),
            modifier = Modifier.clickable { if (page.isEmpty()) onClose() else page = "" }.padding(vertical = 8.dp))
        T(page.ifEmpty { "Settings" }, 34, Color.White, FontWeight.Bold, Modifier.padding(bottom = 14.dp))
        when (page) {
            "" -> {
                Group {
                    Item("✈", Color(0xFFFF9F0A), "Airplane Mode") { context.open(Settings.ACTION_AIRPLANE_MODE_SETTINGS) }
                    Item("≋", Color(0xFF0A84FF), "Wi-Fi") { context.open(Settings.ACTION_WIFI_SETTINGS) }
                    Item("ᛒ", Color(0xFF0A84FF), "Bluetooth") { context.open(Settings.ACTION_BLUETOOTH_SETTINGS) }
                    Item("▮", Color(0xFF34C759), "Mobile Service") { context.open(Settings.ACTION_DATA_ROAMING_SETTINGS) }
                }
                Group {
                    Item("🔔", Color(0xFFFF3B30), "Notifications") { context.open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
                    Item("🔊", Color(0xFFFF375F), "Sounds & Haptics") { page = "Sounds & Haptics" }
                    Item("🌙", Color(0xFF5E5CE6), "Focus") { context.open("android.settings.ZEN_MODE_SETTINGS") }
                }
                Group {
                    Item("⚙", Color(0xFF8E8E93), "General") { page = "General" }
                    Item("◎", Color(0xFF8E8E93), "Control Center & Dynamic Island") { context.open(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
                    var replace by remember { mutableStateOf(prefs.getBoolean("replaceShade", true)) }
                    Item("▤", Color(0xFF8E8E93), "Replace Android's Shade", if (replace) "On" else "Off") {
                        replace = !replace; prefs.edit().putBoolean("replaceShade", replace).apply()
                    }
                    Item("☀", Color(0xFF0A84FF), "Display & Wallpaper") { page = "Display & Wallpaper" }
                    Item("🔒", Color(0xFF34C759), "Passcode", if (context.passcodeSet()) "On" else "Off") {
                        first = ""; entry = ""; message = ""; page = "Passcode"
                    }
                    Item("✦", Color(0xFFBF5AF2), "Grimsy") { context.open(Settings.ACTION_VOICE_INPUT_SETTINGS) }
                    Item("▦", Color(0xFF5856D6), "Home Screen") { onDefaultHome() }
                }
                Group {
                    Item("▣", Color(0xFF8E8E93), "Apps") { context.open(Settings.ACTION_APPLICATION_SETTINGS) }
                    Item("✋", Color(0xFF0A84FF), "Privacy & Security") { context.open(Settings.ACTION_SECURITY_SETTINGS) }
                    Item("⚡", Color(0xFF34C759), "Battery",
                        "${context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%") {
                        context.open(Intent.ACTION_POWER_USAGE_SUMMARY)
                    }
                    Item("…", Color(0xFF8E8E93), "All Android Settings") { context.open(Settings.ACTION_SETTINGS) }
                }
            }
            "General" -> {
                val disk = StatFs(Environment.getDataDirectory().path)
                val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
                Group {
                    Item("i", Color.Gray, "Name", "${Build.MANUFACTURER} ${Build.MODEL}") {}
                    Item("A", Color.Gray, "Android Version", Build.VERSION.RELEASE) {}
                    Item("▤", Color.Gray, "Storage Free", "${disk.availableBytes / 1_000_000_000} of ${disk.totalBytes / 1_000_000_000} GB") {
                        context.open(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                    }
                    Item("▥", Color.Gray, "Memory Free", "${memory.availMem / 1_000_000} MB") {}
                }
                Group {
                    Item("🌐", Color.Gray, "Language & Region") { context.open(Settings.ACTION_LOCALE_SETTINGS) }
                    Item("⌨", Color.Gray, "Keyboard") { context.open(Settings.ACTION_INPUT_METHOD_SETTINGS) }
                    Item("🕒", Color.Gray, "Date & Time") { context.open(Settings.ACTION_DATE_SETTINGS) }
                }
            }
            "Sounds & Haptics" -> Group {
                for ((label, stream) in listOf("Media" to AudioManager.STREAM_MUSIC, "Ringer" to AudioManager.STREAM_RING,
                    "Alarm" to AudioManager.STREAM_ALARM)) {
                    var v by remember { mutableFloatStateOf(audio.getStreamVolume(stream).toFloat()) }
                    T(label, 15, Color.White, modifier = Modifier.padding(16.dp, 8.dp))
                    Slider(v, { v = it; runCatching { audio.setStreamVolume(stream, it.toInt(), 0) } },
                        Modifier.padding(horizontal = 16.dp), valueRange = 0f..audio.getStreamMaxVolume(stream).toFloat())
                }
                Item("♪", Color(0xFFFF375F), "Ringtones & vibration") { context.open(Settings.ACTION_SOUND_SETTINGS) }
            }
            "Display & Wallpaper" -> Group {
                Item("▧", Color(0xFF32ADE6), "Choose Wallpaper") { context.open(Intent.ACTION_SET_WALLPAPER) }
                Item("☀", Color(0xFF0A84FF), "Brightness & Dark Mode") { context.open(Settings.ACTION_DISPLAY_SETTINGS) }
            }
            "Passcode" -> {
                key(tick) {
                    T("A 4-digit passcode for the iOS-style lock screen. It needs Control Center & Dynamic Island turned on. " +
                        "Someone who knows Android can get past it, so it is weaker than Android's screen lock.", 14, Color.Gray,
                        modifier = Modifier.padding(bottom = 14.dp))
                    Group {
                        T(if (first.isEmpty()) "Enter new passcode" else "Enter it again", 15, Color.White, modifier = Modifier.padding(16.dp, 8.dp))
                        BasicTextField(entry, { entry = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth().padding(16.dp),
                            textStyle = TextStyle(color = Color.White, fontSize = 30.sp, letterSpacing = 14.sp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(), cursorBrush = SolidColor(Color.White))
                        if (entry.length == 4) Item("✓", Color(0xFF34C759), "Continue", "") {
                            if (first.isEmpty()) { first = entry; entry = "" }
                            else if (first == entry) {
                                val salt = java.util.UUID.randomUUID().toString()
                                prefs.edit().putString("salt", salt).putString("pin", hashPin(entry, salt)).apply()
                                message = "Passcode saved"; first = ""; entry = ""; tick++
                            } else { message = "Passcodes did not match"; first = ""; entry = "" }
                        }
                    }
                    if (message.isNotEmpty()) T(message, 15, Color(0xFF34C759), modifier = Modifier.padding(8.dp))
                    if (context.passcodeSet()) Group {
                        Item("✕", Color(0xFFFF3B30), "Turn Passcode Off", "") {
                            prefs.edit().remove("pin").remove("salt").putBoolean("locked", false).apply(); message = "Passcode off"; tick++
                        }
                    }
                }
            }
        }
    }
}
