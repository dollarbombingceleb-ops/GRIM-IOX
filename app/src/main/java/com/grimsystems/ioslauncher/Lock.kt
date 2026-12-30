package com.grimsystems.ioslauncher

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

/** An iOS-style passcode screen. It covers the phone but is not as strong as Android's own lock. */
class LockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        onBackPressedDispatcher.addCallback(this) { }
        glassContent { LockScreen() }
    }

    @Composable
    private fun LockScreen() {
        var keypad by remember { mutableStateOf(false) }
        var pin by remember { mutableStateOf("") }
        var wrong by remember { mutableIntStateOf(0) }
        var opened by remember { mutableStateOf(false) }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var wait by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis(); if (wait > 0) wait-- } }
        val shake = remember { Animatable(0f) }
        LaunchedEffect(wrong) { if (wrong > 0) for (x in listOf(30f, -30f, 18f, -18f, 0f)) shake.animateTo(x, tween(50)) }
        val pop by animateFloatAsState(if (opened) 1.6f else 1f, spring(dampingRatio = 0.4f), label = "open")
        LaunchedEffect(opened) {
            if (opened) { delay(450); settingsPrefs().edit().putBoolean("locked", false).apply(); finish() }
        }
        fun digit(d: String) {
            if (wait > 0 || pin.length >= 4 || opened) return
            pin += d
            if (pin.length < 4) return
            val p = settingsPrefs()
            if (hashPin(pin, p.getString("salt", "")!!) == p.getString("pin", null)) opened = true
            else { wrong++; pin = ""; if (wrong % 5 == 0) wait = 30 }
        }
        fun format(pattern: String) = java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(java.util.Date(now))

        Column(Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xF0101024), Color(0xF0381A35), Color(0xF0000000))))
            .pointerInput(Unit) {
                var drag = 0f
                detectVerticalDragGestures(onDragStart = { drag = 0f }, onDragEnd = { if (drag < -100f) keypad = true }) { _, d -> drag += d }
            }.safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T(if (opened) "🔓" else "🔒", 24, Color.White, modifier = Modifier.scale(pop))
            if (!keypad) {
                T(format("EEE d MMM"), 20, Color.White, FontWeight.SemiBold)
                T(format("h:mm"), 96, Color.White, FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Hub.alerts.value.take(3).forEach {
                    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).liquid(24.dp).padding(16.dp, 12.dp)) {
                        T(it.app, 16, Color.White, FontWeight.SemiBold); T("Notification", 15, Color.LightGray)
                    }
                }
                T("Swipe up to unlock", 15, Color.White, modifier = Modifier.clickable { keypad = true }.padding(20.dp))
            } else {
                Spacer(Modifier.weight(0.5f))
                T(if (wait > 0) "Try again in $wait s" else "Enter Passcode", 20, Color.White)
                Row(Modifier.padding(20.dp).offset { IntOffset(shake.value.toInt(), 0) }, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    repeat(4) { i -> Box(Modifier.size(14.dp).clip(CircleShape).border(1.dp, Color.White, CircleShape)
                        .background(if (i < pin.length) Color.White else Color.Transparent)) }
                }
                Keypad { digit(it) }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Link("Emergency") { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))) }
                    Link(if (pin.isEmpty()) "Cancel" else "Delete") { if (pin.isEmpty()) keypad = false else pin = pin.dropLast(1) }
                }
            }
        }
    }
}

@Composable
fun Keypad(onDigit: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf("123", "456", "789", "0").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                row.forEach { d ->
                    Box(Modifier.size(74.dp).liquid(37.dp).clickable { onDigit(d.toString()) }, contentAlignment = Alignment.Center) {
                        T(d.toString(), 32, Color.White)
                    }
                }
            }
        }
    }
}
