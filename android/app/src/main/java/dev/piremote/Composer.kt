package dev.piremote

import android.animation.ValueAnimator
import androidx.compose.ui.text.style.TextAlign
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

private data class Completion(
    val label: String, val icon: String, val group: String = "", val resource: JSONObject? = null
)

private fun JSONObject.strings(key: String): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return List(array.length()) { array.optString(it) }.filter(String::isNotBlank)
}

private fun JSONObject.completions(files: Boolean): List<Completion> {
    if (files) return strings("paths").map { Completion(it, if (it.endsWith('/')) "folder" else "file-code-2") }
    return optJSONArray("resources").objects().map { item ->
        val group = item.optString("group")
        val name = item.optString("name")
        val icon = when (name) {
            "accessibility" -> "scan-eye"
            "test-first" -> "file-code-2"
            "design-review", "compact" -> "layers"
            "review" -> "file-diff"
            "shell-guard" -> "shield-check"
            "test-status" -> "activity"
            "tree" -> "list-tree"
            "session" -> "chart-pie"
            "model" -> "sliders-horizontal"
            else -> when (group) {
                "Skills" -> "layers"
                "Templates" -> "notebook-pen"
                "Extensions" -> "puzzle"
                else -> "slash"
            }
        }
        Completion(if (group == "Skills") "/skill:$name" else "/$name", icon, group, item)
    }
}

private val trigger = Regex("""(?:^|\s)([@/])(\S*)\z""")

@Composable
fun Composer(ui: RemoteUi, modifier: Modifier, suggestions: (Boolean) -> Unit) {
    val session = ui.id
    val expanded = ui.expanded
    val media = rememberMedia(ui)
    val pending = ui.chat.optJSONObject("pending")
    val running = ui.chat.optString("status") == "running"
    val ready = ui.draft.isNotBlank() || ui.attachments.isNotEmpty()
    val tooManyImages = ui.attachments.size > 4
    val available = ui.online && !ui.state.busy
    val stop = running && ui.online && (!ready || pending != null)
    val canSend = available && ready && !tooManyImages && pending == null && ui.chat.isNull("permission") &&
        (running || ui.chat.optString("status") == "idle")
    var queue by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var extension by remember { mutableStateOf<Completion?>(null) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val ime = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var focused by remember { mutableStateOf(false) }
    var hadIme by remember { mutableStateOf(ime) }
    LaunchedEffect(ime) {
        if (hadIme && !ime && focused) focusManager.clearFocus()
        hadIme = ime
    }
    var field by remember { mutableStateOf(TextFieldValue(ui.draft, TextRange(ui.draft.length))) }
    val value = if (field.text == ui.draft) field else TextFieldValue(ui.draft, TextRange(ui.draft.length))
    SideEffect { if (field.text != ui.draft) field = value }

    fun edit(next: TextFieldValue) {
        // Finishing an IME composition on blur can deliver the old text after a successful send.
        if (field.text == next.text && field.text != ui.draft) return
        val replaced = minOf(field.selection.min, next.selection.min)
        field = next
        if (next.text != ui.draft) ui.edit(next.text, replaced)
    }
    fun insert(text: String, start: Int = value.selection.min, end: Int = value.selection.max) {
        val gap = if (text.isNotEmpty() && start > 0 && !value.text[start - 1].isWhitespace()) " " else ""
        val replacement = gap + text
        edit(TextFieldValue(value.text.replaceRange(start, end, replacement), TextRange(start + replacement.length)))
        ui.focusDraft = true
    }
    fun hideKeyboard() {
        ui.focusDraft = false
        keyboard?.hide()
        focusManager.clearFocus()
    }
    LaunchedEffect(expanded) { if (expanded) ui.focusDraft = true }
    LaunchedEffect(ui.focusDraft, menu, extension, ui.sheet) {
        if (ui.focusDraft && !menu && extension == null && ui.sheet.isEmpty()) {
            focus.requestFocus()
            ui.focusDraft = false
            keyboard?.show()
        }
    }

    var dismissed by remember(value.text, value.selection, focused) { mutableStateOf(false) }
    val hit = remember(value.text, value.selection, focused, dismissed, ui.online) {
        if (!focused || dismissed || !ui.online || !value.selection.collapsed) null
        else trigger.find(value.text.substring(0, value.selection.start))
    }
    val prefix = hit?.groupValues?.get(1)
    val files = prefix == "@"
    var pool by remember(prefix) { mutableStateOf<List<Completion>?>(null) }
    LaunchedEffect(prefix) {
        if (prefix != null) ui.command(if (files) "paths" else "resources") { pool = it.completions(files) }
    }
    val query = hit?.groupValues?.get(2).orEmpty()
    val matches = remember(pool, query) {
        pool.orEmpty().filter { it.label.contains(query, ignoreCase = true) }
            .sortedByDescending { it.label.equals("$prefix$query", ignoreCase = true) }
    }
    SideEffect { suggestions(prefix != null && (pool == null || matches.isNotEmpty())) }
    fun choose(choice: Completion) {
        val start = hit?.groups?.get(1)?.range?.first ?: return
        val end = value.selection.end
        val resource = choice.resource
        val name = resource?.optString("name")
        if (choice.group == "Commands" && name in listOf("tree", "session", "compact", "model")) {
            insert("", start, end)
            hideKeyboard()
            if (name == "model") ui.panel("models")
            else {
                ui.expand(false)
                ui.route(if (name == "tree") "tree" else "context")
            }
        } else if (choice.group == "Extensions") {
            insert("", start, end)
            hideKeyboard()
            extension = choice
        } else {
            val text = if (choice.group == "Templates") resource?.optString("text").orEmpty()
                .ifBlank { choice.label } else choice.label
            insert("$text ", start, end)
        }
    }
    fun send() {
        if (!canSend) return
        val body = JSONObject().put("text", ui.draft)
        if (ui.attachments.isNotEmpty()) body.put("images", JSONArray(ui.attachments))
        if (running) body.put("mode", if (queue) "followUp" else "steer")
        ui.command("prompt", body) {
            if (ui.id == session && ui.page == "chat" && ui.draft.isEmpty() && ui.attachments.isEmpty()) {
                hideKeyboard()
                ui.expand(false)
            }
        }
    }
    fun restore(message: JSONObject, showKeyboard: Boolean) {
        ui.prependDraft(session, message.optString("text"), chatImages(message))
        queue = message.optString("mode") == "followUp"
        if (showKeyboard && ui.id == session && ui.page == "chat") ui.focusDraft = true
    }
    fun stopRun() {
        ui.command("stop") {
            it.optJSONObject("pending")?.let { message -> restore(message, false) }
            ui.toast("Run stopped")
        }
    }
    BackHandler(hit != null) { dismissed = true }

    val routing = running && ready && ui.online && pending == null && hit == null
    val showAttachments = !(expanded && hit != null) && ui.attachments.isNotEmpty()
    val predictions: @Composable () -> Unit = {
        if (hit != null) Predictions(files, matches, pool == null, expanded, showAttachments,
            { dismissed = true }, ::choose)
    }
    val routeSwitcher: @Composable () -> Unit = {
        if (routing) SendRoute(queue) { queue = it }
    }
    val insets = if (expanded) Modifier.padding(horizontal = 14.dp).padding(bottom = if (ime) 10.dp else 4.dp)
        else Modifier.padding(bottom = if (ime) 6.dp else 0.dp)
    BoxWithConstraints(modifier.fillMaxWidth().then(insets)) {
        // Keep the editor usable in landscape, where the IME can leave less than one toolbar.
        val minimum = 310.dp + (if (showAttachments) 90.dp else 0.dp) + (if (tooManyImages) 30.dp else 0.dp) +
            (if (pending != null) 110.dp else 0.dp) + (if (hit != null) 96.dp else 0.dp)
        val height = if (expanded) Modifier.height(maxOf(maxHeight, minimum)) else Modifier
        val scroll = if (maxHeight < if (expanded) minimum else minimum + 86.dp)
            Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.fillMaxWidth().then(scroll).then(height)) {
            if (expanded) EditorBar({ ui.expand(false) }, { hideKeyboard(); ui.expand(false) })
            if (pending != null) PendingMessage(pending, ui.online, available, ime) { recall ->
                ui.command("cancelPending", JSONObject().put("pendingId", pending.optString("id")).put("recall", recall)) {
                    if (recall) restore(it.optJSONObject("pending") ?: pending, true)
                }
            }
            if (!expanded) {
                routeSwitcher()
                predictions()
            }
            DraftSurface(expanded, focused, if (expanded) Modifier.weight(1f) else Modifier, ui::expand) {
                if (showAttachments) {
                    Attachments(ui)
                    if (tooManyImages) Label("Remove images to stay within the 4-image limit.",
                        Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp), size = 13.0, color = pi.validation)
                }
                Row(if (expanded) Modifier.weight(1f) else Modifier.heightIn(min = 33.dp)) {
                    val max = when {
                        expanded -> Modifier.fillMaxHeight()
                        showAttachments && focused -> Modifier.heightIn(max = 90.dp)
                        hit != null -> Modifier.heightIn(max = 70.dp)
                        else -> Modifier.heightIn(max = 142.dp)
                    }
                    val hint = when {
                        !ui.online -> "Draft a message…"
                        running -> "Steer Pi or queue a follow-up…"
                        else -> "Message Pi…"
                    }
                    val style = TextStyle(color = pi.ink, fontFamily = inter, letterSpacing = (-.018).em,
                        textMotion = TextMotion.Animated,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                        fontSize = if (expanded) 18.sp else 16.sp, lineHeight = if (expanded) 28.8.sp else 23.2.sp)
                    BasicTextField(
                        value = value, onValueChange = ::edit, textStyle = style, cursorBrush = SolidColor(pi.ink),
                        modifier = Modifier.weight(1f).then(max).heightIn(min = 33.dp)
                            .focusRequester(focus).onFocusChanged { focused = it.isFocused }
                            .semantics { contentDescription = "Message Pi" }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown || value.composition != null) return@onPreviewKeyEvent false
                                val enter = event.key == Key.Enter && !event.isShiftPressed
                                when {
                                    event.key == Key.Escape && hit != null -> { dismissed = true; true }
                                    (event.key == Key.Tab || enter) && matches.isNotEmpty() -> { choose(matches.first()); true }
                                    enter && (!expanded || event.isCtrlPressed || event.isMetaPressed) &&
                                        event.nativeKeyEvent.flags and android.view.KeyEvent.FLAG_SOFT_KEYBOARD == 0 -> { send(); true }
                                    else -> false
                                }
                            }.padding(horizontal = 8.dp, vertical = 2.dp),
                        decorationBox = { inner ->
                            Box {
                                if (value.text.isEmpty()) Label(hint, size = if (expanded) 18.0 else 16.0,
                                    color = pi.sub, height = if (expanded) 1.6 else 1.45)
                                Box(Modifier.wrapPath(value.text, style)) { inner() }
                            }
                        }
                    )
                    if (!expanded) Box(Modifier.size(48.dp, 33.dp).offset(y = (-2).dp)
                        .press("Expand composer") { ui.expand(true) }, Alignment.Center) {
                        Glyph("maximize-2", 18, pi.sub)
                    }
                }
                if ((focused || expanded) && hit == null) {
                    Shortcuts(expanded, { insert("@") }, { insert("/") }, { hideKeyboard(); media.images(fromEditor = true) })
                }
                Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).press("Add context") { hideKeyboard(); menu = true }
                        .padding(4.dp).background(pi.soft, CircleShape), Alignment.Center) { Glyph("plus") }
                    Row(Modifier.weight(1f).height(48.dp).press("Model and thinking") {
                        hideKeyboard(); ui.panel("models")
                    }.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Label(ui.chat.optString("model").removePrefix("Claude ").ifBlank { "Model" },
                            Modifier.weight(1f, fill = false), size = 14.0, weight = 520, maxLines = 1)
                        Glyph("chevron-down", 15)
                    }
                    IconBtn("mic", "Dictate a message") { hideKeyboard(); media.voice() }
                    val enabled = if (stop) available else canSend
                    Box(Modifier.size(48.dp)
                        .press(if (stop) "Stop run" else "Send message", enabled) { if (stop) stopRun() else send() }
                        .padding(3.dp).background(if (!stop && ready && ui.online) pi.green else pi.ink, CircleShape),
                        Alignment.Center) {
                        if (stop) Glyph("square", 16, pi.paper)
                        else Glyph("arrow-up", 22, pi.paper)
                    }
                }
            }
            if (expanded) {
                routeSwitcher()
                predictions()
            }
        }
    }
    if (menu) Sheet("Add to prompt", { menu = false }) {
        Item("at-sign", "Files & folders", "Insert a path from ${ui.project}") { menu = false; insert("@") }
        Item("image-plus", "Screenshots", "Attach an image from your phone") { menu = false; media.images() }
        Item("blocks", "Skills & commands", "Browse installed tools and templates") {
            menu = false; ui.expand(false); ui.route("library")
        }
        val suggestion = ui.chat.chatText("suggestion").ifBlank { "Summarize the latest changes in this project." }
        Item("message-square-plus", "Suggested prompt", suggestion) { menu = false; insert(suggestion) }
    }
    extension?.resource?.let { ResourcePreview(ui, it) { extension = null } }
}

// Keep a trailing file completion together without inserting invisible characters into the editor.
@Composable
private fun Modifier.wrapPath(text: String, style: TextStyle): Modifier {
    val draft = text.trimEnd()
    val split = draft.lastIndexOf(' ')
    if (split <= 0 || draft.lastIndexOf('/') <= split || '\n' in draft) return this
    val measurer = rememberTextMeasurer()
    return layout { child, constraints ->
        val bounds = constraints.copy(minWidth = 0, minHeight = 0)
        fun width(part: String) = measurer.measure(part, style, constraints = bounds).size.width
        val prefix = width(draft.substring(0, split + 1))
        val path = width(draft.substring(split + 1))
        val limit = if (prefix + path > bounds.maxWidth) maxOf(prefix, path) else bounds.maxWidth
        val field = child.measure(constraints.copy(minWidth = 0, maxWidth = limit))
        layout(constraints.maxWidth, field.height) { field.placeRelative(0, 0) }
    }
}

@Composable
private fun DraftSurface(
    expanded: Boolean, focused: Boolean, modifier: Modifier, expand: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    val motion = remember { Animatable(0f) }
    var pull by remember { mutableFloatStateOf(0f) }
    var top by remember { mutableFloatStateOf(0f) }
    var lastExpanded by remember { mutableStateOf(expanded) }
    fun settle(offset: Float, ms: Int) {
        scope.launch {
            motion.snapTo(offset)
            motion.animateTo(0f, tween(ms, easing = ease))
        }
    }
    val shape = RoundedCornerShape(27.dp)
    val frame = if (expanded) Modifier else Modifier
        .shadow(if (focused) 0.dp else 2.dp, shape, clip = false)
        .background(pi.paper, shape).border(if (focused) 2.dp else 1.dp, pi.field, shape)
        .padding(horizontal = 12.dp).padding(bottom = 9.dp)
    Column(modifier.fillMaxWidth().onGloballyPositioned { coordinates ->
        val y = coordinates.positionInRoot().y
        if (lastExpanded != expanded) {
            if (ValueAnimator.areAnimatorsEnabled()) settle(top + pull - y, 290)
            lastExpanded = expanded
            pull = 0f
        }
        top = y
    }.graphicsLayer { translationY = pull + motion.value }.then(frame)) {
        Box(Modifier.fillMaxWidth().height(if (expanded) 31.dp else 32.dp)
            .pointerInput(expanded) {
                val threshold = 58.dp.toPx()
                val slop = 8.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var dragging = false
                    var delta = Offset.Zero
                    do {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        delta += change.position - change.previousPosition
                        if (!dragging && delta.getDistance() >= slop) {
                            if (abs(delta.y) <= abs(delta.x)) break
                            dragging = true
                        }
                        if (dragging) {
                            change.consume()
                            if (ValueAnimator.areAnimatorsEnabled()) pull = delta.y * .55f
                            if (!change.pressed && abs(delta.y) >= threshold && expanded == (delta.y > 0)) {
                                expand(delta.y < 0)
                                return@awaitEachGesture
                            }
                        }
                    } while (change.pressed)
                    if (dragging) {
                        settle(pull, 160)
                        pull = 0f
                    }
                }
            }.gestureDemoTarget("pull").press("Toggle full editor") { expand(!expanded) }, Alignment.Center) {
            Box(Modifier.size(38.dp, 4.dp).background(pi.dot, CircleShape))
        }
        content()
    }
}

@Composable
private fun EditorBar(collapse: () -> Unit, done: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.widthIn(min = 98.dp).height(48.dp).press("Collapse", onClick = collapse),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Glyph("chevron-down", 20, pi.green)
            Label("Collapse", size = 14.0, color = pi.green)
        }
        Label("Draft", weight = 700)
        Box(Modifier.width(98.dp).height(48.dp).press("Done", onClick = done), Alignment.CenterEnd) {
            Label("Done", size = 14.0, color = pi.green)
        }
    }
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(pi.line))
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Shortcuts(expanded: Boolean, file: () -> Unit, command: () -> Unit, image: () -> Unit) {
    val largeText = LocalDensity.current.fontScale > 1.25f
    Column(if (expanded) Modifier else Modifier.padding(horizontal = 2.dp, vertical = 7.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(pi.line))
        Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            @Composable
            fun Shortcut(name: String, icon: String, size: Int, action: () -> Unit) {
                Row(Modifier.weight(if (largeText && name == "Command") 1.5f else 1f)
                    .heightIn(min = 43.dp).press(name, onClick = action),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                    if (!largeText) Glyph(icon, size, pi.sub)
                    Label(name, size = 13.0, weight = 520, align = TextAlign.Center)
                }
            }
            Shortcut("File", "at-sign", 17, file)
            Shortcut("Command", "slash", 15, command)
            Shortcut("Image", "image", 17, image)
        }
    }
}

@Composable
private fun SendRoute(queue: Boolean, choose: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    val selectionAlpha = remember { Animatable(1f) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().background(pi.soft, RoundedCornerShape(22.dp)).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (followUp in listOf(false, true)) {
                val active = followUp == queue
                val color = if (active) pi.ink else pi.sub
                val name = if (followUp) "Queue" else "Steer"
                val shape = RoundedCornerShape(20.dp)
                val background = if (active) Modifier.graphicsLayer { alpha = selectionAlpha.value }
                    .shadow(2.dp, shape).background(pi.selected, shape) else Modifier
                Row(Modifier.weight(1f).heightIn(min = 42.dp).then(background)
                    .semantics { selected = active }.press(name) {
                        choose(followUp)
                        if (ValueAnimator.areAnimatorsEnabled()) scope.launch {
                            selectionAlpha.snapTo(.2f)
                            selectionAlpha.animateTo(1f, tween(260, easing = ease))
                        }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally)) {
                    Glyph(if (followUp) "list-plus" else "signpost", if (followUp) 18 else 17, color)
                    Label(name, size = 14.0, weight = 550, color = color)
                }
            }
        }
        Label(if (queue) "Send when Pi finishes this run" else "Send after the current tools finish",
            Modifier.padding(top = 8.dp), size = 13.0, color = pi.sub)
    }
}

@Composable
private fun PendingMessage(
    pending: JSONObject, online: Boolean, available: Boolean, ime: Boolean, cancel: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(bottom = if (ime) 8.dp else 12.dp)
        .background(pi.soft, RoundedCornerShape(16.dp)).padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Column(Modifier.weight(1f).heightIn(max = if (ime) 60.dp else 80.dp).verticalScroll(rememberScrollState())) {
            val title = when {
                pending.optBoolean("interrupted") -> "Delivery uncertain · Check chat before resending"
                pending.optString("mode") == "followUp" -> "Queued follow-up"
                else -> "Steer pending"
            }
            val image = if (chatImages(pending).isEmpty()) "" else " · Image attached"
            Label(title + image, size = 13.0, color = pi.sub)
            pending.optString("text").takeIf(String::isNotEmpty)?.let { Label(it, size = 14.0) }
        }
        if (online) {
            IconBtn("pencil", "Recall and edit message", enabled = available) { cancel(true) }
            IconBtn("x", "Discard message", enabled = available) { cancel(false) }
        }
    }
}

@Composable
private fun Predictions(
    files: Boolean, matches: List<Completion>, loading: Boolean, expanded: Boolean, attachments: Boolean,
    dismiss: () -> Unit, choose: (Completion) -> Unit
) {
    val appear = remember { Animatable(if (ValueAnimator.areAnimatorsEnabled()) 0f else 1f) }
    LaunchedEffect(Unit) { if (appear.value < 1f) appear.animateTo(1f, tween(180, easing = ease)) }
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().padding(start = 1.dp, end = 1.dp, top = if (expanded) 5.dp else 0.dp, bottom = 9.dp)
        .graphicsLayer { alpha = appear.value; translationY = 8.dp.toPx() * (1 - alpha) }
        .shadow(2.dp, shape).clip(shape).background(pi.paper).border(1.dp, pi.line, shape).padding(1.dp)) {
        Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(if (files) "Insert path" else "Commands", size = 13.0, weight = 550)
            Label(if (loading) "Loading…" else "${matches.size} matches", Modifier.weight(1f), size = 13.0, color = pi.sub)
            Box(Modifier.size(41.dp, 36.dp).press("Cancel completion", onClick = dismiss), Alignment.Center) {
                Glyph("x", 16, pi.sub)
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(pi.line))
        val max = if (attachments) 112.dp else if (expanded) 121.dp else 150.dp
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = max)) {
            if (!loading && matches.isEmpty()) item {
                Label("No matches. Keep typing or dismiss.", Modifier.padding(10.dp), size = 14.0, color = pi.sub)
            }
            items(matches) { choice ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).press(choice.label) { choose(choice) }
                    .padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Glyph(choice.icon, 18)
                    Label(choice.label, Modifier.weight(1f), size = 13.5, mono = true, tracking = -.035, height = 1.6)
                    if (files) Glyph("corner-down-left", 15)
                    else Label(choice.group, size = 12.0, color = pi.sub)
                }
            }
        }
    }
}
