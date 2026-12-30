package com.grimsystems.ioslauncher

import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.AlarmClock
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*

class GrimsyActivity : ComponentActivity() {
    private var reply by mutableStateOf("How can I help?")
    private var input by mutableStateOf("")
    private val voice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { heard -> input = heard; run(heard) }
    }

    private fun launch(i: Intent, say: String) {
        reply = runCatching { startActivity(i); say }.getOrDefault("This phone can't do that.")
    }

    private fun run(text: String) {
        val audio = getSystemService(AudioManager::class.java)
        when (val c = parse(text)) {
            is Command.Open -> {
                val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                val found = apps.map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
                    .sortedBy { it.first.length }.firstOrNull { it.first.contains(c.app, true) }
                val intent = found?.let { packageManager.getLaunchIntentForPackage(it.second) }
                if (intent != null) launch(intent, "Opening ${found.first}") else reply = "I couldn't find ${c.app}."
            }
            is Command.Call -> launch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", c.number, null)), "Tap call to ring ${c.number}")
            is Command.Text -> launch(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", c.number, null)).putExtra("sms_body", c.body),
                "Check the message, then send it")
            is Command.Torch -> reply = runCatching {
                val camera = getSystemService(CameraManager::class.java)
                val id = camera.cameraIdList.first { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                camera.setTorchMode(id, c.on); if (c.on) "Torch on" else "Torch off"
            }.getOrDefault("The torch is not available.")
            is Command.Timer -> launch(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, c.seconds)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false), "Setting your timer")
            is Command.Alarm -> launch(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, c.hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, c.minute), "Setting your alarm")
            is Command.Volume -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    if (c.up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                reply = "Done"
            }
            is Command.Sum -> reply = c.answer
            Command.Time -> reply = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date())
            Command.Battery -> reply = "Battery is at ${getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%"
            Command.Unknown -> reply = "I can open apps, call, text, set timers and alarms, control torch and volume, and do sums."
        }
    }

    private fun listen() {
        runCatching {
            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
        }.onFailure { reply = "Voice typing is not available. Type instead." }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        glassContent {
            val glow by rememberInfiniteTransition(label = "glow").animateFloat(0f, 1f,
                infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "glow")
            val colors = listOf(Color(0xFF0A84FF), Color(0xFFBF5AF2), Color(0xFFFF375F), Color(0xFFFF9F0A))
            Box(Modifier.fillMaxSize().clickable { finish() }
                .border(5.dp, Brush.linearGradient(colors, Offset(glow * 900f, 0f), Offset(900f - glow * 900f, 1800f)), RoundedCornerShape(30.dp))
                .safeDrawingPadding().imePadding().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
                Column(Modifier.fillMaxWidth().background(Color(0xDD1C1C1E), RoundedCornerShape(30.dp)).liquid(30.dp, 0.08f)
                    .clickable {}.padding(18.dp)) {
                    T("Grimsy", 14, Color.LightGray, FontWeight.SemiBold)
                    T(reply, 20, Color.White, modifier = Modifier.padding(vertical = 10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(input, { input = it }, singleLine = true, cursorBrush = SolidColor(Color.White),
                            textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { run(input) }),
                            modifier = Modifier.weight(1f).liquid(20.dp).padding(14.dp, 10.dp),
                            decorationBox = { inner -> Box { if (input.isEmpty()) T("Type to Grimsy", color = Color.Gray); inner() } })
                        T("🎤", 26, Color.White, modifier = Modifier.clickable { listen() }.padding(10.dp))
                    }
                }
            }
        }
    }
}
