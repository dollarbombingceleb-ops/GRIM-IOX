package com.grimsystems.audiogrim

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent, onPrimary = Color.White, background = Color(0xFF08080C),
                    surface = Color(0xFF15151D), onBackground = Color.White, onSurface = Color.White,
                )
            ) { App() }
        }
    }
}

enum class Tab(val label: String) { HOME("Home"), SEARCH("Search"), LIBRARY("Library"), RELEASE("Distribute"), PROFILE("Profile") }

private val icons = mapOf(
    Tab.HOME to Icons.Rounded.Home, Tab.SEARCH to Icons.Rounded.Search, Tab.LIBRARY to Icons.Rounded.LibraryMusic,
    Tab.RELEASE to Icons.Rounded.CloudUpload, Tab.PROFILE to Icons.Rounded.Person,
)

@Composable
fun App(model: PlayerModel = viewModel()) {
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { model.import(it) }
    LaunchedEffect(granted) { if (granted) model.scan() }

    var tab by remember { mutableStateOf(Tab.HOME) }
    var expanded by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf<String?>(null) }
    val haze = remember { HazeState() }
    val actions = Actions(
        allowAccess = if (granted) null else ({ ask.launch(permission) }),
        addFiles = { pick.launch(arrayOf("audio/*")) },
        addToPlaylist = { adding = it },
    )

    Box(Modifier.fillMaxSize().background(Color(0xFF08080C))) {
        // Everything behind the glass is the blur source.
        Box(Modifier.fillMaxSize().hazeSource(haze)) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Violet.copy(.35f), Color(0xFF08080C), Color(0xFF08080C), Accent.copy(.22f)))))
            when (tab) {
                Tab.HOME -> HomeScreen(model, actions) { tab = Tab.PROFILE }
                Tab.SEARCH -> SearchScreen(model, actions)
                Tab.LIBRARY -> LibraryScreen(model, actions)
                Tab.RELEASE -> ReleaseScreen(model)
                Tab.PROFILE -> ProfileScreen(model)
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            model.current?.let { t ->
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp), haze).clickable { expanded = true }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(t.uri, t.title, Modifier.size(44.dp), 12.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                        Text(t.artist, maxLines = 1, color = Muted, fontSize = 12.sp)
                    }
                    IconButton({ model.toggle() }) { Icon(if (model.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause") }
                    IconButton({ model.next() }) { Icon(Icons.Rounded.SkipNext, "Next") }
                }
            }
            Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(32.dp), haze).padding(vertical = 8.dp), Arrangement.SpaceEvenly) {
                Tab.entries.forEach { t ->
                    val color = if (t == tab) Accent else Muted
                    Column(Modifier.weight(1f).clickable { tab = t }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icons.getValue(t), t.label, tint = color)
                        Text(t.label, color = color, fontSize = 10.sp)
                    }
                }
            }
        }

        AnimatedVisibility(expanded && model.current != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            BackHandler { expanded = false }
            NowPlaying(model, actions) { expanded = false }
        }
    }

    adding?.let { uri -> PlaylistDialog(model, uri) { adding = null } }
}

class Actions(val allowAccess: (() -> Unit)?, val addFiles: () -> Unit, val addToPlaylist: (String) -> Unit)
