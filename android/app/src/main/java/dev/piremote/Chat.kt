package dev.piremote

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import org.json.JSONObject
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun Chat(ui: RemoteUi, titleMotion: GraphicsLayerScope.() -> Unit) = key(ui.id) {
    val chat = ui.chat
    val status = chat.optString("status")
    val started = chat.optLong("started")
    val messages = chat.optJSONArray("messages").objects()
    val partial = chat.chatText("partial")
    val tools = chat.optJSONArray("tools").objects()
    val permissionId = chat.optJSONObject("permission")?.optString("id").orEmpty()
    val proposal = chat.optJSONObject("proposal")
    val proposalId = proposal?.optString("id").orEmpty()
    val files = remember(ui.changes) { ui.changes?.optJSONArray("files").objects() }
    var openTools by remember(started) { mutableStateOf(emptySet<Int>()) }
    var showRun by remember { mutableStateOf(false) }
    var showTestResource by remember { mutableStateOf(false) }
    var messageActions by remember { mutableStateOf<JSONObject?>(null) }
    var confirmProposal by remember(proposalId) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val hideKeyboard = { focus.clearFocus(); keyboard?.hide(); Unit }
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val openPanel: (String) -> Unit = { panel -> hideKeyboard(); ui.panel(panel) }
    val toggleTools = { openTools = if (openTools.isEmpty()) tools.indices.toSet() else emptySet() }
    val scroll = rememberLazyListState()
    val itemCount by remember { derivedStateOf { scroll.layoutInfo.totalItemsCount } }
    var threadHeight by remember { mutableIntStateOf(0) }
    var followTail by remember { mutableStateOf(true) }
    var wasTyping by remember { mutableStateOf(false) }
    var suggesting by remember { mutableStateOf(false) }

    LaunchedEffect(scroll) {
        snapshotFlow { scroll.isScrollInProgress }.drop(1).collect { moving ->
            if (!moving) followTail = !scroll.canScrollForward
        }
    }

    LaunchedEffect(ui.online, status, tools.size, messages.size) {
        if (ui.online && status in listOf("running", "idle")) {
            ui.command("changes") {
                ui.branch = it.chatText("branch").ifBlank { chat.chatText("branch") }
            }
            ui.command("usage")
        }
    }
    LaunchedEffect(ui.online, permissionId) {
        if (ui.online && permissionId.isNotBlank()) {
            showRun = false
            showTestResource = false
            messageActions = null
            confirmProposal = false
            openPanel("permission")
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (!ui.expanded) {
            ChatBar(ui, titleMotion, openPanel)
            OfflineBanner(ui)
            val thread = Modifier.fillMaxWidth().weight(1f)
            val error = chat.chatText("error")
            if (messages.isEmpty() && partial.isBlank() && tools.isEmpty() && proposal == null &&
                status == "idle" && permissionId.isBlank() && error.isBlank() && !ui.showTests
            ) {
                Welcome(ui, thread)
            } else {
                val lastUser = messages.indexOfLast { it.optString("role") == "user" }
                val toolsAfter = chat.optInt("toolsAfter", messages.size).coerceIn(0, messages.size)
                val history = remember(chat.optJSONArray("previousTools")) {
                    chat.optJSONArray("previousTools").objects().groupBy { it.optInt("after") }
                }
                val review: (String) -> Unit = { path -> hideKeyboard(); ui.route("review", path) }
                LazyColumn(
                    state = scroll,
                    modifier = thread.onSizeChanged { threadHeight = it.height },
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 21.dp, bottom = 12.dp)
                ) {
                    fun messageItems(start: Int, end: Int) = items(end - start) { offset ->
                        val i = start + offset
                        val message = messages[i]
                        when (message.optString("role")) {
                            "user" -> UserBubble(ui, message, i == lastUser, hideKeyboard) {
                                hideKeyboard()
                                messageActions = message
                            }
                            "assistant" -> PiReply(message.chatText("text"), message.optLong("timestamp"), i > 1)
                        }
                        history[i + 1]?.let { previous ->
                            var expanded by remember(previous) { mutableStateOf(emptySet<Int>()) }
                            ToolEvidence(previous, files, expanded, { expanded = it }, review)
                        }
                    }
                    messageItems(0, toolsAfter)
                    if (tools.isNotEmpty()) item {
                        ToolEvidence(tools, files, openTools, { openTools = it }, review)
                    }
                    messageItems(toolsAfter, messages.size)
                    if (partial.isNotBlank()) item { PiReply(partial, later = messages.size > 1) }
                    if (proposal != null && proposalId.isNotBlank()) item {
                        val card = proposal.optJSONArray("card")
                        if (card != null) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(pi.soft, RoundedCornerShape(18.dp)).padding(16.dp)
                            ) {
                                Label("Suggested by Pi", size = 13.0, color = pi.green, weight = 550)
                                AgentCard(card.toString()) { action ->
                                    val prompt = proposal.optString("prompt")
                                    if (action == "preview" && ui.online && ui.chat.optString("status") == "idle" &&
                                        ui.chat.optJSONObject("proposal")?.optString("id") == proposalId &&
                                        prompt.isNotBlank()
                                    ) {
                                        when (proposal.optString("kind")) {
                                            "session" -> { hideKeyboard(); confirmProposal = true }
                                            "button" -> {
                                                ui.edit(appendChatDraft(ui.draft, prompt))
                                                ui.focusDraft = true
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (error.isNotBlank()) item {
                        Label(error, Modifier.padding(vertical = 8.dp), size = 14.0, color = pi.failureTitle)
                    }
                    if (status == "opening") item {
                        Label("Opening session…", size = 14.0, color = pi.sub)
                    }
                    if (ui.showTests) item {
                        val status = chat.chatTestStatus().replace(
                            Regex("""^(\d+) of \d+ tests passed · (\d+) running$"""), "$1 passed, $2 running")
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 7.dp)
                                .clip(RoundedCornerShape(18.dp)).background(pi.soft)
                                .press("Test status, $status") { hideKeyboard(); showTestResource = true }
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Glyph("activity", 17)
                            Label("Test status · $status", size = 15.0, height = 1.5, tracking = -.288 / 15, maxLines = 2)
                        }
                    }
                    if (!ui.online && status.isNotBlank()) item {
                        val lastSeen = if (status == "running") "Last seen ${chat.runActivity().replaceFirstChar { it.lowercase() }}"
                            else "Last seen: $status"
                        val age = lastContactAge(ui.lastOnline)
                        Label(if (age.isBlank()) lastSeen else "$lastSeen · $age",
                            Modifier.padding(top = 4.dp), size = 14.0, color = pi.sub)
                    } else if (permissionId.isNotBlank()) item {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(CircleShape)
                                .border(1.dp, pi.dot, CircleShape)
                                .press("Review permission") { openPanel("permission") },
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Glyph("shield-check", 20, pi.green)
                            Label("Review permission", color = pi.green, weight = 550)
                        }
                    } else if (status == "running") item {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .then(if (tools.isEmpty()) Modifier else Modifier.gestureDemoTarget("double", toggleTools))
                                .combinedClickable(
                                    role = Role.Button,
                                    onClickLabel = "Run details",
                                    onClick = { hideKeyboard(); showRun = true },
                                    onDoubleClick = if (tools.isEmpty()) null else toggleTools
                                ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RunWave()
                            Label(chat.runActivity(), size = 15.0, weight = 530)
                            RunElapsed(started, colorIsMuted = true)
                            Spacer(Modifier.weight(1f))
                            Glyph("chevron-right", 15, pi.sub)
                        }
                    }
                    if (status == "idle" && chat.optBoolean("stopped")) item {
                        Label("Run stopped. Changes are still on the host.", Modifier.padding(top = 4.dp),
                            size = 14.0, color = pi.sub, height = 1.55)
                    }
                    item { Spacer(Modifier.height(1.dp)) }
                }
                val holding = gestureDemo == "hold"
                LaunchedEffect(itemCount, partial, threadHeight, typing, holding, suggesting) {
                    if (holding && lastUser >= 0) {
                        followTail = false
                        scroll.requestScrollToItem(if (tools.isNotEmpty() && toolsAfter <= lastUser) lastUser + 1 else lastUser)
                        return@LaunchedEffect
                    }
                    // The IME and routing controls can resize the thread without adding an item.
                    if (typing && !wasTyping) followTail = true
                    wasTyping = typing
                    if (itemCount > 0 && followTail && !suggesting && !scroll.isScrollInProgress) {
                        scroll.requestScrollToItem(itemCount - 1)
                    }
                }
            }
            if (!typing) ChatOverview(ui, files, ui.usage)
        }
        Composer(
            ui,
            if (ui.expanded) Modifier.fillMaxSize()
            else Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 4.dp)
        ) { suggesting = it }
    }

    if (showRun) RunSheet(
        ui, { showRun = false },
        expanded = openTools.isNotEmpty(),
        toggle = { toggleTools(); showRun = false }
    )
    if (showTestResource) {
        val resource = remember {
            JSONObject().put("name", "test-status").put("group", "Extensions").put("control", "tests")
                .put("description", "Show a live test summary in the conversation.")
        }
        ResourcePreview(ui, resource) { showTestResource = false }
    }
    messageActions?.let { MessageActionSheet(ui, it) { messageActions = null } }
    if (confirmProposal && proposal != null) {
        ProposalSheet(ui, proposal) { confirmProposal = false }
    }
}

@Composable
private fun ChatBar(ui: RemoteUi, titleMotion: GraphicsLayerScope.() -> Unit, panel: (String) -> Unit) {
    val title = ui.chat.optString("title").ifBlank { "Session" }
    val host = listOf(ui.host, ui.chat.optString("repo", ui.project)).filter(String::isNotBlank).joinToString(" · ")
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = barHeight() - 1.dp)
                .padding(start = 10.dp, end = 10.dp, bottom = minOf(6.dp, barHeight() - 49.dp)),
            horizontalArrangement = Arrangement.spacedBy(1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBtn("menu", "Sessions") { ui.route("workspace") }
            Column(
                Modifier.weight(1f).padding(start = 4.dp).heightIn(min = 48.dp)
                    .press("$title, ${if (host.isBlank()) "Remote host" else host}") { panel("host") },
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
            ) {
                Label(title, Modifier.graphicsLayer(titleMotion), size = 17.0, weight = 620, tracking = -.036, height = 1.0, maxLines = 1)
                if (host.isNotBlank()) Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(8.dp).background(if (ui.online) pi.green else pi.sub, CircleShape))
                    Label(host, size = 13.0, color = pi.sub, tracking = 0.0, height = 1.0, maxLines = 1)
                }
            }
            IconBtn("list-tree", "Session tree") { ui.route("tree") }
            IconBtn("ellipsis-vertical", "Session options") { panel("menu") }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(pi.line))
    }
}

@Composable
private fun Welcome(ui: RemoteUi, modifier: Modifier) = BoxWithConstraints(modifier) {
    // Keep the action visible as multiline drafts and the IME reduce the space above them.
    val heading = with(LocalDensity.current) { 35.sp.toDp() }
    val details = with(LocalDensity.current) { 20.sp.toDp() }
    val twoLines = maxWidth < 40.dp + with(LocalDensity.current) { 23.sp.toDp() * 11.3f }
    val titleHeight = if (twoLines) heading * 2 else heading
    val showTitle = maxHeight >= titleHeight + 70.dp
    val available = maxHeight - titleHeight - details
    val tight = available < 155.dp
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(if (tight) 5.dp else 10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (available >= 126.dp)
            Glyph("pi", 39, pi.green, Modifier.padding(bottom = if (tight) 2.dp else 6.dp))
        if (showTitle)
            Label("What should Pi work on?", size = 23.0, weight = 590, height = 1.52, tracking = -.04, align = TextAlign.Center)
        if (available >= 76.dp)
            Label(listOf(ui.host, ui.project).filter(String::isNotBlank).joinToString(" · "),
                size = 13.0, height = 1.52, color = pi.sub, align = TextAlign.Center, maxLines = 1)
        Row(
            Modifier.padding(top = if (tight) 4.dp else 12.dp).heightIn(min = 48.dp).press("Suggest a task") {
                ui.edit(appendChatDraft(ui.draft, "Summarize the latest changes in this project."))
                ui.focusDraft = true
            }.border(1.dp, pi.dot, CircleShape).padding(horizontal = 17.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph("plus", 17)
            Label("Suggest a task", size = 14.0, weight = 550, align = TextAlign.Center)
        }
    }
}

@Composable
private fun UserBubble(ui: RemoteUi, message: JSONObject, demoTarget: Boolean, hideKeyboard: () -> Unit, actions: () -> Unit) {
    val text = message.chatText("text")
    val images = chatImages(message)
    val openActions by rememberUpdatedState(actions)
    val dismissKeyboard by rememberUpdatedState(hideKeyboard)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 22.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBtn("ellipsis", "Message actions", color = pi.sub, onClick = actions)
        Column(
            Modifier.weight(1f, fill = false)
                .then(if (demoTarget) Modifier.gestureDemoTarget("hold", actions) else Modifier)
                .background(pi.soft, RoundedCornerShape(23.dp, 23.dp, 6.dp, 23.dp))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { dismissKeyboard() }, onLongPress = { openActions() })
                }
                .semantics { onLongClick(label = "Message actions") { openActions(); true } }
                .padding(horizontal = 17.dp, vertical = 14.dp)
        ) {
            if (images.isNotEmpty()) SentImages(ui, images)
            if (text.isNotEmpty()) Label(text, size = 16.5, height = 1.44)
        }
    }
}

@Composable
private fun PiReply(text: String, timestamp: Long = 0L, later: Boolean) {
    if (text.isBlank()) return
    Row(Modifier.padding(top = 1.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Glyph("pi", 21, pi.green)
        Label("Pi", size = 16.0, weight = 650)
        if (timestamp > 0) {
            val time = DateFormat.getTimeFormat(LocalContext.current).format(Date(timestamp))
            Label(time, size = 13.0, weight = 420, color = pi.sub, tracking = 0.0)
        }
    }
    Label(text, if (later) Modifier.padding(top = 6.dp, bottom = 20.dp) else Modifier,
        size = 16.5, height = 1.52, tracking = -.288 / 16.5)
}

@Composable
private fun ToolEvidence(
    tools: List<JSONObject>,
    files: List<JSONObject>,
    expanded: Set<Int>,
    setExpanded: (Set<Int>) -> Unit,
    review: (String) -> Unit
) {
    val revealTool = remember { BringIntoViewRequester() }
    var previousSize by remember { mutableIntStateOf(0) }
    LaunchedEffect(expanded) {
        val opening = expanded.size > previousSize
        previousSize = expanded.size
        if (opening) {
            withFrameNanos { }
            revealTool.bringIntoView()
        }
    }
    val line = pi.line
    val appearOffset = with(LocalDensity.current) { 8.dp.roundToPx() }
    Column(
        Modifier.fillMaxWidth().padding(top = 13.dp, bottom = 4.dp).drawBehind {
            val x = 12.5.dp.toPx()
            drawLine(line, Offset(x, 24.dp.toPx()), Offset(x, size.height - 24.dp.toPx()), 1.dp.toPx())
        }
    ) {
        tools.forEachIndexed { i, tool ->
            val name = tool.optString("name")
            val title = tool.chatText("title").ifBlank { name.ifBlank { "Tool" } }
            val detail = tool.chatText("detail")
            val error = tool.optBoolean("error")
            val (prefix, code) = if (error) "Failed: " to title else toolLabel(name, title)
            val file = when (name.lowercase()) {
                "edit", "write" -> files.singleOrNull {
                    val path = it.optString("path")
                    path.isNotBlank() && (title.removePrefix("./") == path || detail.lineSequence().any { line -> line.trim() == path } ||
                        title.endsWith(" $path") || title.endsWith(" ${path.substringAfterLast('/')}"))
                }
                else -> null
            }
            val icon = when (name.lowercase()) {
                "read" -> "file-text"
                "write" -> "file-plus-2"
                "edit" -> "file-pen-line"
                "bash", "shell" -> "terminal"
                else -> "activity"
            }
            val isOpen = i in expanded
            val shape = RoundedCornerShape(14.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
                    .semantics { stateDescription = if (isOpen) "Expanded" else "Collapsed" }
                    .press(prefix + code.orEmpty()) { setExpanded(if (isOpen) expanded - i else expanded + i) },
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(25.dp, 30.dp).background(pi.paper),
                    contentAlignment = Alignment.Center
                ) {
                    Glyph(icon, 18, if (error) pi.validation else pi.sub)
                }
                ToolLabel(prefix, code, Modifier.weight(1f), if (error) pi.failureTitle else pi.ink)
                if (file != null) DiffStat(listOf(file))
                val angle by animateFloatAsState(if (isOpen) 180f else 0f,
                    tween(200, easing = cssEase))
                Glyph("chevron-down", 16, pi.sub, Modifier.rotate(angle))
            }
            AnimatedVisibility(isOpen, enter = fadeIn(tween(200, easing = ease)) +
                slideInVertically(tween(200, easing = ease)) { appearOffset }, exit = ExitTransition.None) {
                Column(Modifier.then(if (i == expanded.lastOrNull()) Modifier.bringIntoViewRequester(revealTool) else Modifier)
                    .padding(start = 35.dp, top = 5.dp, bottom = if (file == null) 12.dp else 6.dp)) {
                    SelectionContainer {
                        ChatEvidenceBlock(detail.ifBlank { if (error) "Tool failed" else "No output" }, size = 12.5)
                    }
                    if (file != null) {
                        Spacer(Modifier.height(12.dp))
                        Item("file-diff", "View patch", end = "chevron-right") {
                            review(file.optString("path"))
                        }
                    }
                }
            }
        }
    }
}

private fun toolLabel(name: String, title: String): Pair<String, String?> {
    val prefix = listOf("Created ", "Edited ", "Ran ").firstOrNull(title::startsWith)
    if (prefix != null && title.length > prefix.length) return prefix to title.removePrefix(prefix)
    if (title == name || title.startsWith("Read ")) return title to null
    // The companion also sends raw file paths and shell commands as titles.
    return when (name.lowercase()) {
        "read" -> "Read " to title.substringAfterLast('/')
        "edit" -> "Edited " to title.substringAfterLast('/')
        "write" -> "Wrote " to title.substringAfterLast('/')
        "bash", "shell" -> "Ran " to title
        else -> title to null
    }
}

@Composable
private fun ToolLabel(prefix: String, code: String?, modifier: Modifier, color: Color) {
    val text = buildAnnotatedString {
        append(prefix)
        if (code != null) withStyle(SpanStyle(fontFamily = jet, fontSize = 13.5.sp, letterSpacing = (-.035).em)) {
            append(code)
        }
    }
    BasicText(
        text, modifier, TextStyle(
            color = color, fontFamily = inter, fontSize = 15.sp, letterSpacing = (-.288 / 15).em,
            lineHeight = 1.52.em, platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        )
    )
}

@Composable
private fun ChatOverview(ui: RemoteUi, files: List<JSONObject>, usage: JSONObject?) {
    val used = usage?.optDouble("used") ?: Double.NaN
    val window = usage?.optDouble("window") ?: Double.NaN
    val percent = if (used.isFinite() && window.isFinite() && used >= 0 && window > 0) {
        (100 * used / window).coerceIn(0.0, 100.0).roundToInt()
    } else null
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (files.isNotEmpty()) Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(shape).border(1.dp, pi.line, shape)
                .press("Review changes") { ui.route("review") }.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Glyph("files", 18)
            Label(changedFilesText(files.size), Modifier.weight(1f), size = 14.0, weight = 540, maxLines = 1)
            DiffStat(files)
            Glyph("chevron-right", 15)
        } else Spacer(Modifier.weight(1f))
        val ring = pi.line
        val green = pi.green
        val prefix = if (usage?.optBoolean("estimated") == true) "≈" else ""
        Row(
            Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(CircleShape)
                .press(if (percent == null) "Context and usage" else "Context and usage, $prefix$percent%") {
                    ui.route("context")
                }.padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (percent == null) Glyph("chart-pie", 19, pi.sub) else {
                Canvas(Modifier.size(19.dp).padding(1.5.dp)) {
                    val stroke = Stroke(2.5.dp.toPx())
                    drawCircle(ring, style = stroke)
                    drawArc(green, -90f, 3.6f * percent, useCenter = false, style = stroke)
                }
                Label("$prefix$percent%", size = 13.0, weight = 530, mono = true, tracking = -.05)
            }
        }
    }
}

@Composable
private fun DiffStat(files: List<JSONObject>) {
    var plus = 0
    var minus = 0
    files.forEach { file ->
        file.optJSONArray("lines")?.let { lines ->
            repeat(lines.length()) { i ->
                when (lines.optString(i).firstOrNull()) {
                    '+' -> plus++
                    '-' -> minus++
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Label("+$plus", size = 13.5, weight = 520, mono = true, color = pi.green, tracking = -.035)
        if (minus > 0) Label("−$minus", size = 13.5, weight = 520, mono = true, color = pi.validation, tracking = -.035)
    }
}

@Composable
internal fun RunWave() {
    PulseBars(Modifier.size(25.dp, 26.dp), pi.green, runBars, runOffsets, 850)
}

private val runBars = floatArrayOf(17f, 21f, 19f, 14f)
private val runOffsets = intArrayOf(0, 450, 800, 200)
private val pulseEase = CubicBezierEasing(.42f, 0f, .58f, 1f)

@Composable
internal fun PulseBars(modifier: Modifier, color: Color, heights: FloatArray, offsets: IntArray,
                       duration: Int, active: Boolean = true, amplitude: Float = 1f) {
    val reduced = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    val phase = if (active && !reduced) rememberInfiniteTransition(label = "Activity").animateFloat(
        0f, 2f, infiniteRepeatable(tween(duration * 2, easing = LinearEasing)), label = "Pulse"
    ) else null
    Canvas(modifier) {
        val step = minOf(6.dp.toPx(), size.width / heights.size)
        val left = (size.width - step * (heights.size - 1) - 3.dp.toPx()) / 2
        heights.forEachIndexed { index, height ->
            val scale = if (phase == null) 1f else {
                val t = (phase.value + offsets[index].toFloat() / duration) % 2f
                .3f + .7f * pulseEase.transform(minOf(t, 2f - t)) * amplitude
            }
            val barHeight = height.dp.toPx() * scale
            drawRoundRect(color, Offset(left + step * index, (size.height - barHeight) / 2),
                Size(3.dp.toPx(), barHeight), CornerRadius(2.dp.toPx()))
        }
    }
}

@Composable
internal fun lastContactAge(since: Long): String {
    val age by produceState("", since) {
        while (since > 0) {
            val now = System.currentTimeMillis()
            value = if (now - since < 60_000) "just now" else
                DateUtils.getRelativeTimeSpanString(since, now, 60_000, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
            delay(30_000)
        }
    }
    return age
}

@Composable
internal fun RunElapsed(started: Long, colorIsMuted: Boolean = false, prefix: String = "") {
    if (started <= 0) return
    var seconds by remember(started) { mutableLongStateOf(0L) }
    LaunchedEffect(started) {
        while (true) {
            seconds = ((System.currentTimeMillis() - started) / 1_000L).coerceAtLeast(0L)
            delay(1_000L)
        }
    }
    val elapsed = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    Label(prefix + elapsed, mono = colorIsMuted, size = if (colorIsMuted) 13.0 else 15.0,
        color = if (colorIsMuted) pi.sub else pi.ink, tracking = 0.0)
}

internal fun chatImages(message: JSONObject): List<String> =
    message.optJSONArray("images")?.let { images ->
        List(images.length()) { images.opt(it) as? String }.filterNotNull().filter(String::isNotBlank)
    }.orEmpty()

internal fun appendChatDraft(draft: String, text: String): String =
    listOf(draft, text).filter(String::isNotEmpty).joinToString("\n")

internal fun changedFilesText(count: Int): String = "$count ${if (count == 1) "file" else "files"} changed"
internal fun JSONObject.runActivity(): String = chatText("activity").ifBlank { "Working" }

private val testCommand = Regex("""\b(test|tests|[a-z]+Test|pytest|vitest|jest)\b""")
private val testCounts = Regex("""\b(passed|failed|skipped|running|tests?|failures?)\b""", RegexOption.IGNORE_CASE)

internal fun JSONObject.chatTestStatus(): String {
    chatText("testStatus").takeIf(String::isNotBlank)?.let { return it }
    val evidence = optJSONArray("tools").objects().lastOrNull {
        when (it.chatText("name")) {
            "test" -> true
            "bash", "shell" -> testCommand.containsMatchIn(it.chatText("title"))
            else -> false
        }
    }
    return evidence?.chatText("detail")?.lineSequence()?.map(String::trim)
        ?.lastOrNull { line -> line.any(Char::isDigit) && testCounts.containsMatchIn(line) }
        ?: "No test output yet"
}
