package com.grimsystems.audiogrim

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player

@Composable
fun NowPlaying(model: PlayerModel, actions: Actions, close: () -> Unit) {
    val track = model.current ?: return
    var showQueue by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val art = rememberArt(track.uri)
    // Tint the screen with the average colour of the cover.
    val tint = remember(art) {
        art?.let { Color(android.graphics.Bitmap.createScaledBitmap(it, 1, 1, true).getPixel(0, 0)) } ?: Violet
    }
    Column(
        Modifier.fillMaxSize().background(Color(0xFF08080C))
            .background(Brush.verticalGradient(listOf(tint.copy(.75f), tint.copy(.2f), Color.Transparent)))
            .clickable(enabled = false) {}.systemBarsPadding().padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconButton(close) { Icon(Icons.Rounded.KeyboardArrowDown, "Close") }
            Text("Now playing", color = Color.White.copy(.7f))
            IconButton({ showQueue = !showQueue }) { Icon(Icons.Rounded.QueueMusic, "Queue", tint = if (showQueue) Accent else Color.White) }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (showQueue) LazyColumn(Modifier.fillMaxSize().glass().padding(8.dp)) {
                itemsIndexed(model.queue) { i, t ->
                    Text(
                        t.title, Modifier.fillMaxWidth().clickable { model.jump(i) }.padding(12.dp),
                        color = if (t.uri == track.uri) Accent else Color.White, maxLines = 1,
                    )
                }
            } else Cover(track.uri, track.title, Modifier.fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = false), 28.dp)
        }
        Column(Modifier.fillMaxWidth().padding(top = 16.dp).glass().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = Color.White.copy(.7f), maxLines = 1)
                }
                IconButton({ model.like(track.uri) }) {
                    val on = track.uri in model.liked
                    Icon(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", tint = if (on) Accent else Color.White)
                }
                IconButton({ actions.addToPlaylist(track.uri) }) { Icon(Icons.Rounded.Add, "Add to playlist") }
            }
            val max = model.duration.toFloat().coerceAtLeast(1f)
            Slider(
                value = (drag ?: model.position.toFloat()).coerceIn(0f, max), valueRange = 0f..max,
                onValueChange = { drag = it },
                onValueChangeFinished = { drag?.let { model.seek(it.toLong()) }; drag = null },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White),
            )
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(Logic.time(drag?.toLong() ?: model.position), color = Muted, fontSize = 12.sp)
                Text(Logic.time(model.duration), color = Muted, fontSize = 12.sp)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                IconButton({ model.toggleShuffle() }) { Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (model.shuffle) Accent else Color.White) }
                IconButton({ model.previous() }) { Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(40.dp)) }
                TexturedButton(76.dp, { model.toggle() }) {
                    Icon(if (model.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", Modifier.size(42.dp))
                }
                IconButton({ model.next() }) { Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(40.dp)) }
                IconButton({ model.cycleRepeat() }) {
                    Icon(
                        if (model.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat",
                        tint = if (model.repeat == Player.REPEAT_MODE_OFF) Color.White else Accent,
                    )
                }
            }
        }
    }
}
