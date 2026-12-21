package dev.piremote

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.json.JSONObject

private data class TreeEntry(
    val id: String, val parent: String?, val user: Boolean, val text: String, val imageCount: Int
) {
    val excerpt: String get() = if (imageCount == 0) text else
        "$imageCount screenshot${if (imageCount == 1) "" else "s"}" +
            if (text.isEmpty()) "" else " · $text"
}

private data class TreeRow(
    val entry: TreeEntry?, val rails: List<Boolean>, val joins: Boolean, val main: Boolean,
    val root: Boolean, val leaf: Boolean, val current: Boolean
)

private class SessionTree(result: JSONObject) {
    val tip = result.optString("tip").takeUnless { result.isNull("tip") || it.isEmpty() }
    val entries = result.optJSONArray("nodes").objects().mapNotNull { node ->
        val id = node.optString("id")
        val role = node.optString("role")
        if (id.isEmpty() || (role != "user" && role != "assistant")) null else
            TreeEntry(id, if (node.isNull("parent")) null else node.optString("parent"),
                role == "user", node.optString("text"), node.optJSONArray("images")?.length() ?: 0)
    }.associateBy { it.id }

    val rows: List<TreeRow> = buildList {
        if (entries.isEmpty()) return@buildList
        val path = mutableSetOf<String>()
        var cursor = tip
        while (cursor != null && path.add(cursor)) cursor = entries[cursor]?.parent
        val children = entries.values.groupBy { it.parent?.takeIf(entries::containsKey) }
        val showStart = tip == null || children[null].orEmpty().size > 1
        data class Frame(val parent: String?, val rails: List<Boolean>, val main: Boolean, val joins: Boolean)
        val stack = ArrayDeque<Frame>()
        val seen = mutableSetOf<String>()
        stack.add(Frame(null, emptyList(), true, false))
        while (stack.isNotEmpty()) {
            val (id, rails, main, joins) = stack.removeLast()
            if (id != null && !seen.add(id)) continue
            val entry = entries[id]
            val group = children[id].orEmpty()
            val current = id != null && tip == id
            val root = id == null || (!showStart && entry?.parent == null)
            if (id != null || showStart)
                add(TreeRow(entry, rails, joins, main, root, group.isEmpty(), current))
            val ordered = group.filterNot { it.id in path }.asReversed() + group.filter { it.id in path }
            for (i in ordered.indices.reversed()) {
                val child = ordered[i]
                val trunk = main && !current
                if (i == ordered.lastIndex) stack.add(Frame(child.id, rails, trunk, false))
                else stack.add(Frame(child.id, rails + trunk, false, true))
            }
        }
    }
}

@Composable
fun Tree(ui: RemoteUi, titleMotion: GraphicsLayerScope.() -> Unit) {
    val source = ui.id
    val messages = ui.chat.optJSONArray("messages")
    val last = messages?.optJSONObject(messages.length() - 1)?.optString("entryId")
    var tree by remember(source) { mutableStateOf<SessionTree?>(null) }
    var preview by remember(source) { mutableStateOf<String?>(null) }
    var attempt by remember(source) { mutableIntStateOf(0) }
    var request by remember(source) { mutableIntStateOf(0) }
    var timedOut by remember(source) { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(source, ui.online, messages?.length(), last, ui.chat.optString("status"), attempt) {
        if (source.isNotEmpty() && ui.online) {
            val generation = ++request
            timedOut = false
            ui.command("tree", JSONObject().put("id", source)) {
                if (generation == request) tree = SessionTree(it)
            }
            delay(5000)
            timedOut = tree == null
        }
    }
    val rows = tree?.rows.orEmpty()
    val current = rows.indexOfFirst { it.current }
    LaunchedEffect(source, current) {
        if (current >= 0) {
            val layout = snapshotFlow { list.layoutInfo }.first { it.totalItemsCount > current }
            val item = layout.visibleItemsInfo.find { it.index == current }
            if (item == null || item.offset < layout.viewportStartOffset ||
                item.offset + item.size > layout.viewportEndOffset) list.scrollToItem(current)
        }
    }
    val toChat: () -> Unit = { ui.route("chat") }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = barHeight() - 1.dp)
                .padding(start = 10.dp, end = 10.dp, bottom = minOf(5.dp, barHeight() - 49.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBtn("arrow-left", "Back to conversation", onClick = toChat)
            Column(Modifier.weight(1f).padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label("Session tree", Modifier.graphicsLayer(titleMotion).semantics { heading() }, size = 17.0, weight = 620,
                    tracking = -.036, maxLines = 1)
                Label(ui.chat.optString("title", ui.sessions.find { it.optString("id") == source }
                    ?.optString("title").orEmpty()), size = 13.0, color = pi.sub, maxLines = 1)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(pi.line))
        if (rows.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(start = 31.dp, end = 14.dp, top = 12.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                Glyph("list-tree", 36)
                when {
                    tree != null -> {
                        Label("No messages yet", size = 23.0, weight = 590, tracking = -.04)
                        Label("Send a message to start this tree.", size = 14.0, color = pi.sub, height = 1.55)
                    }
                    !ui.online -> Label("Reconnect to view the session tree.", size = 14.0, color = pi.sub)
                    timedOut -> {
                        Label("Couldn’t load the session tree.", size = 14.0, color = pi.sub)
                        Wide("Try again", "refresh-cw", secondary = true) { attempt++ }
                    }
                    else -> Label("Loading session tree…", size = 14.0, color = pi.sub)
                }
            }
        } else {
            LazyColumn(state = list, contentPadding = PaddingValues(start = 31.dp, end = 14.dp, top = 12.dp, bottom = 20.dp)) {
                items(rows, key = { it.entry?.id?.let { id -> "entry:$id" } ?: "start" }) { row ->
                    TreeLine(row) { if (row.entry == null) toChat() else preview = row.entry.id }
                }
            }
        }
    }
    val selected = tree?.entries?.get(preview)
    if (selected != null) TreePreview(ui, selected, selected.id == tree?.tip, { preview = null }, toChat)
}

@Composable
private fun TreeLine(row: TreeRow, open: () -> Unit) {
    val paper = pi.paper
    val green = pi.green
    val sub = pi.sub
    val rail = if (row.main) green else sub
    val entry = row.entry
    val title = when (entry?.user) { null -> "Start of session"; true -> "You"; false -> "Pi" }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val depth = row.rails.size
        val step = minOf(22.dp, maxWidth * .06f, (maxWidth - 100.dp).coerceAtLeast(0.dp) / maxOf(depth, 1))
        val indent = step * depth
        Box(Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .press(if (entry == null) title else "Preview ${if (entry.user) "your message" else "Pi’s reply"}", onClick = open)
            .then(if (row.current) Modifier.semantics { stateDescription = "Current" } else Modifier)) {
            if (row.current) Box(Modifier.matchParentSize().padding(start = indent + 9.dp, top = 3.dp, bottom = 3.dp)
                .background(green.copy(alpha = .08f), RoundedCornerShape(18.dp)))
            Canvas(Modifier.matchParentSize()) {
                val y = 25.dp.toPx()
                val w = 2.dp.toPx()
                val d = step.toPx()
                fun trace(x: Float, color: Color, top: Float, bottom: Float) {
                    drawLine(color, Offset(x, top), Offset(x, bottom), w)
                }
                row.rails.forEachIndexed { i, main ->
                    val x = i * d + w / 2
                    trace(x, if (main) green else sub, 0f, size.height)
                    if (row.joins && i == depth - 1 && d > 0) {
                        val radius = minOf(d, 16.dp.toPx())
                        val path = Path().apply {
                            moveTo(x, 0f)
                            lineTo(x, y - radius)
                            quadraticTo(x, y, x + radius, y)
                            lineTo(x + d, y)
                        }
                        drawPath(path, sub, style = Stroke(w))
                    }
                }
                val x = indent.toPx() + w / 2
                if (!row.root && !row.joins) trace(x, rail, 0f, y)
                if (!row.leaf) trace(x, if (row.current) sub else rail, y, size.height)
                val dot = Offset(x, y)
                drawCircle(paper, 9.dp.toPx(), dot)
                drawCircle(if (row.current) green else rail, 5.dp.toPx(), dot, style = Stroke(w))
                if (row.current) {
                    drawCircle(green, 5.dp.toPx(), dot)
                    drawCircle(green, 10.dp.toPx(), dot, style = Stroke(w))
                }
            }
            Row(
                Modifier.padding(start = indent + 23.dp, end = 12.dp, top = 13.dp, bottom = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (entry?.user == false) Glyph("pi", 16, green)
                        Label(title, size = 14.0, weight = 620)
                        if (row.current) Box(Modifier.padding(start = 3.dp)
                            .background(green, RoundedCornerShape(20.dp))
                            .padding(horizontal = 9.dp).heightIn(min = 21.dp), contentAlignment = Alignment.Center) {
                            Label("Current", size = 12.0, weight = 620, color = paper)
                        }
                    }
                    if (entry != null) Label(entry.excerpt, Modifier.padding(top = 2.dp), size = 15.0,
                        height = 1.42, maxLines = 2)
                }
                Glyph("chevron-right", 17, sub)
            }
        }
    }
}

@Composable
private fun TreePreview(ui: RemoteUi, entry: TreeEntry, current: Boolean, dismiss: () -> Unit, toChat: () -> Unit) {
    val source = ui.id
    val blocked = when {
        !ui.online -> "Reconnect to change branches."
        !ui.chat.isNull("permission") -> "Answer the permission request first."
        ui.chat.optString("status") == "running" || !ui.chat.isNull("pending") ->
            "Wait for the run to finish before branching."
        ui.state.busy -> "Wait for the current action to finish."
        ui.chat.optString("status") != "idle" -> "Open this session before branching."
        entry.user && (ui.draft.isNotEmpty() || ui.attachments.isNotEmpty()) ->
            "Send or clear your existing draft first."
        else -> null
    }
    Sheet(if (entry.user) "Your message" else "Pi’s reply", dismiss) {
        SelectionContainer(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 16.dp)
            .background(pi.soft, RoundedCornerShape(18.dp))
            .heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Label(entry.excerpt, size = 15.0, height = 1.5)
        }
        if (current && !entry.user) {
            TreeOption("messages-square", "Return to chat", "This is the current message.") {
                dismiss()
                toChat()
            }
        } else {
            TreeOption("git-branch", "Continue from here", blocked ?: if (entry.user)
                "Edit this draft on a new branch in this session." else "Start a branch after this reply in this session.",
                enabled = blocked == null) {
                ui.command("branch", JSONObject().put("id", source).put("entryId", entry.id)) { result ->
                    if (entry.user) {
                        val revised = result.optString("draft", entry.text)
                        val images = result.optJSONArray("images")
                        val restored = if (images == null) emptyList() else List(images.length()) { images.getString(it) }
                        ui.prependDraft(source, revised, restored)
                    }
                    if (ui.id == source && ui.page == "tree") {
                        dismiss()
                        toChat()
                        ui.focusDraft = true
                    }
                    ui.toast("Previous branch kept in this session")
                }
            }
        }
        if (entry.user) TreeOption("git-fork", "Fork into new session",
            when {
                !ui.online -> "Reconnect to fork this message."
                ui.state.busy -> "Wait for the current action to finish."
                else -> "Copy earlier messages and edit this one as a draft."
            }, enabled = ui.online && !ui.state.busy) { ui.fork(entry.id) }
        Label("Other branches and files stay unchanged.",
            Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 2.dp), size = 13.0, color = pi.sub, align = TextAlign.Center)
    }
}

@Composable
private fun TreeOption(icon: String, title: String, subtitle: String, enabled: Boolean = true, action: () -> Unit) {
    val control = if (enabled) Modifier.press(title, onClick = action)
        else Modifier.semantics(mergeDescendants = true) { role = Role.Button; disabled() }
    val color = if (enabled) pi.ink else pi.sub
    Row(Modifier.fillMaxWidth().then(control).padding(start = 5.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Glyph(icon, 21, color)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Label(title, size = 15.0, height = 1.4, weight = 510, color = color)
            Label(subtitle, size = 13.0, height = 1.4, color = pi.sub)
        }
    }
}
