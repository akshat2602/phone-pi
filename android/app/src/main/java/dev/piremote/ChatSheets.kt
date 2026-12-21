package dev.piremote

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable
fun ChatSheet(ui: RemoteUi, name: String, dismiss: () -> Unit) {
    when (name) {
        "host" -> HostSheet(ui, dismiss)
        "menu" -> SessionOptions(ui, dismiss)
        "models" -> ModelSheet(ui, dismiss)
        "permission" -> PermissionSheet(ui, dismiss)
        "run" -> RunSheet(ui, dismiss)
    }
}

@Composable
internal fun ProjectSheet(ui: RemoteUi, dismiss: () -> Unit) {
    Sheet("Choose a project", dismiss) {
        val directory = ui.state.snapshot?.chatText("directory").orEmpty()
        val subtitle = listOf(ui.host, directory).filter(String::isNotBlank).joinToString(" · ")
        Item("folder-git-2", ui.project, subtitle, "chevron-right",
            enabled = ui.online && !ui.state.busy && ui.project.isNotBlank()) {
            ui.command("new") { result ->
                val target = result.chatText("id")
                if (target.isBlank()) ui.toast("The PC did not return a session ID.")
                else {
                    dismiss()
                    ui.select(target)
                }
            }
        }
    }
}

@Composable
private fun SessionOptions(ui: RemoteUi, dismiss: () -> Unit) {
    var chooseProject by remember { mutableStateOf(false) }
    val count = ui.changes?.optJSONArray("files")?.length()
    val status = ui.chat.optString("status")
    LaunchedEffect(ui.id, ui.online, status) {
        if (ui.online && status in listOf("running", "idle")) {
            ui.command("changes")
        }
    }
    fun go(route: String) { dismiss(); ui.route(route) }
    if (chooseProject) {
        ProjectSheet(ui, dismiss)
    } else Sheet("Session options", dismiss) {
        val model = ui.chat.chatText("model")
        val thinking = ui.chat.chatText("thinking").replaceFirstChar { it.titlecase() }
        Item("monitor", "Remote host", ui.host) { ui.panel("host") }
        Item("sliders-horizontal", "Model and thinking", listOf(model, thinking).filter(String::isNotBlank).joinToString(" · ")) {
            ui.panel("models")
        }
        Item("list-tree", "Session tree") { go("tree") }
        Item("chart-pie", "Context & usage") { go("context") }
        Item("blocks", "Skills & commands") { go("library") }
        Item("file-diff", "Review changes", count?.let(::changedFilesText).orEmpty()) { go("review") }
        Item("square-pen", "New session") {
            if (ui.online) chooseProject = true else ui.panel("host")
        }
        if (ui.online && status == "running") Item("circle-stop", "Stop run", enabled = !ui.state.busy) {
            stopChatRun(ui, dismiss)
        }
        if (status == "idle") Item("arrow-left", "Release session", "Let the terminal claim this session",
            enabled = ui.online && !ui.state.busy && ui.chat.isNull("pending") && ui.chat.isNull("permission")) {
            ui.command("release") {
                dismiss()
                ui.select(null)
            }
        }
    }
}

@Composable
private fun ModelSheet(ui: RemoteUi, dismiss: () -> Unit) {
    var result by remember(ui.id) { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(ui.id, ui.online) {
        if (ui.online) ui.command("models") { result = it }
    }
    val model = ui.chat.chatText("model")
    val level = ui.chat.chatText("thinking")
    val choices = listOf("low", "medium", "high")
    val levels = result?.optJSONArray("levels")?.let { array ->
        List(array.length()) { array.optString(it) }.filter(String::isNotBlank)
    }
    val enabled = ui.online && !ui.state.busy && ui.chat.optString("status") in listOf("idle", "running") &&
        ui.chat.isNull("permission") && ui.chat.isNull("pending")
    Sheet("Model", dismiss) {
        val rows = result?.optJSONArray("models").objects()
        if (rows.isEmpty()) {
            val text = when {
                !ui.online -> "Reconnect to load models from the host."
                result == null -> "Loading models…"
                else -> "No models available."
            }
            Label(text, Modifier.padding(vertical = 12.dp), size = 14.0, color = pi.sub)
        } else {
            rows.forEach { option ->
                val id = option.chatText("id")
                val provider = option.chatText("provider")
                val name = option.chatText("name").ifBlank { id }
                val selected = if (ui.chat.chatText("modelId").isNotBlank())
                    id == ui.chat.chatText("modelId") && provider == ui.chat.chatText("provider")
                else model.isNotBlank() && model in listOf(id, name, "$provider/$id")
                if (id.isNotBlank() && provider.isNotBlank()) {
                    val duplicate = rows.count { it.chatText("name") == name } > 1
                    Item("zap", name, if (duplicate) provider else "", if (selected) "check" else null, enabled) {
                        ui.command("model", JSONObject().put("modelId", id).put("provider", provider)) {
                            dismiss()
                            ui.toast("$name selected")
                        }
                    }
                }
            }
        }
        Label("Thinking level", Modifier.padding(top = 22.dp, bottom = 10.dp), size = 13.0, weight = 560, color = pi.sub)
        val shape = RoundedCornerShape(22.dp)
        Row(
            Modifier.fillMaxWidth().background(pi.soft, shape).selectableGroup().padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (choice in choices) {
                val selected = level.equals(choice, ignoreCase = true)
                Box(
                    Modifier.weight(1f).heightIn(min = 42.dp).clip(shape)
                        .background(if (selected) pi.selected else pi.soft)
                        .selectable(
                            selected = selected, enabled = enabled && (levels == null || choice in levels), role = Role.RadioButton,
                            onClick = { if (!selected) ui.command("thinking", JSONObject().put("level", choice)) }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Label(choice.replaceFirstChar { it.titlecase() }, size = 14.0, weight = 550,
                        color = if (selected) pi.ink else pi.sub)
                }
            }
        }
        if (!ui.chat.isNull("pending") || !ui.chat.isNull("permission")) {
            Label("Wait for the pending message or permission request to finish.", Modifier.padding(top = 10.dp),
                size = 13.0, color = pi.sub)
        } else if (levels != null && choices.none(levels::contains)) {
            Label("This model doesn’t support adjustable thinking.", Modifier.padding(top = 10.dp),
                size = 13.0, color = pi.sub)
        }
    }
}

@Composable
private fun PermissionSheet(ui: RemoteUi, dismiss: () -> Unit) {
    val permission = ui.chat.optJSONObject("permission")
    val request = permission?.chatText("id").orEmpty()
    val command = permission?.chatText("message").orEmpty()
    val title = permission?.chatText("title").orEmpty()
    val branch = permission?.chatText("branch").orEmpty()
    val host = listOf(ui.host, ui.chat.optString("repo", ui.project)).filter(String::isNotBlank).joinToString(" · ")
    fun respond(allow: Boolean) {
        val latest = ui.chat.optJSONObject("permission")
        if (ui.online && request.isNotBlank() && latest?.chatText("id") == request &&
            (!allow || (command.isNotBlank() && latest.chatText("message") == command))
        ) {
            ui.command("permission", JSONObject().put("request", request).put("allow", allow)) {
                val current = ui.chat.optJSONObject("permission")?.chatText("id").orEmpty()
                if (current.isEmpty() || current == request) dismiss()
            }
        }
    }
    Sheet("Allow this command?", dismiss) {
        if (request.isBlank()) {
            Label("This permission request is no longer available.", color = pi.sub, size = 14.0)
            return@Sheet
        }
        Box(
            Modifier.padding(bottom = 18.dp).size(64.dp).background(pi.soft, RoundedCornerShape(21.dp)),
            contentAlignment = Alignment.Center
        ) { Glyph("shield-check", 32, pi.green) }
        Label(
            title.takeUnless { it.isBlank() || it == "Allow this command?" }
                ?: "A Pi extension is asking for permission on this host.",
            size = 14.0, color = pi.sub, height = 1.55
        )
        Column(
            Modifier.fillMaxWidth().padding(vertical = 16.dp)
                .background(pi.soft, RoundedCornerShape(18.dp)).padding(16.dp)
        ) {
            if (host.isNotBlank()) PermissionMeta("monitor", host)
            SelectionContainer {
                Label(command.ifBlank { "The host did not provide an exact action." },
                    Modifier.padding(start = 13.dp, end = 13.dp, top = 18.dp, bottom = 25.dp),
                    size = 13.5, mono = true, tracking = -.035, height = 1.6)
            }
            if (branch.isNotBlank()) PermissionMeta("git-branch", branch)
        }
        Label(
            when {
                !ui.online -> "Reconnect to respond. No permission has been granted."
                command.removePrefix("$ ").matches(Regex("""git push \w[\w./-]* \w[\w./-]*""")) ->
                    "This sends local commits to the shared remote. Your choice applies to this command only."
                else -> "This runs on your computer with your account’s access. Your choice applies to this command only."
            },
            size = 14.0, color = pi.sub, height = 1.55
        )
        // A command can be waiting for this answer before it acknowledges the prompt.
        val enabled = ui.online && request.isNotBlank()
        Row(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Wide("Deny", modifier = Modifier.weight(1f), enabled = enabled, secondary = true) { respond(false) }
            Wide("Allow once", modifier = Modifier.weight(1.12f), enabled = enabled && command.isNotBlank()) { respond(true) }
        }
    }
}

@Composable
private fun PermissionMeta(icon: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, 16, pi.sub)
        Label(text, size = 13.0, color = pi.sub, tracking = -.288 / 13, height = 1.5)
    }
}

@Composable
internal fun RunSheet(ui: RemoteUi, dismiss: () -> Unit, expanded: Boolean = false, toggle: (() -> Unit)? = null) {
    val chat = ui.chat
    val running = ui.online && chat.optString("status") == "running"
    val started = chat.optLong("started")
    val tools = chat.optJSONArray("tools").objects()
    val lastShell = tools.lastOrNull { it.optString("name") in listOf("bash", "shell") }
    Sheet("Run details", dismiss) {
        Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (running) RunWave() else Glyph("activity", 21, pi.sub)
            Spacer(Modifier.width(10.dp))
            Label(if (!ui.online) "Host offline" else if (running) chat.runActivity() else "Run finished")
            if (running && started > 0L) RunElapsed(started, prefix = " · ")
        }
        chat.chatText("runDetail").ifBlank { lastShell?.chatText("detail").orEmpty() }
            .takeIf(String::isNotBlank)?.let { details ->
            ChatEvidenceBlock(details, maxLines = 8)
            Spacer(Modifier.height(12.dp))
        }
        if (tools.isNotEmpty() && toggle != null) {
            Item("list-collapse", if (expanded) "Collapse tool output" else "Expand all tool output", onClick = toggle)
        }
        Item("chart-pie", "Context & usage") { dismiss(); ui.route("context") }
        if (running) Item("circle-stop", "Stop run", enabled = !ui.state.busy) { stopChatRun(ui, dismiss) }
    }
}

private fun stopChatRun(ui: RemoteUi, dismiss: () -> Unit) {
    if (!ui.online || ui.chat.optString("status") != "running") return
    val session = ui.id
    ui.command("stop") { result ->
        result.optJSONObject("pending")?.let { pending ->
            ui.prependDraft(session, pending.chatText("text"), chatImages(pending))
        }
        dismiss()
        ui.toast("Run stopped")
    }
}

@Composable
internal fun MessageActionSheet(ui: RemoteUi, message: JSONObject, dismiss: () -> Unit) {
    val text = message.chatText("text")
    val entry = message.chatText("entryId")
    val images = chatImages(message)
    val context = LocalContext.current
    var selectCopy by remember { mutableStateOf(false) }
    if (selectCopy) {
        Sheet("Select text to copy", dismiss) {
            SelectionContainer { ChatEvidenceBlock(text) }
        }
        return
    }
    Sheet("Message actions", dismiss) {
        // The reference collapses the header and tile margins to 16 dp; Sheet already supplies 10.
        Label(
            text.ifBlank { "Image attachment" },
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 16.dp).heightIn(max = 150.dp)
                .background(pi.soft, RoundedCornerShape(18.dp))
                .verticalScroll(rememberScrollState()).padding(16.dp),
            size = 15.0, height = 1.5
        )
        if (message.optString("role") == "user") {
            Item("git-fork", "Fork & revise", "Edit this prompt in a new session",
                enabled = ui.online && !ui.state.busy && entry.isNotBlank()) {
                dismiss()
                ui.fork(entry)
            }
        }
        Item("pencil", "Reuse in composer", enabled = text.isNotBlank() || images.isNotEmpty()) {
            ui.editFor(ui.id, appendChatDraft(ui.draft, text), (ui.attachments + images).distinct())
            dismiss()
            ui.focusDraft = true
        }
        Item("message-square-quote", "Quote in reply", enabled = text.isNotBlank()) {
            ui.edit(appendChatDraft(ui.draft, text.lineSequence().joinToString("\n") { "> $it" } + "\n"))
            dismiss()
            ui.focusDraft = true
        }
        Item("copy", "Copy message", enabled = text.isNotBlank()) {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            if (clipboard != null && runCatching { clipboard.setPrimaryClip(ClipData.newPlainText("Message", text)) }.isSuccess) {
                dismiss()
                ui.toast("Copied")
            } else selectCopy = true
        }
    }
}

@Composable
internal fun ProposalSheet(ui: RemoteUi, proposal: JSONObject, dismiss: () -> Unit) {
    val request = proposal.chatText("id")
    val prompt = proposal.chatText("prompt")
    val source = ui.id
    Sheet("Start a separate session?", dismiss) { close ->
        Label("Pi Remote will send this prompt to a new session on ${ui.host}:", size = 14.0, color = pi.sub)
        Spacer(Modifier.height(12.dp))
        SelectionContainer { ChatEvidenceBlock(prompt) }
        Row(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Wide("Cancel", modifier = Modifier.weight(1f), secondary = true, onClick = close)
            Wide("Start session", modifier = Modifier.weight(1f), enabled =
                ui.online && !ui.state.busy && ui.chat.optString("status") == "idle" &&
                    request.isNotBlank() && prompt.isNotBlank()) {
                val latest = ui.chat.optJSONObject("proposal")
                if (ui.online && ui.id == source && latest?.chatText("id") == request &&
                    latest.chatText("kind") == "session" && latest.chatText("prompt") == prompt
                ) {
                    ui.command("launch", JSONObject().put("request", request)) { result ->
                        dismiss()
                        if (ui.id == source) result.chatText("id").takeIf(String::isNotBlank)?.let(ui::select)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatEvidenceBlock(text: String, size: Double = 13.5, maxLines: Int = Int.MAX_VALUE) {
    Label(
        text, Modifier.fillMaxWidth().background(pi.soft, RoundedCornerShape(14.dp)).padding(13.dp),
        size = size, mono = true, tracking = -.035, height = 1.6, maxLines = maxLines
    )
}

internal fun JSONObject.chatText(key: String): String = (opt(key) as? String).orEmpty()
