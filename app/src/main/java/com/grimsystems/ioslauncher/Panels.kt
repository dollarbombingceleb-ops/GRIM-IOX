package com.grimsystems.ioslauncher

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** Control Center and Notification Center opened from over any app. */
class PanelActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val panel = intent.getStringExtra("panel")
        glassContent {
            if (panel == "control") ControlCenter({ finish() }) {
                startActivity(Intent(this, MainActivity::class.java).putExtra("screen", "calculator")); finish()
            } else NotificationCenter { finish() }
        }
    }
}

@Composable
fun NotificationCenter(onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(setOf<String>()) }
    val stacks = Hub.alerts.value.groupBy { it.app }.toList()
    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).safeDrawingPadding().padding(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T("Notification Center", 24, Color.White, FontWeight.Bold, Modifier.weight(1f))
            Link("Close", onClick = onClose)
        }
        if (Hub.listener == null) Box(Modifier.fillMaxWidth().padding(top = 20.dp).liquid().clickable {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }.padding(18.dp)) { T("Tap to allow notification access", color = Color.White) }
        else if (stacks.isEmpty()) T("No Notifications", 18, Color.LightGray, modifier = Modifier.padding(top = 30.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            stacks.forEach { (app, list) ->
                val expanded = app in open
                items(if (expanded) list else list.take(1), key = { it.key }) { alert ->
                    AlertCard(alert, if (expanded) 0 else list.size - 1) {
                        if (!expanded && list.size > 1) open = open + app
                        else {
                            runCatching { alert.open?.send() }
                            if (alert.clearable) Hub.listener?.cancelNotification(alert.key)
                            onClose()
                        }
                    }
                }
            }
        }
        if (stacks.isNotEmpty()) Link("Clear All") { Hub.listener?.cancelAllNotifications() }
    }
}

/** Swipe a card sideways to dismiss it. */
@Composable
private fun AlertCard(a: Alert, more: Int, onClick: () -> Unit) {
    var drag by remember(a.key) { mutableFloatStateOf(0f) }
    Column(Modifier.offset { IntOffset(drag.toInt(), 0) }) {
        Column(Modifier.fillMaxWidth().liquid(24.dp).pointerInput(a.key) {
            detectHorizontalDragGestures(onDragEnd = {
                if (kotlin.math.abs(drag) > 220f && a.clearable) Hub.listener?.cancelNotification(a.key) else drag = 0f
            }) { _, d -> drag += d }
        }.clickable(onClick = onClick).padding(16.dp, 12.dp)) {
            Row {
                T(a.app, 13, Color.LightGray, modifier = Modifier.weight(1f), lines = 1)
                T(DateUtils.getRelativeTimeSpanString(a.time).toString(), 12, Color.LightGray)
            }
            T(a.title, 16, Color.White, FontWeight.SemiBold, lines = 1)
            if (a.text.isNotEmpty()) T(a.text, 15, Color.White, lines = 3)
        }
        // The edges of the cards underneath
        if (more > 0) {
            Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(9.dp).liquid(8.dp, 0.12f))
            T("$more more from ${a.app}", 12, Color.LightGray, modifier = Modifier.padding(start = 16.dp, top = 2.dp))
        }
    }
}
