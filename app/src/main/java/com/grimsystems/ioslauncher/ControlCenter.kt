package com.grimsystems.ioslauncher

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

private val tile = Color.White.copy(alpha = 0.16f)

private fun Context.start(i: Intent) {
    runCatching { startActivity(i) }.onFailure { Toast.makeText(this, "Not available on this phone", Toast.LENGTH_SHORT).show() }
}

@Composable
fun ControlCenter(onClose: () -> Unit, onCalculator: () -> Unit) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val camera = remember { context.getSystemService(CameraManager::class.java) }
    var torch by remember { mutableStateOf(false) }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) }
    var brightness by remember {
        mutableFloatStateOf(Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
    }

    // Follow the real torch state, including changes made outside this app.
    DisposableEffect(Unit) {
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(id: String, enabled: Boolean) { torch = enabled }
        }
        camera.registerTorchCallback(callback, null)
        onDispose { camera.unregisterTorchCallback(callback) }
    }
    fun toggleTorch() {
        runCatching {
            val id = camera.cameraIdList.first { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            camera.setTorchMode(id, !torch)
        }.onFailure { Toast.makeText(context, "Torch is not available", Toast.LENGTH_SHORT).show() }
    }
    fun media(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
    fun bright(v: Float) {
        if (!Settings.System.canWrite(context)) {
            context.start(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
            return
        }
        brightness = v
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v * 255).toInt().coerceIn(1, 255))
    }

    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f))
        .pointerInput(Unit) { detectTapGestures { onClose() } }.padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        Row(Modifier.fillMaxWidth().height(160.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Android does not let apps flip these directly, so each opens the system panel.
            Column(Modifier.weight(1f).fillMaxHeight().background(tile, RoundedCornerShape(34.dp)),
                verticalArrangement = Arrangement.SpaceEvenly) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Round("✈", 56) { context.start(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }
                    Round("Data", 56, Color(0xFF34C759)) { context.start(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Round("Wi-Fi", 56, Color(0xFF0A84FF)) {
                        context.start(Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS))
                    }
                    Round("ᛒ", 56, Color(0xFF0A84FF)) { context.start(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().background(tile, RoundedCornerShape(34.dp)),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                T("Music", 17, Color.White, FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for ((label, code) in listOf("⏮" to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                        "⏯" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "⏭" to KeyEvent.KEYCODE_MEDIA_NEXT))
                        T(label, 28, Color.White, modifier = Modifier.clickable { media(code) }.padding(6.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(160.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Slider("☀", brightness) { bright(it) }
            Slider("🔊", volume) {
                volume = it
                runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (it * max).toInt(), 0) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Round("🔦", 68, if (torch) Color.White else tile) { toggleTorch() }
            Round("⏱", 68) { context.start(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            Round("=", 68, Color(0xFFFF9F0A)) { onCalculator() }
            Round("📷", 68) { context.start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Round("🌙", 68) { context.start(Intent("android.settings.ZEN_MODE_SETTINGS")) }
            Round("🔋", 68) { context.start(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
            Round("⚙", 68) { context.start(Intent(Settings.ACTION_SETTINGS)) }
            Round("✕", 68) { onClose() }
        }
    }
}

@Composable
private fun Round(label: String, size: Int, color: Color = tile, onClick: () -> Unit) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color).border(0.7.dp, Color.White.copy(alpha = 0.25f), CircleShape)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        T(label, if (label.length > 2) 13 else 24, if (color == Color.White) Color.Black else Color.White, FontWeight.SemiBold)
    }
}

/** Tall iOS-style slider: drag or tap anywhere on it. */
@Composable
private fun Slider(icon: String, value: Float, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    fun level(y: Float, height: Int) = (1f - y / height).coerceIn(0f, 1f)
    Box(Modifier.width(78.dp).fillMaxHeight().clip(RoundedCornerShape(30.dp)).background(tile)
        .pointerInput(Unit) { detectTapGestures { change(level(it.y, size.height)) } }
        .pointerInput(Unit) { detectDragGestures { p, _ -> p.consume(); change(level(p.position.y, size.height)) } },
        contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(value.coerceIn(0f, 1f)).background(Color.White))
        T(icon, 24, Color.Gray, modifier = Modifier.padding(bottom = 14.dp))
    }
}
