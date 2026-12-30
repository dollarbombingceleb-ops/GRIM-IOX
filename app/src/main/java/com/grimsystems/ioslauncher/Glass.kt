package com.grimsystems.ioslauncher

import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*

/** Liquid glass: tinted body, bright top sheen and a light-catching rim. */
fun Modifier.liquid(radius: Dp = 28.dp, tint: Float = 0.16f): Modifier {
    val shape = RoundedCornerShape(radius)
    return clip(shape)
        .background(Color.White.copy(alpha = tint))
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.16f), 0.45f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.07f)))
        .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.08f),
            Color.White.copy(alpha = 0.35f))), shape)
}

fun ComponentActivity.glassContent(content: @Composable () -> Unit) {
    enableEdgeToEdge()
    // Real background blur, on phones with Android 12+ that support it.
    val lowRam = getSystemService(android.app.ActivityManager::class.java).isLowRamDevice
    if (Build.VERSION.SDK_INT >= 31 && !lowRam) {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.apply { blurBehindRadius = 35 }
    }
    setContent {
        CompositionLocalProvider(LocalColors provides Dark) { MaterialTheme(darkColorScheme()) { content() } }
    }
}
