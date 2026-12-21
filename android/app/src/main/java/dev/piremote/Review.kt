package dev.piremote

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

private data class ReviewLine(val sign: Char, val text: String, val number: Int? = null)
private data class ReviewFile(val path: String, val lines: List<ReviewLine>) {
    val name = path.substringAfterLast('/')
    val folder = path.dropLast(name.length)
    val added = lines.count { it.sign == '+' }
    val removed = lines.count { it.sign == '-' }
}
private data class ReviewTarget(val file: ReviewFile, val row: Int? = null) {
    private val line = row?.let(file.lines::get)
    val title = "Comment on ${file.name}" + (line?.number?.let { ":$it" } ?: "")
    val reference: String get() {
        val path = if (file.path.any { it.isWhitespace() || it.isISOControl() }) JSONObject.quote(file.path) else file.path
        return "@$path" + (line?.number?.let { ":$it" } ?: "") + if (line?.sign == '-') " (removed) " else " "
    }
}
private val reviewHunk = Regex("""^@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@""")
private val reviewEase = CubicBezierEasing(.2f, 0f, 0f, 1f)
private const val codeHeight = 1.55
private const val codeTracking = -.007

private fun JSONObject.reviewFiles(): List<ReviewFile> = optJSONArray("files").objects().map { file ->
    var next = file.optInt("start", 1)
    var old = next
    val lines = file.optJSONArray("lines")
    ReviewFile(file.optString("path"), buildList {
        for (index in 0 until (lines?.length() ?: 0)) {
            val text = lines?.optString(index).orEmpty()
            val hunk = reviewHunk.find(text)
            if (hunk != null) {
                old = hunk.groupValues[1].toInt()
                next = hunk.groupValues[2].toInt()
                if (index != 0 || old > 1 || next > 1) add(ReviewLine('@', text))
            } else {
                when (val sign = text.firstOrNull()) {
                    '+' -> add(ReviewLine(sign, text.drop(1), next++))
                    '-' -> add(ReviewLine(sign, text.drop(1), old++))
                    ' ' -> {
                        add(ReviewLine(sign, text.drop(1), next++))
                        old++
                    }
                }
            }
        }
    })
}

@Composable
fun Review(
    ui: RemoteUi,
    firstPath: String? = null,
    v2: Boolean = true,
    openComposer: () -> Unit = { ui.route("chat") },
) {
    var response by remember(ui.id, ui.project) { mutableStateOf(if (ui.online) null else ui.changes) }
    var expanded by remember(ui.id, ui.project) { mutableStateOf(setOfNotNull(firstPath)) }
    var selected by remember(ui.id, ui.project) { mutableStateOf<ReviewTarget?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val demo = gestureDemo
    LaunchedEffect(ui.id, ui.project, ui.online, retry, firstPath) {
        if (!ui.online) return@LaunchedEffect
        failed = false
        val result = withTimeoutOrNull(15_000L) {
            suspendCancellableCoroutine<JSONObject> { continuation ->
                ui.command("changes") { if (continuation.isActive) continuation.resume(it) }
            }
        }
        if (result == null) failed = true
        else {
            val previous = response
            val paths = result.optJSONArray("files").objects().map { it.optString("path") }.toSet()
            if (previous == null) expanded = setOfNotNull(
                if (demo == "diff" || demo == "back") paths.firstOrNull() else firstPath
            )
            expanded = expanded.intersect(paths)
            if (previous?.optJSONArray("files")?.toString() != result.optJSONArray("files")?.toString()) selected = null
            response = result
        }
    }

    val files = remember(response) { response?.reviewFiles().orEmpty() }
    val single = files.indexOfFirst { it.path == expanded.singleOrNull() }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val reduced = scope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    val slide = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    var opening by remember { mutableStateOf("") }
    var drag by remember { mutableFloatStateOf(0f) }
    val dragOffset by animateFloatAsState(drag, if (drag == 0f) tween(160, easing = reviewEase) else snap())
    fun step(direction: Int) {
        val at = if (single >= 0) single + direction else if (direction > 0) 0 else files.lastIndex
        val file = files.getOrNull(at) ?: return
        expanded = setOf(file.path)
        selected = null
        opening = ""
        list.requestScrollToItem(at)
        if (!reduced) scope.launch {
            slide.snapTo(direction.toFloat())
            slide.animateTo(0f, tween(260, easing = reviewEase))
        }
    }
    val endSwipe by rememberUpdatedState<(Int) -> Unit> { direction ->
        if (direction != 0) step(direction)
        drag = 0f
    }
    val branch = response?.optString("branch").orEmpty().ifBlank {
        ui.state.snapshot?.optString("branch").orEmpty()
    }.ifBlank { ui.chat.optString("branch") }
    val back = { ui.route("chat") }

    Column(Modifier.fillMaxSize().gestureDemoTarget("back", back)) {
        Bar(back, "Changes") {
            ReviewStat(files.sumOf { it.added }, files.sumOf { it.removed })
            Spacer(Modifier.width(0.dp))
        }
        if (v2) ReviewBranch(branch.ifBlank { ui.project }, true, files.size, single, ::step)
        val swipe = if (v2 && files.isNotEmpty()) Modifier.gestureDemoTarget("diff") { step(1) }
            .pointerInput(reduced) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.position.x < 22.dp.toPx() || down.position.x > size.width - 22.dp.toPx())
                        return@awaitEachGesture
                    var active = false
                    var distance = 0f
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            if (!change.pressed) {
                                if (active) {
                                    change.consume()
                                    endSwipe(if (abs(distance) < 58.dp.toPx()) 0 else if (distance < 0) 1 else -1)
                                }
                                active = false
                                break
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (!active) {
                                if (hypot(dx, dy) < 8.dp.toPx()) continue
                                if (abs(dx) <= abs(dy)) break
                                active = true
                            }
                            distance = dx
                            change.consume()
                            if (!reduced) drag = (.8f * dx).coerceIn(-105.dp.toPx(), 105.dp.toPx())
                        }
                    } finally {
                        if (active) endSwipe(0)
                    }
                }
            } else Modifier
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().then(swipe)) {
            LazyColumn(
                Modifier.fillMaxSize().graphicsLayer {
                    translationX = if (slide.value != 0f) slide.value * 60.dp.toPx() else dragOffset
                    alpha = 1f - .6f * abs(slide.value)
                },
                state = list,
            ) {
                if (!v2) item {
                    ReviewBranch(listOf(ui.project, branch).filter(String::isNotBlank).joinToString(" / "), false)
                }
                if (files.isEmpty()) item {
                    Label(
                        when {
                            response != null -> "No changes"
                            !ui.online -> "Reconnect to view changes"
                            failed -> "Could not load changes"
                            else -> "Loading changes…"
                        },
                        Modifier.padding(20.dp), size = 14.0, color = pi.sub,
                    )
                }
                files.forEach { file ->
                    val open = file.path in expanded
                    item(key = "file:${file.path}") {
                        ReviewHeader(file, open, onFileComment = {
                            val target = ReviewTarget(file)
                            selected = if (selected == target) null else target
                        }) {
                            if (open) {
                                expanded = expanded - file.path
                                if (selected?.file == file) selected = null
                            } else {
                                expanded = expanded + file.path
                                opening = file.path
                                scope.launch {
                                    reveal.snapTo(1f)
                                    reveal.animateTo(0f, tween(260, easing = reviewEase))
                                }
                            }
                        }
                    }
                    if (open) {
                        if (file.lines.isEmpty()) item(key = "empty:${file.path}") {
                            Label("No text changes", Modifier.fillMaxWidth().background(pi.soft).padding(16.dp),
                                size = 13.0, color = pi.sub)
                        }
                        itemsIndexed(file.lines, key = { row, _ -> "line:$row:${file.path}" }) { row, line ->
                            val target = ReviewTarget(file, row)
                            ReviewCode(line, row, selected == target, if (opening == file.path) Modifier.graphicsLayer {
                                translationY = -7.dp.toPx() * reveal.value
                                alpha = 1f - reveal.value
                            } else Modifier) {
                                selected = if (selected == target) null else target
                            }
                        }
                    }
                }
            }
        }
        if (files.isNotEmpty() || failed) {
            ReviewRule()
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)) {
                val target = selected
                when {
                    target != null -> Wide(target.title, "message-square-plus") {
                        ui.edit(ui.draft + (if (ui.draft.isEmpty()) "" else "\n") + target.reference)
                        openComposer()
                    }
                    files.isEmpty() -> Wide("Retry", secondary = true, enabled = ui.online) { retry++ }
                    expanded.isEmpty() -> Wide("Expand all files", secondary = true) {
                        expanded = files.map { it.path }.toSet()
                        opening = ""
                    }
                    else -> Label("Tap a line to leave a comment", Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        size = 14.0, color = pi.sub, tracking = -.288 / 14, height = 1.55, align = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun ReviewBranch(
    branch: String,
    v2: Boolean,
    count: Int = 0,
    at: Int = -1,
    step: (Int) -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(
            start = if (v2) 19.dp else 20.dp, end = if (v2) 9.dp else 20.dp, top = if (v2) 0.dp else 14.dp,
            bottom = if (v2) 0.dp else 14.dp,
        ), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (v2) 4.dp else 6.dp),
    ) {
        Box(Modifier.width(if (v2) 18.dp else 16.dp), contentAlignment = Alignment.Center) {
            Glyph("git-branch", 16, pi.sub)
        }
        Label(branch, Modifier.weight(1f), size = 13.0, color = pi.sub, maxLines = 1, tracking = -.288 / 13)
        if (v2) {
            if (count != 0) Label(if (at < 0) "$count ${if (count == 1) "file" else "files"}" else "${at + 1} / $count",
                Modifier.padding(end = 6.dp), size = 13.0, color = pi.sub, mono = true)
            IconBtn("chevron-left", "Previous file", color = pi.sub, enabled = count != 0 && at != 0) { step(-1) }
            IconBtn("chevron-right", "Next file", color = pi.sub, enabled = count != 0 && at != count - 1) { step(1) }
        }
    }
}

@Composable
private fun ReviewRule() = Spacer(Modifier.fillMaxWidth().height(1.dp).background(pi.line))

@Composable
private fun ReviewStat(added: Int, removed: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("+$added", size = 13.5, weight = 520, color = pi.green, mono = true, tracking = -.035)
        if (removed != 0) Label("−$removed", size = 13.5, weight = 520, color = pi.validation, mono = true, tracking = -.035)
    }
}

@Composable
private fun ReviewHeader(file: ReviewFile, expanded: Boolean, onFileComment: () -> Unit, onClick: () -> Unit) {
    val line = pi.line
    val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(200, easing = cssEase))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 62.dp).drawBehind {
            drawRect(line, size = Size(size.width, 1.dp.toPx()))
        }.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .combinedClickable(
                role = Role.Button, onClickLabel = if (expanded) "Collapse file" else "Expand file",
                onLongClickLabel = "Comment on file", onLongClick = onFileComment, onClick = onClick,
            ).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Glyph("file-code-2", 19)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Label(file.name, size = 14.0, weight = 570, maxLines = 1, tracking = -.288 / 14)
            if (file.folder.isNotEmpty()) Label(file.folder, size = 12.0, weight = 420, color = pi.sub,
                maxLines = 1, tracking = -.288 / 12)
        }
        ReviewStat(file.added, file.removed)
        Glyph("chevron-down", 16, modifier = Modifier.graphicsLayer { rotationZ = turn })
    }
}

@Composable
private fun ReviewCode(line: ReviewLine, row: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink = pi.ink
    val background = if (selected) pi.selected else when (line.sign) {
        '+' -> pi.positive
        '-' -> pi.negative
        else -> pi.soft
    }
    val content = modifier.fillMaxWidth().background(background).drawBehind {
        if (selected) drawRect(ink, size = Size(4.dp.toPx(), size.height))
    }
    val (top, bottom) = with(LocalDensity.current) {
        // Round cumulative row offsets: rounding each 30.15dp row adds pixels down the patch.
        val textHeight = 13.sp.toPx() * codeHeight
        val rowHeight = textHeight + 10.dp.toPx()
        val padding = ((row + 1) * rowHeight).roundToInt() - (row * rowHeight).roundToInt() - ceil(textHeight).toInt()
        val safe = padding.coerceAtLeast(0)
        (safe / 2).toDp() to (safe - safe / 2).toDp()
    }
    if (line.number == null) {
        Label(line.text, content.padding(start = 52.dp, end = 8.dp, top = top, bottom = bottom),
            size = 13.0, color = pi.sub, mono = true, tracking = codeTracking, height = codeHeight)
    } else {
        val description = "Comment on ${if (line.sign == '-') "deleted " else ""}line ${line.number}"
        Row(
            content.press(description, onClick = onClick)
                .padding(start = 1.dp, end = 8.dp, top = top, bottom = bottom),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Label(line.number.toString(), Modifier.width(30.dp), size = 13.0, mono = true, height = codeHeight,
                color = if (selected) ink else lerp(ink, pi.sub, .6f), align = TextAlign.End)
            Label(line.sign.toString(), Modifier.width(15.dp), size = 13.0, mono = true, height = codeHeight,
                color = if (selected) ink else when (line.sign) { '+' -> pi.green; '-' -> pi.validation; else -> ink },
                align = TextAlign.Center)
            Label(line.text, Modifier.weight(1f), size = 13.0, mono = true, tracking = codeTracking,
                height = codeHeight, align = TextAlign.Left)
        }
    }
}
