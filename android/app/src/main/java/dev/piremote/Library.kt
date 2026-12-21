package dev.piremote

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject

private val categories = linkedMapOf(
    "Skills" to "Select a skill to add it to your prompt. Pi loads its instructions when you send.",
    "Templates" to "Start with a reusable prompt. You can edit the expanded text before sending.",
    "Extensions" to "These extensions run on the host. Open one to see its controls.",
    "Commands" to "These commands open controls for the current session.",
)

private val JSONObject.resourceLabel: String
    get() = (if (optString("group") == "Skills") "/skill:" else "/") + optString("name")

private val JSONObject.resourceIcon: String
    get() = when (optString("name")) {
        "accessibility" -> "scan-eye"
        "test-first" -> "file-code-2"
        "design-review", "compact" -> "layers"
        "review" -> "file-diff"
        "handoff" -> "notebook-pen"
        "shell-guard" -> "shield-check"
        "test-status" -> "activity"
        "tree" -> "list-tree"
        "session" -> "chart-pie"
        "model" -> "sliders-horizontal"
        else -> when (optString("group")) {
            "Skills" -> "layers"
            "Templates" -> "notebook-pen"
            "Extensions" -> "puzzle"
            else -> "slash"
        }
    }

@Composable
fun Library(ui: RemoteUi) {
    var group by rememberSaveable(ui.id) { mutableStateOf("Skills") }
    var resources by remember(ui.id) { mutableStateOf<List<JSONObject>?>(null) }
    var preview by remember(ui.id) { mutableStateOf<JSONObject?>(null) }
    fun load() {
        ui.command("resources") { resources = it.optJSONArray("resources").objects() }
    }
    LaunchedEffect(ui.id, ui.online) {
        if (ui.online) load()
    }
    val entries = resources.orEmpty().filter { it.optString("group") == group }
    val entry = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().pageMotion(entry)) {
        Bar({ ui.route("chat") }, "Skills & commands")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp)) {
            item {
                LibraryMeta("folder-git-2", "${ui.host} / ${ui.project}")
                Label("Available to Pi", Modifier.padding(top = 12.dp, bottom = 20.dp).semantics { heading() },
                    30.0, 630, tracking = -.05, height = 1.2)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    categories.keys.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            for (name in row) {
                                val chosen = group == name
                                val shape = RoundedCornerShape(16.dp)
                                Box(Modifier.weight(1f).heightIn(min = 48.dp)
                                    .semantics { selected = chosen }.press(name) {
                                        group = name
                                        scope.launch {
                                            entry.snapTo(0f)
                                            entry.animateTo(1f, tween(260, easing = ease))
                                        }
                                    }
                                    .then(if (chosen) Modifier.background(pi.selected, shape)
                                        else Modifier.border(1.dp, pi.line, shape)), Alignment.Center) {
                                    Label(name, size = 14.0, weight = 520, tracking = -.288 / 14)
                                }
                            }
                        }
                    }
                }
                Label(categories.getValue(group), Modifier.padding(top = 18.dp, bottom = 9.dp),
                    14.0, color = pi.sub, tracking = -.288 / 14, height = 1.55)
            }
            if (entries.isEmpty()) item {
                when {
                    resources != null -> Label("No ${group.lowercase()} available.", Modifier.padding(vertical = 19.dp),
                        15.0, color = pi.sub)
                    !ui.online -> Label("Reconnect to load resources.", size = 14.0, color = pi.sub)
                    else -> Item("refresh-cw", "Refresh resources", onClick = ::load)
                }
            }
            items(entries) { entry ->
                Row(Modifier.fillMaxWidth().press(entry.resourceLabel) {
                    if (group != "Commands") preview = entry
                    else when (entry.optString("name")) {
                        "tree" -> ui.route("tree")
                        "session", "compact" -> ui.route("context")
                        "model" -> { ui.route("chat"); ui.panel("models") }
                    }
                }.padding(top = 18.5.dp, bottom = 19.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Glyph(entry.resourceIcon, 21, pi.green)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Label(entry.resourceLabel, size = 14.0, weight = 510, mono = true, tracking = -.045,
                            height = 18.0 / 14)
                        val description = entry.optString("description")
                        if (description.isNotBlank()) Label(description, Modifier.padding(end = 5.dp),
                            size = 13.0, color = pi.sub, tracking = -.013, height = 1.45)
                    }
                    Glyph("chevron-right", 16)
                }
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(pi.line))
            }
            item {
                Spacer(Modifier.height(20.dp))
                LibraryMeta("info", "Type / in the composer to search everything.")
            }
        }
    }
    preview?.let { ResourcePreview(ui, it) { preview = null } }
}

@Composable
fun ResourcePreview(ui: RemoteUi, entry: JSONObject, dismiss: () -> Unit) {
    var example by remember(entry) { mutableStateOf(false) }
    if (example) {
        GuardExample(ui, dismiss)
        return
    }
    Sheet(entry.resourceLabel, dismiss) {
        Box(Modifier.size(64.dp).background(pi.soft, RoundedCornerShape(21.dp)), Alignment.Center) {
            Glyph(entry.resourceIcon, 32, pi.green)
        }
        Label(entry.optString("description"), Modifier.padding(top = 18.dp))
        val tile = Modifier.padding(vertical = 16.dp).fillMaxWidth()
            .background(pi.soft, RoundedCornerShape(18.dp)).padding(16.dp)
        when (entry.optString("control")) {
            "guard" -> {
                Column(tile) {
                    Label("Confirmation required", size = 15.0, height = 1.5)
                    Label("bash · powershell · write · edit · …",
                        Modifier.padding(start = 13.dp, end = 13.dp, top = 18.dp, bottom = 6.dp),
                        size = 13.5, mono = true, tracking = -.035, height = 1.6)
                    Label("read, grep, find and ls are limited to the project and need no confirmation. phone_control is also exempt.",
                        size = 13.0, color = pi.sub, height = 1.45)
                }
                val pending = ui.chat.optJSONObject("permission") != null
                Wide(if (pending) "Review permission request" else "Preview permission request") {
                    if (ui.chat.optJSONObject("permission") == null) example = true
                    else {
                        dismiss()
                        ui.route("chat")
                        ui.panel("permission")
                    }
                }
            }
            "tests" -> {
                Row(tile, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph("activity", 20)
                    Label(ui.chat.chatTestStatus(), size = 15.0, height = 1.5)
                }
                Wide(if (ui.showTests) "Hide test widget" else "Show test widget") {
                    ui.showTests = !ui.showTests
                    dismiss()
                    ui.route("chat")
                    ui.focusDraft = false
                }
            }
            else -> {
                val path = entry.optString("path").ifBlank { entry.resourceLabel }
                Label(path, tile, size = 15.0, mono = true, height = 1.5, tracking = -.035)
                val text = entry.optString("text").takeIf { entry.optString("group") == "Templates" }.orEmpty()
                Wide(if (text.isNotBlank()) "Insert template" else "Add to prompt", "plus") {
                    val draft = ui.draft
                    // Pi only interprets slash invocations at the start of a prompt.
                    ui.edit(if (text.isBlank()) "${entry.resourceLabel} $draft"
                        else draft + (if (draft.lastOrNull()?.isWhitespace() == false) " " else "") + text + " ")
                    dismiss()
                    ui.route("chat")
                    ui.focusDraft = true
                }
            }
        }
    }
}

@Composable
private fun GuardExample(ui: RemoteUi, dismiss: () -> Unit) {
    Sheet("Allow this command?", dismiss) {
        Box(Modifier.padding(bottom = 18.dp).size(64.dp).background(pi.soft, RoundedCornerShape(21.dp)), Alignment.Center) {
            Glyph("shield-check", 32, pi.green)
        }
        Label("Preview only · This is an example, not a permission request.", size = 14.0, color = pi.sub, height = 1.55)
        Column(Modifier.padding(vertical = 16.dp).fillMaxWidth().background(pi.soft, RoundedCornerShape(18.dp)).padding(16.dp)) {
            LibraryMeta("monitor", "${ui.host} · ${ui.project}")
            Label("$ git push origin beta", Modifier.padding(horizontal = 13.dp, vertical = 18.dp),
                size = 13.5, mono = true, tracking = -.035, height = 1.6)
            LibraryMeta("git-branch", "beta → origin/beta")
        }
        Label("Nothing will run and no permission can be granted here.", size = 14.0, color = pi.sub, height = 1.55)
        Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Wide("Deny", modifier = Modifier.weight(1f), enabled = false, secondary = true, onClick = dismiss)
            Wide("Allow once", modifier = Modifier.weight(1.12f), enabled = false, onClick = dismiss)
        }
    }
}

@Composable
private fun LibraryMeta(icon: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, if (icon == "info") 15 else 16, pi.sub)
        Label(text, size = 13.0, color = pi.sub, tracking = -.014)
    }
}
