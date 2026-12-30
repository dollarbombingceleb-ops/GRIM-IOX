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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
    private var torchOn = false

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
        fun toggleTorch() {
            runCatching {
                val camera = getSystemService(android.hardware.camera2.CameraManager::class.java)
                val id = camera.cameraIdList.first {
                    camera.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
                torchOn = !torchOn
                camera.setTorchMode(id, torchOn)
            }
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
                Spacer(Modifier.height(12.dp))
                LockStacks(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    LockButton("🔦") { toggleTorch() }
                    LockButton("📷") {
                        runCatching { startActivity(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE)) }
                    }
                }
                T("Swipe up to unlock", 13, Color.White, modifier = Modifier.clickable { keypad = true }.padding(10.dp))
                Box(Modifier.size(130.dp, 5.dp).background(Color.White, CircleShape))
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
private fun LockButton(icon: String, onClick: () -> Unit) =
    Box(Modifier.size(54.dp).liquid(27.dp, 0.14f).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        T(icon, 22, Color.White)
    }

/** Notifications stacked by app at the bottom, as on iPhone. Contents stay hidden until unlocked. */
@Composable
private fun LockStacks(modifier: Modifier) {
    var expanded by remember { mutableStateOf(setOf<String>()) }
    val stacks = Hub.alerts.value.groupBy { it.app }.toList()
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
        contentPadding = PaddingValues(bottom = 12.dp)) {
        stacks.forEach { (app, list) ->
            val open = app in expanded
            items(if (open) list else list.take(1), key = { it.key }) { alert ->
                var drag by remember { mutableFloatStateOf(0f) }
                Column(Modifier.offset { IntOffset(drag.toInt(), 0) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.fillMaxWidth().liquid(24.dp, 0.14f).pointerInput(alert.key) {
                        detectHorizontalDragGestures(onDragEnd = {
                            if (kotlin.math.abs(drag) > 220f && alert.clearable) Hub.listener?.cancelNotification(alert.key) else drag = 0f
                        }) { _, d -> drag += d }
                    }.clickable { expanded = if (open) expanded - app else expanded + app }.padding(16.dp, 12.dp)) {
                        T(app, 16, Color.White, FontWeight.SemiBold)
                        T(if (!open && list.size > 1) "${list.size} Notifications" else "Notification", 15, Color.LightGray)
                    }
                    if (!open && list.size > 1) Box(Modifier.fillMaxWidth(0.92f).height(8.dp).liquid(8.dp, 0.1f))
                    if (!open && list.size > 2) Box(Modifier.fillMaxWidth(0.84f).height(7.dp).liquid(8.dp, 0.07f))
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
