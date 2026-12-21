package dev.piremote

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.abs

private val workspaceEase = CubicBezierEasing(.2f, 0f, 0f, 1f)
private val sections = listOf("Pinned", "Needs you", "Active", "Recent", "Archived")

private val JSONObject.title get() = optString("title").ifBlank { "New session" }
private val JSONObject.waiting get() = optBoolean("waiting")
private fun JSONObject.section() = when {
    optBoolean("archived") -> "Archived"
    optBoolean("pinned") -> "Pinned"
    waiting -> "Needs you"
    optString("status") == "running" -> "Active"
    else -> "Recent"
}

private fun sessionAge(updated: Long, now: Long): String {
    if (updated <= 0) return ""
    val minutes = (now - updated) / 60_000
    return when {
        minutes < 1 -> "Now"
        minutes < 60 -> "${minutes}m"
        minutes < 1440 -> "${minutes / 60}h"
        else -> "${minutes / 1440}d"
    }
}

private class RowUndo(val id: String, val message: String, val action: String, val value: Boolean)

@Composable
fun Workspace(ui: RemoteUi) {
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var newSession by remember { mutableStateOf(false) }
    var actionId by remember { mutableStateOf<String?>(null) }
    var undo by remember { mutableStateOf<RowUndo?>(null) }
    val focus = LocalFocusManager.current
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val enabled = ui.online && !ui.state.busy
    val sessions = ui.sessions
    val project = ui.project.substringAfterLast('/')
    val term = query.trim()
    val groups = sessions.filter { "${it.title} ${it.optString("repo", project)} ${ui.host}".contains(term, ignoreCase = true) }
        .groupBy { it.section() }
    val demo = gestureDemo
    val demoRow = if (demo == "pin" || demo == "archive") {
        val rows = sections.flatMap { groups[it].orEmpty() }
        if (demo == "archive") rows.getOrNull(2) ?: rows.lastOrNull() else rows.firstOrNull()
    } else null
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }

    fun resume(row: JSONObject) {
        focus.clearFocus()
        val id = row.getString("id")
        if (row.optString("status") == "released") {
            ui.command("open", JSONObject().put("id", id)) { ui.select(it.getString("id")) }
        } else ui.select(id)
    }

    fun change(row: JSONObject, action: String) {
        actionId = null
        val id = row.getString("id")
        val pinned = row.optBoolean("pinned")
        val archived = row.optBoolean("archived")
        val value = if (action == "pin") !pinned else !archived
        val message = if (action == "pin") {
            if (value) "Pinned" else "Unpinned"
        } else if (value) "Archived" else "Restored"
        // Pin and archive are mutually exclusive. Undo restores the previous group in one command.
        val reverse = if (pinned) "pin" else if (archived) "archive" else action
        ui.command(action, JSONObject().put("id", id).put("value", value)) {
            undo = RowUndo(id, message, reverse, pinned || archived)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Bar({
                if (ui.lastChat.isNotBlank()) ui.select(ui.lastChat) else dispatcher?.onBackPressed()
            }, "Sessions") {
                IconBtn("scan-line", "Workspace options") {
                    focus.clearFocus()
                    menu = true
                }
            }
            OfflineBanner(ui)
            ui.state.discoveryError.takeIf { it.isNotBlank() }?.let {
                Item("refresh-cw", it, "Retry") { ui.retry() }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
                item { SessionSearch(query) { query = it } }
                if (groups.isEmpty()) item {
                    SectionLabel(when {
                        term.isNotEmpty() -> "No matching sessions"
                        ui.state.phase == "revoked" -> "Get a new QR from the PC to pair again."
                        ui.state.snapshot == null -> "Connecting to your workspace…"
                        else -> "No sessions yet"
                    })
                }
                for (section in sections) {
                    val rows = groups[section] ?: continue
                    item { SectionLabel(section) }
                    items(rows, key = { it.getString("id") }) { row ->
                        val id = row.getString("id")
                        SessionRow(row, row.optString("repo", project), sessionAge(row.optLong("updated"), now), enabled,
                            demo = demo.takeIf { row === demoRow },
                            changed = undo?.takeIf { it.id == id }, open = { resume(row) },
                            actions = { focus.clearFocus(); actionId = id },
                            swipe = { change(row, it) })
                    }
                }
            }
            Wide("New session", "plus", Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                enabled = !ui.state.busy) {
                focus.clearFocus()
                if (ui.online) newSession = true else ui.panel("host")
            }
        }
        undo?.let { previous ->
            val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
                5500L, containsText = true, containsControls = true) ?: 5500L
            LaunchedEffect(previous) { delay(timeout); undo = null }
            val appear = remember(previous) { Animatable(0f) }
            LaunchedEffect(previous) { appear.animateTo(1f, tween(260, easing = workspaceEase)) }
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
                .graphicsLayer { alpha = appear.value; translationY = 9.dp.toPx() * (1 - alpha) }
                .shadow(2.dp, CircleShape).background(pi.ink).padding(start = 18.dp, end = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                Label(previous.message, size = 14.0, color = pi.paper)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.sizeIn(minWidth = 54.dp, minHeight = 48.dp).press("Undo", enabled) {
                    ui.command(previous.action, JSONObject().put("id", previous.id).put("value", previous.value)) {
                        undo = null
                        ui.toast("Undone")
                    }
                }, contentAlignment = Alignment.Center) {
                    Label("Undo", size = 14.0, weight = 660, color = pi.paper)
                }
            }
        }
    }

    if (menu) Sheet("Sessions", { menu = false }) {
        Item("monitor", "Remote host", ui.host) { menu = false; ui.panel("host") }
        if (ui.state.phase != "revoked") Item("refresh-cw", "Refresh sessions") { menu = false; ui.retry() }
        Item("hand", "Gesture guide") { menu = false; ui.route("gestures") }
    }
    if (newSession) ProjectSheet(ui) { newSession = false }
    sessions.firstOrNull { it.optString("id") == actionId }?.let { row ->
        val pinned = row.optBoolean("pinned")
        val archived = row.optBoolean("archived")
        val status = row.optString("status")
        Sheet("Session actions", { actionId = null }) {
            Label(row.title, Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 16.dp).heightIn(max = 150.dp)
                .background(pi.soft, RoundedCornerShape(18.dp)).verticalScroll(rememberScrollState()).padding(16.dp),
                size = 15.0, height = 1.5)
            Item(if (pinned) "pin-off" else "pin", if (pinned) "Unpin" else "Pin session",
                enabled = enabled) { change(row, "pin") }
            Item(if (archived) "archive-restore" else "archive", if (archived) "Restore" else "Archive",
                "Only changes this list. Runs keep going.", enabled = enabled) { change(row, "archive") }
            if (status == "idle" && !row.waiting) {
                Item("monitor", "Release", "Make available in the terminal.", enabled = enabled) {
                    val id = row.getString("id")
                    actionId = null
                    ui.command("release", JSONObject().put("id", id)) {
                        if (ui.id == id) ui.select(null)
                        ui.toast("Session released")
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Label(text, Modifier.padding(top = 22.dp, bottom = 10.dp).semantics { heading() },
        13.0, 560, pi.sub, tracking = -.288 / 13)
}

@Composable
private fun SessionSearch(query: String, edit: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    BasicTextField(query, edit, Modifier.fillMaxWidth().heightIn(min = 52.dp)
        .border(if (focused) 2.dp else 1.dp, pi.field, RoundedCornerShape(17.dp))
        .onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Search sessions" },
        singleLine = true, cursorBrush = SolidColor(pi.ink),
        textStyle = TextStyle(color = pi.ink, fontFamily = inter, fontSize = 16.sp, letterSpacing = (-.288).sp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })) { field ->
        Row(Modifier.padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph("search", 20, pi.sub)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Label("Search sessions", color = pi.sub, maxLines = 1)
                field()
            }
        }
    }
}

@Composable
private fun SessionRow(row: JSONObject, project: String, age: String, enabled: Boolean, demo:String?, changed: RowUndo?,
                       open: () -> Unit, actions: () -> Unit, swipe: (String) -> Unit) {
    val status = row.optString("status")
    val error = row.optString("error").takeUnless { row.isNull("error") }.orEmpty()
    val subtitle = when {
        row.waiting -> "Permission required"
        status == "idle" && row.optInt("count") > 0 -> "done"
        else -> status
    }
    val dot = when {
        row.waiting || error.isNotBlank() -> pi.validation
        status == "running" -> pi.green
        else -> pi.sub
    }
    val appear = remember(changed) { Animatable(if (changed == null) 1f else 0f) }
    LaunchedEffect(changed) {
        if (changed != null) appear.animateTo(1f, tween(260, easing = workspaceEase))
    }
    val onSwipe by rememberUpdatedState(swipe)
    val reduced = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    var drag by remember { mutableFloatStateOf(0f) }
    var committed by remember { mutableStateOf(false) }
    val offset by animateFloatAsState(drag, if (drag == 0f && !committed) tween(160, easing = workspaceEase) else snap())
    Box(Modifier.fillMaxWidth().clipToBounds()
        .graphicsLayer { alpha = appear.value; translationY = (-10).dp.toPx() * (1 - alpha) }
        .pointerInput(enabled, reduced) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // The list already has 20dp padding; reserve the remaining 2dp for edge Back.
                if (down.position.x < 2.dp.toPx() || down.position.x > size.width - 2.dp.toPx()) return@awaitEachGesture
                var active = false
                try {
                    while (true) {
                        val move = awaitPointerEvent().changes.singleOrNull() ?: break
                        if (move.isConsumed || move.id != down.id) break
                        val delta = move.position - down.position
                        if (!move.pressed) {
                            committed = active && abs(delta.x) >= 58.dp.toPx()
                            if (committed) onSwipe(if (delta.x > 0) "pin" else "archive")
                            break
                        }
                        if (!active && delta.getDistance() < 8.dp.toPx()) continue
                        if (!active && abs(delta.y) > abs(delta.x)) break
                        committed = false
                        active = true
                        move.consume()
                        if (!reduced) drag = (delta.x * .8f).coerceIn(-105.dp.toPx(), 105.dp.toPx())
                    }
                } finally {
                    drag = 0f
                }
            }
        }) {
        Row(Modifier.matchParentSize().background(pi.soft).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Glyph("pin", 20, pi.green)
            Glyph("archive", 20, pi.green)
        }
        val target = if (demo == null) Modifier else Modifier.gestureDemoTarget(demo) { if (enabled) swipe(demo) }
        Column(target.graphicsLayer { translationX = offset }.background(pi.paper)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val ready = status == "released" || status == "idle" || status == "running"
                Row(Modifier.weight(1f).press(row.title, enabled && ready, open)
                    .padding(horizontal = 4.dp, vertical = 17.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Spacer(Modifier.padding(top = 6.dp).size(8.dp).background(dot, CircleShape))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Label(row.title, weight = 570, height = 1.25)
                        Label("$project · $subtitle", size = 13.0, color = pi.sub, tracking = -.288 / 13)
                        if (error.isNotBlank()) Label(error, size = 13.0, color = pi.validation)
                    }
                    if (age.isNotEmpty()) Label(age, Modifier.padding(top = 3.dp), 13.0, 510, pi.sub, tracking = -.288 / 13)
                }
                Box(Modifier.size(48.dp).semantics { contentDescription = "Session actions" }
                    .press("Session actions", onClick = actions), contentAlignment = Alignment.Center) {
                    Glyph("ellipsis-vertical", 18, pi.sub)
                }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(pi.line))
        }
    }
}
