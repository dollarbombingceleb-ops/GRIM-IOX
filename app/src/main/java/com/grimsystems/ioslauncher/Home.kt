package com.grimsystems.ioslauncher

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

data class Menu(val label: String, val action: () -> Unit)

/** An iPhone-style icon: glass rim, press dimming, jiggle while editing. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Icon(app: App, size: Int, label: Boolean, editing: Boolean, onOpen: (Rect) -> Unit, menu: List<Menu>) {
    var open by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val shape = RoundedCornerShape((size * 0.27f).dp)
    Box {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = if (editing) Modifier.jiggle(app.id) else
            Modifier.combinedClickable(onClick = { onOpen(bounds) }, onLongClick = { open = true })) {
            Box(Modifier.size(size.dp).onGloballyPositioned { bounds = it.boundsInWindow() }) { Face(app, size, shape) }
            if (label) Label(app.label, size)
        }
        DropdownMenu(open, { open = false }) {
            menu.forEach { item -> DropdownMenuItem({ Text(item.label) }, { open = false; item.action() }) }
        }
    }
}

@Composable
private fun Label(text: String, size: Int) =
    Text(text, Modifier.width((size + 22).dp).padding(top = 4.dp), color = Color.White, fontSize = 12.sp, maxLines = 1,
        textAlign = TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 4f)))

@Composable
fun Face(app: App, size: Int, shape: RoundedCornerShape = RoundedCornerShape((size * 0.27f).dp)) {
    Box(Modifier.size(size.dp).clip(shape).background(BUILTIN_COLORS[app.id] ?: Color(0xFF2C2C2E)), contentAlignment = Alignment.Center) {
        if (app.icon != null) Image(app.icon, app.label, Modifier.fillMaxSize().scale(1.12f))
        else T(BUILTINS.firstOrNull { it.first == app.id }?.third ?: "", size / 2, Color.White, FontWeight.Bold)
        Box(Modifier.fillMaxSize()
            .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.26f), 0.5f to Color.Transparent,
                1f to Color.White.copy(alpha = 0.08f)))
            .border(1.2.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.75f), Color.Transparent,
                Color.White.copy(alpha = 0.45f))), shape))
    }
}

@Composable
private fun Modifier.jiggle(key: String): Modifier {
    val angle by rememberInfiniteTransition(label = "jiggle").animateFloat(-1.8f, 1.8f,
        infiniteRepeatable(tween(120 + (key.hashCode() and 31), easing = LinearEasing), RepeatMode.Reverse), label = "angle")
    return graphicsLayer { rotationZ = angle }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    apps: Map<String, App>, slots: List<Slot>, dock: List<String>, pager: PagerState, editing: Boolean,
    onEditing: (Boolean) -> Unit, onSlots: (List<Slot>) -> Unit, onOpen: (App, Rect) -> Unit,
    menuFor: (App) -> List<Menu>, onSearch: () -> Unit, onControl: () -> Unit, onGrimsy: () -> Unit,
    library: @Composable () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var folder by remember { mutableStateOf<Int?>(null) }
    val pages = slots.chunked(24)
    val current by rememberUpdatedState(slots)
    androidx.activity.compose.BackHandler(editing) { onEditing(false) }
    androidx.activity.compose.BackHandler(folder != null) { folder = null }

    Box {
        Column(Modifier.fillMaxSize().then(if (folder != null) Modifier.blur(24.dp) else Modifier)) {
            if (editing) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                T("Done", 16, Color.White, FontWeight.SemiBold,
                    Modifier.liquid(18.dp, 0.25f).clickable { onEditing(false) }.padding(18.dp, 6.dp))
            }
            HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = !editing, beyondViewportPageCount = 1) { page ->
                if (page >= pages.size) { library(); return@HorizontalPager }
                var from by remember { mutableIntStateOf(-1) }
                var at by remember { mutableStateOf(Offset.Zero) }
                var moved by remember { mutableStateOf(Offset.Zero) }
                BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
                    val cellW = constraints.maxWidth / 4f
                    val cellH = constraints.maxHeight / 6f
                    fun cell(o: Offset) = (o.y / cellH).toInt().coerceIn(0, 5) * 4 + (o.x / cellW).toInt().coerceIn(0, 3)
                    val gestures = if (editing) Modifier.pointerInput(page, cellW, cellH) {
                        detectDragGestures(
                            onDragStart = { o -> val i = page * 24 + cell(o); from = if (i < current.size) i else -1; at = o; moved = Offset.Zero },
                            onDrag = { change, d -> change.consume(); at += d; moved += d },
                            onDragEnd = {
                                if (from >= 0) {
                                    val edge = cellW * 0.25f
                                    val to = page * 24 + cell(at)
                                    val centred = kotlin.math.abs(at.x % cellW - cellW / 2) < cellW * 0.25f &&
                                        kotlin.math.abs(at.y % cellH - cellH / 2) < cellH * 0.25f
                                    onSlots(when {
                                        at.x > size.width - edge -> move(current, from, (page + 1) * 24)
                                        at.x < edge && page > 0 -> move(current, from, page * 24 - 1)
                                        centred && to != from && to < current.size && current[from].folder == null -> merge(current, from, to)
                                        else -> move(current, from, to)
                                    })
                                }
                                from = -1
                            },
                            onDragCancel = { from = -1 })
                    } else Modifier.pointerInput(Unit) {
                        detectTapGestures(onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onEditing(true) })
                    }.pointerInput(Unit) {
                        var drag = 0f
                        var right = false
                        detectVerticalDragGestures(onDragStart = { drag = 0f; right = it.x > size.width * 0.66f },
                            onDragEnd = { if (drag > 100f) { if (right) onControl() else onSearch() } }) { _, d -> drag += d }
                    }
                    Column(Modifier.fillMaxSize().then(gestures)) {
                        for (row in 0 until 6) Row(Modifier.weight(1f).fillMaxWidth()) {
                            for (col in 0 until 4) {
                                val index = page * 24 + row * 4 + col
                                val slot = slots.getOrNull(index)
                                Box(Modifier.weight(1f).fillMaxHeight().graphicsLayer {
                                    if (index == from) { translationX = moved.x; translationY = moved.y; scaleX = 1.15f; scaleY = 1.15f }
                                }, contentAlignment = Alignment.Center) {
                                    if (slot != null) {
                                        if (slot.folder != null) Folder(slot, apps, editing) { folder = index }
                                        else apps[slot.ids[0]]?.let { app ->
                                            Icon(app, 58, true, editing, { onOpen(app, it) },
                                                menuFor(app) + Menu("Edit Home Screen") { onEditing(true) })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Search pill at rest, page dots while moving between pages.
            val dots = pager.isScrollInProgress || editing
            Box(Modifier.align(Alignment.CenterHorizontally).height(30.dp).liquid(16.dp, 0.2f)
                .clickable(onClick = onSearch).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                if (dots) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(pages.size + 1) { i ->
                        Box(Modifier.size(7.dp).background(Color.White.copy(alpha = if (i == pager.currentPage) 1f else 0.4f), CircleShape))
                    }
                } else T("⌕ Search", 13, Color.White)
            }
            Row(Modifier.padding(12.dp, 8.dp).fillMaxWidth().liquid(36.dp, 0.2f).padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                dock.mapNotNull { apps[it] }.forEach { app -> Icon(app, 58, false, editing, { onOpen(app, it) }, menuFor(app)) }
            }
            Box(Modifier.fillMaxWidth().height(18.dp).pointerInput(Unit) { detectTapGestures(onDoubleTap = { onGrimsy() }) },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(130.dp, 5.dp).background(Color.White.copy(alpha = 0.85f), CircleShape))
            }
        }

        folder?.let { index ->
            val slot = slots.getOrNull(index)
            if (slot?.folder == null) folder = null
            else Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
                .pointerInput(Unit) { detectTapGestures { folder = null } },
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                BasicTextField(slot.folder, { name -> onSlots(slots.toMutableList().also { it[index] = slot.copy(folder = name) }) },
                    singleLine = true, cursorBrush = SolidColor(Color.White),
                    textStyle = TextStyle(color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
                Column(Modifier.padding(24.dp).fillMaxWidth().heightIn(max = 420.dp).liquid(38.dp, 0.18f)
                    .verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    slot.ids.mapNotNull { apps[it] }.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { app ->
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    Icon(app, 58, true, false, { folder = null; onOpen(app, it) }, menuFor(app) + Menu("Remove from Folder") {
                                        val rest = slot.copy(ids = slot.ids - app.id)
                                        val list = slots.toMutableList()
                                        list[index] = if (rest.ids.size == 1) Slot(rest.ids) else rest
                                        list.add(index + 1, Slot(listOf(app.id)))
                                        onSlots(list)
                                    })
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Folder(slot: Slot, apps: Map<String, App>, editing: Boolean, onOpen: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = (if (editing) Modifier.jiggle(slot.ids[0]) else Modifier).clickable(onClick = onOpen)) {
        Column(Modifier.size(58.dp).liquid(16.dp, 0.25f).padding(7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            slot.ids.take(9).chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { row.forEach { id -> apps[id]?.let { Face(it, 12) } } }
            }
        }
        Label(slot.folder ?: "", 58)
    }
}
