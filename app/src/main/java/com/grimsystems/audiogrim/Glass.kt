package com.grimsystems.audiogrim

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

val Accent = Color(0xFFFF2D6F)
val Violet = Color(0xFF7B3CFF)
val Muted = Color(0xFF9D9DA8)

private val rim = Brush.linearGradient(
    listOf(Color.White.copy(.45f), Color.White.copy(.06f), Color.White.copy(.02f), Color.White.copy(.22f))
)

/** Frosted pane with a light-catching rim. With [haze] it blurs what is behind (Android 12+). */
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp), haze: HazeState? = null): Modifier {
    val clipped = clip(shape)
    val body = if (haze != null) clipped.hazeEffect(
        state = haze,
        style = HazeStyle(backgroundColor = Color.Black, tint = HazeTint(Color(0xFF22222C).copy(.55f)), blurRadius = 28.dp),
    ) else clipped.background(Color.White.copy(.07f))
    return body.background(Brush.verticalGradient(listOf(Color.White.copy(.10f), Color.White.copy(.02f))))
        .border(1.dp, rim, shape)
}

private val speckles: List<Triple<Float, Float, Float>> = Random(7).let { r ->
    List(900) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) }
}

/** Fine grain drawn over a surface to give it a tactile finish. */
@Composable
fun Grain(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        speckles.forEach { (x, y, a) ->
            drawCircle(
                if (a > .5f) Color.White.copy((a - .5f) * .55f) else Color.Black.copy(a * .5f),
                radius = 0.8.dp.toPx(), center = Offset(x * size.width, y * size.height),
            )
        }
    }
}

@Composable
fun TexturedButton(size: Dp, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Violet, Accent)))
            .border(1.5.dp, rim, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Grain(Modifier.matchParentSize())
        content()
    }
}

@Composable
fun rememberArt(uri: String?): Bitmap? {
    val context = LocalContext.current
    var bmp by remember(uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri) {
        bmp = if (uri.isNullOrEmpty()) null else withContext(Dispatchers.IO) { Library.artwork(context, uri) }
    }
    return bmp
}

/** Cover art, or a colour tile chosen from the title when the file has none. */
@Composable
fun Cover(uri: String?, title: String, modifier: Modifier, corner: Dp = 14.dp) {
    val bmp = rememberArt(uri)
    val hue = ((title.hashCode() % 360) + 360) % 360f
    Box(
        modifier.clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(Color.hsv(hue, .7f, .75f), Color.hsv((hue + 60) % 360, .8f, .3f)))),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(.4f), tint = Color.White.copy(.85f))
    }
}
