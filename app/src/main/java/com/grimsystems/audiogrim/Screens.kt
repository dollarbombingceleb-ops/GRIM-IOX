package com.grimsystems.audiogrim

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

@Composable
private fun Page(content: LazyListScope.() -> Unit) = LazyColumn(
    Modifier.fillMaxSize().statusBarsPadding(),
    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 190.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
)

@Composable
private fun Title(text: String) = Text(text, fontSize = 32.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 10.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)

@Composable
fun Avatar(model: PlayerModel, size: Int, onClick: () -> Unit) {
    TexturedButton(size.dp, onClick) {
        val bmp = rememberArt(model.photo)
        if (bmp != null) {
            Cover(model.photo, model.name, Modifier.fillMaxSize().padding((size / 14).dp), (size / 2).dp)
            Grain(Modifier.fillMaxSize())
        } else Text(model.name.take(1).uppercase(), fontSize = (size / 2.4).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Empty(actions: Actions) = Card {
    Text("No music yet", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    Text("Play the songs already on your phone, or pick files to add.", color = Muted)
    actions.allowAccess?.let { Button(it) { Text("Show my phone's music") } }
    OutlinedButton(actions.addFiles) { Text("Add songs") }
}

private fun LazyListScope.trackRows(model: PlayerModel, list: List<Track>, actions: Actions) {
    itemsIndexed(list) { i, t ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { model.play(list, i) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(t.uri, t.title, Modifier.size(52.dp), 10.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                val color = if (model.current?.uri == t.uri) Accent else Color.White
                Text(t.title, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${t.artist} · ${Logic.time(t.durationMs)}", color = Muted, fontSize = 12.sp, maxLines = 1)
            }
            IconButton({ model.like(t.uri) }) {
                val on = t.uri in model.liked
                Icon(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", tint = if (on) Accent else Muted)
            }
            IconButton({ actions.addToPlaylist(t.uri) }) { Icon(Icons.Rounded.Add, "Add to playlist", tint = Muted) }
        }
    }
}

@Composable
private fun Shelf(model: PlayerModel, list: List<Track>) = LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    itemsIndexed(list) { i, t ->
        Column(Modifier.width(140.dp).clickable { model.play(list, i) }) {
            Cover(t.uri, t.title, Modifier.size(140.dp), 20.dp)
            Text(t.title, Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
            Text(t.artist, color = Muted, maxLines = 1, fontSize = 12.sp)
        }
    }
}

@Composable
fun HomeScreen(model: PlayerModel, actions: Actions, openProfile: () -> Unit) {
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 0..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    val byUri = model.tracks.associateBy { it.uri }
    val recent = model.recent.mapNotNull { byUri[it] }
    Page {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, color = Muted)
                    Title("Audio Grim")
                }
                Avatar(model, 52, openProfile)
            }
        }
        if (model.tracks.isEmpty()) item { Empty(actions) }
        else {
            item {
                Row(Modifier.fillMaxWidth().glass().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Shuffle your mix", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("${model.tracks.size} songs", color = Muted)
                    }
                    TexturedButton(60.dp, { model.play(model.tracks.shuffled(), 0) }) {
                        Icon(Icons.Rounded.Shuffle, "Shuffle", Modifier.size(28.dp))
                    }
                }
            }
            if (recent.isNotEmpty()) {
                item { Heading("Recently played") }
                item { Shelf(model, recent) }
            }
            item { Heading("Recently added") }
            item { Shelf(model, model.tracks.take(12)) }
            item { Heading("All songs") }
            trackRows(model, model.tracks, actions)
        }
    }
}

@Composable
fun SearchScreen(model: PlayerModel, actions: Actions) {
    var query by remember { mutableStateOf("") }
    val results = Logic.search(model.tracks, query)
    Page {
        item { Title("Search") }
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(18.dp),
                leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text("Songs, artists, albums") },
            )
        }
        if (results.isEmpty()) item { Text("Nothing found.", color = Muted) }
        trackRows(model, results, actions)
    }
}

@Composable
fun LibraryScreen(model: PlayerModel, actions: Actions) {
    var open by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    val byUri = model.tracks.associateBy { it.uri }
    val selected = open
    if (selected != null) {
        BackHandler { open = null }
        val uris = if (selected == LIKED) model.liked else model.playlists[selected].orEmpty()
        val list = uris.mapNotNull { byUri[it] }
        Page {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ open = null }) { Icon(Icons.Rounded.ArrowBackIosNew, "Back") }
                    Box(Modifier.weight(1f)) { Title(selected) }
                    if (selected != LIKED) IconButton({ model.deletePlaylist(selected); open = null }) {
                        Icon(Icons.Rounded.Delete, "Delete playlist")
                    }
                }
            }
            if (list.isEmpty()) item { Text("No songs here yet.", color = Muted) }
            trackRows(model, list, actions)
        }
        return
    }
    Page {
        item { Title("Library") }
        item { OutlinedButton(actions.addFiles) { Text("Add songs") } }
        actions.allowAccess?.let { item { Button(it) { Text("Show my phone's music") } } }
        item { Collection(LIKED, model.liked.size) { open = LIKED } }
        items(model.playlists.keys.toList()) { name -> Collection(name, model.playlists[name].orEmpty().size) { open = name } }
        item {
            Card {
                Text("New playlist", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(newName, { newName = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Name") })
                Button({ model.createPlaylist(newName); newName = "" }, enabled = newName.isNotBlank()) { Text("Create") }
            }
        }
    }
}

private const val LIKED = "Liked songs"

@Composable
private fun Collection(name: String, count: Int, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().glass().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (name == LIKED) Icons.Rounded.Favorite else Icons.Rounded.QueueMusic, null, tint = Accent)
        Text(name, Modifier.weight(1f).padding(horizontal = 14.dp))
        Text("$count", color = Muted)
    }

@Composable
fun ReleaseScreen(model: PlayerModel) {
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var audio by remember { mutableStateOf("") }
    var owns by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { audio = it?.toString() ?: audio }
    Page {
        item { Title("Distribute") }
        item {
            Card {
                Text("Release your music", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text("The server isn't connected yet. Releases are saved on this phone and have not been sent for review.", color = Muted)
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Song title") })
                OutlinedTextField(artist, { artist = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Artist name") })
                OutlinedTextField(genre, { genre = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Genre") })
                OutlinedButton({ pick.launch(arrayOf("audio/*")) }) { Text(if (audio.isEmpty()) "Choose audio file" else "Audio chosen ✓") }
                Row(Modifier.clickable { owns = !owns }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(owns, { owns = it })
                    Text("I own this music or have permission to release it")
                }
                Button(
                    {
                        model.submit(Submission(title.trim(), artist.trim(), genre.trim(), audio))
                        title = ""; genre = ""; audio = ""; owns = false
                    },
                    Modifier.fillMaxWidth(), enabled = title.isNotBlank() && artist.isNotBlank() && audio.isNotEmpty() && owns,
                ) { Text("Save release") }
            }
        }
        items(model.submissions) { s ->
            Row(Modifier.fillMaxWidth().glass().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.title)
                    Text("${s.artist} · Draft, not sent", color = Muted, fontSize = 12.sp)
                }
                IconButton({ model.removeSubmission(s) }) { Icon(Icons.Rounded.Delete, "Remove") }
            }
        }
    }
}

@Composable
fun ProfileScreen(model: PlayerModel) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::setPhoto) }
    Page {
        item { Title("Profile") }
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(model, 128) { pick.launch(arrayOf("image/*")) }
                Text("Tap to change photo", Modifier.padding(top = 6.dp), color = Muted, fontSize = 12.sp)
            }
        }
        item { OutlinedTextField(model.name, model::rename, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Your name") }) }
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Violet, Accent))).padding(18.dp)
            ) {
                Text("Audio Grim Premium", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("Coming soon. You're on the free version.")
            }
        }
        item {
            Card {
                Text("Sleep timer", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 15, 30, 60).forEach { m ->
                        FilterChip(model.sleepMinutes == m, { model.sleep(m) }, { Text(if (m == 0) "Off" else "$m min") })
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistDialog(model: PlayerModel, uri: String, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Add to playlist") },
        text = {
            Column {
                model.playlists.keys.forEach { p ->
                    TextButton({ model.addTo(p, uri); close() }) { Text(p) }
                }
                OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("New playlist") })
            }
        },
        confirmButton = {
            TextButton({ model.createPlaylist(name); model.addTo(name.trim(), uri); close() }, enabled = name.isNotBlank()) { Text("Create and add") }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}
