package com.grimsystems.ioslauncher

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.*

private const val CALCULATOR = "builtin/calculator"
private val BUILTINS = listOf(Triple(CALCULATOR, "Calculator", "="), Triple("builtin/notes", "Notes", "✎"),
    Triple("builtin/settings", "Settings", "⚙"), Triple("builtin/grimsy", "Grimsy", "✦"))
private val BUILTIN_COLORS = mapOf(CALCULATOR to Color(0xFFFF9F0A), "builtin/notes" to Color(0xFFFFC400),
    "builtin/settings" to Color(0xFF8E8E93), "builtin/grimsy" to Color(0xFF8E44EC))
data class App(val id: String, val label: String, val icon: ImageBitmap?)

class MainActivity : ComponentActivity() {
    private var apps by mutableStateOf<List<App>>(emptyList())
    private var dock by mutableStateOf<List<String>>(emptyList())
    private var homeSignal by mutableIntStateOf(0)
    private var screen by mutableStateOf("")   // built-in app on show
    private var control by mutableStateOf(false)
    private var isDefault by mutableStateOf(true)
    private val prefs by lazy { getSharedPreferences("launcher", MODE_PRIVATE) }
    private val scope = MainScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
        screen = intent.getStringExtra("screen") ?: ""
        setContent {
            CompositionLocalProvider(LocalColors provides Dark) {
                MaterialTheme(darkColorScheme()) { Launcher() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        isDefault = packageManager.resolveActivity(home, 0)?.activityInfo?.packageName == packageName
        if (passcodeSet() && prefs.getBoolean("locked", false)) system(Intent(this, LockActivity::class.java))
        scope.launch {
            apps = withContext(Dispatchers.Default) { loadApps() }
            dock = prefs.getString("dock", null)?.split("|")?.filter { it.isNotEmpty() } ?: defaultDock()
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); screen = intent.getStringExtra("screen") ?: ""; control = false; homeSignal++ }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun bitmap(d: Drawable) = d.toBitmap(144, 144).asImageBitmap()

    private fun loadApps(): List<App> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installed = packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { App(ComponentName(it.activityInfo.packageName, it.activityInfo.name).flattenToString(),
                it.loadLabel(packageManager).toString(), runCatching { bitmap(it.loadIcon(packageManager)) }.getOrNull()) }
        return (installed + BUILTINS.map { App(it.first, it.second, null) }).sortedBy { it.label.lowercase() }
    }

    /** Phone, browser, messages and camera, as whichever apps this phone uses for them. */
    private fun defaultDock(): List<String> = listOf(
        Intent(Intent.ACTION_DIAL), Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")), Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    ).mapNotNull { i ->
        val pkg = packageManager.resolveActivity(i, 0)?.activityInfo?.packageName
        apps.firstOrNull { ComponentName.unflattenFromString(it.id)?.packageName == pkg }?.id
    }.distinct()

    private fun open(app: App) {
        if (app.id == "builtin/grimsy") { system(Intent(this, GrimsyActivity::class.java)); return }
        if (app.id.startsWith("builtin/")) { screen = app.id.removePrefix("builtin/"); return }
        runCatching {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName.unflattenFromString(app.id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        }
    }

    private fun toggleDock(id: String) {
        dock = if (id in dock) dock - id else (dock + id).takeLast(4)
        prefs.edit().putString("dock", dock.joinToString("|")).apply()
    }

    private fun system(intent: Intent) { runCatching { startActivity(intent) } }

    private fun makeDefault() {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                @Suppress("DEPRECATION") startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 1)
                return
            }
        }
        system(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun AppIcon(app: App, size: Int = 60, showLabel: Boolean = true) {
        var menu by remember { mutableStateOf(false) }
        Box {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.combinedClickable(onClick = { open(app) }, onLongClick = { menu = true })) {
                val shape = RoundedCornerShape((size * 0.27f).dp)
                Box(Modifier.size(size.dp).shadow(6.dp, shape).clip(shape)
                    .background(BUILTIN_COLORS[app.id] ?: Color(0xFF2C2C2E)), contentAlignment = Alignment.Center) {
                    if (app.icon != null) Image(app.icon, app.label, Modifier.fillMaxSize().scale(1.12f))
                    else T(BUILTINS.firstOrNull { it.first == app.id }?.third ?: "", size / 2, Color.White, FontWeight.Bold)
                    // Glass sheen and rim over every icon
                    Box(Modifier.fillMaxSize()
                        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.28f), 0.5f to Color.Transparent,
                            1f to Color.White.copy(alpha = 0.08f)))
                        .border(1.2.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.75f), Color.Transparent,
                            Color.White.copy(alpha = 0.45f))), shape))
                }
                if (showLabel) T(app.label, 12, Color.White, modifier = Modifier.width((size + 16).dp).padding(top = 4.dp)
                    .wrapContentWidth(), lines = 1)
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text(if (app.id in dock) "Remove from Dock" else "Add to Dock") },
                    { toggleDock(app.id); menu = false })
                val pkg = ComponentName.unflattenFromString(app.id)?.packageName
                if (!app.id.startsWith("builtin/") && pkg != null) {
                    DropdownMenuItem({ Text("App Info") }, { menu = false
                        system(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))) })
                    DropdownMenuItem({ Text("Delete App") }, { menu = false
                        system(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null))) })
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun Launcher() {
        var search by remember { mutableStateOf(false) }
        val pages = remember(apps, dock) { apps.filter { it.id !in dock }.chunked(24) }
        val pager = rememberPagerState { pages.size + 1 }     // last page is the App Library
        LaunchedEffect(homeSignal) { search = false; if (homeSignal > 0) pager.animateScrollToPage(0) }
        BackHandler(true) { if (control) control = false else if (screen.isNotEmpty()) screen = "" else search = false }

        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.12f))) {
            // Pull down on the right of the status bar, or the right half of the home screen.
            Box(Modifier.pointerInput(Unit) {
                var drag = 0f
                var right = false
                detectVerticalDragGestures(onDragStart = { drag = 0f; right = it.x > size.width / 2 },
                    onDragEnd = { if (drag > 30f && right) control = true }) { _, d -> drag += d }
            }) { IosStatusBar() }
            Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) {
                when {
                    screen == "calculator" -> Calculator()
                    screen == "notes" -> Notes { screen = "" }
                    screen == "settings" -> IosSettings({ screen = "" }) { makeDefault() }
                    search -> Library(true) { search = false }
                    else -> Column {
                        if (!isDefault) T("Tap here to make this your home screen", 14, Color.White,
                            modifier = Modifier.padding(16.dp, 4.dp).fillMaxWidth().glass(14.dp).clickable { makeDefault() }.padding(12.dp))
                        HorizontalPager(pager, Modifier.weight(1f).pointerInput(Unit) {
                            var drag = 0f
                            var right = false
                            detectVerticalDragGestures(onDragStart = { drag = 0f; right = it.x > size.width / 2 },
                                onDragEnd = { if (drag > 120f) { if (right) control = true else search = true } }) { _, d -> drag += d }
                        }) { page ->
                            if (page == pages.size) Library(false) {} else Grid(pages[page])
                        }
                        T("⌕ Search", 13, Color.White, modifier = Modifier.align(Alignment.CenterHorizontally)
                            .liquid(20.dp, 0.2f).clickable { search = true }.padding(16.dp, 6.dp))
                        Row(Modifier.padding(12.dp, 10.dp).fillMaxWidth()
                            .liquid(36.dp, 0.2f)
                            .padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            dock.mapNotNull { id -> apps.firstOrNull { it.id == id } }.forEach { AppIcon(it, showLabel = false) }
                        }
                        Box(Modifier.fillMaxWidth().height(18.dp).pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { system(Intent(this@MainActivity, GrimsyActivity::class.java)) })
                        }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(130.dp, 5.dp).background(Color.White.copy(alpha = 0.8f), CircleShape))
                        }
                    }
                }
            }
        }
        if (control) ControlCenter({ control = false }, { control = false; screen = "calculator" })
        }
    }

    @Composable
    private fun Grid(page: List<App>) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
            // Six equal rows of four, so the page fits any screen height.
            for (row in 0 until 6) Row(Modifier.weight(1f).fillMaxWidth()) {
                for (col in 0 until 4) Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    page.getOrNull(row * 4 + col)?.let { AppIcon(it, 56) }
                }
            }
        }
    }

    @Composable
    private fun Library(searching: Boolean, onClose: () -> Unit) {
        var query by remember { mutableStateOf("") }
        val shown = apps.filter { it.label.contains(query, true) }
        Column(Modifier.fillMaxSize().padding(12.dp).background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(30.dp)).liquid(30.dp, 0.1f).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(query, { query = it }, singleLine = true, cursorBrush = SolidColor(Color.White),
                    textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                    modifier = Modifier.weight(1f).background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp)).padding(14.dp, 10.dp),
                    decorationBox = { inner -> Box { if (query.isEmpty()) T("App Library", 18, Color.LightGray); inner() } })
                if (searching) Link("Cancel", onClick = onClose)
            }
            LazyColumn(Modifier.padding(top = 8.dp)) {
                items(shown, key = { it.id }) { app ->
                    Row(Modifier.fillMaxWidth().clickable { open(app) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 40, showLabel = false)
                        T(app.label, 17, Color.White, modifier = Modifier.padding(start = 14.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun Calculator() {
        var value by remember { mutableStateOf("0") }
        val keys = listOf("⌫ ± % ÷", "7 8 9 ×", "4 5 6 −", "1 2 3 +", "C 0 . =")
        Column(Modifier.fillMaxSize().background(Color.Black).padding(12.dp), verticalArrangement = Arrangement.Bottom) {
            T(value, if (value.length > 10) 40 else 72, Color.White, FontWeight.Light,
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).wrapContentWidth(Alignment.End).padding(8.dp), lines = 1)
            keys.forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.split(" ").forEach { k ->
                        val fill = when { k in "+−×÷=" -> Color(0xFFFF9F0A); k in "⌫±%C" -> Color(0xFF5C5C5F); else -> Color(0xFF2C2C2E) }
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(fill)
                            .clickable { value = press(value, k) }, contentAlignment = Alignment.Center) {
                            T(k, 30, Color.White)
                        }
                    }
                }
            }
        }
    }
}
