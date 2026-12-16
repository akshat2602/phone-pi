package dev.remotepi

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screens(state: UiState, dispatch: (Action) -> Unit) {
    val session = state.current.takeIf { state.paired }
    val dark = isSystemInDarkTheme()
    val colors = remember(dark) { if (dark) darkColorScheme() else lightColorScheme() }
    var rename by remember(session?.id, session?.piId, state.epoch) { mutableStateOf(false) }
    var confirmQuit by remember(session?.id, session?.piId, state.epoch, session?.busy) { mutableStateOf(false) }
    var showDetails by remember(session?.id, session?.piId, state.epoch) { mutableStateOf(false) }
    var showModels by remember(session?.id, session?.piId, state.epoch) { mutableStateOf(false) }
    val canManage = session?.live == true && state.connected && state.control && state.ready && !state.dialogOpen
    var showForget by remember { mutableStateOf(false) }
    BackHandler(enabled = session != null) { dispatch(Action.Back) }

    MaterialTheme(colorScheme = colors) {
        Scaffold(topBar = {
            TopAppBar(
                title = {
                    val title = session?.displayName() ?: "Remote Pi"
                    val project = session?.projectName().orEmpty()
                    val details = if (session?.live == true && state.ready && state.connected) {
                        Modifier.clickable(onClickLabel = "Session details") {
                            showDetails = true
                            dispatch(Action.Details)
                        }
                    } else Modifier
                    Column(details) {
                        Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (project.isNotEmpty() && project != title) {
                            Text(project, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                navigationIcon = {
                    if (session != null) {
                        IconButton(onClick = { dispatch(Action.Back) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to sessions")
                        }
                    }
                },
                actions = {
                    if (canManage) {
                        if (session?.busy == false) {
                            if (state.options != null) {
                                TextButton(onClick = { showModels = true }) { Text("Model") }
                            }
                            TextButton(onClick = { dispatch(Action.ForkPoints) }) { Text("Tree") }
                        }
                        TextButton(onClick = { rename = true }) { Text("Rename") }
                    }
                    if (state.paired && session == null) {
                        TextButton(onClick = { showForget = true }) { Text("Forget PC") }
                    }
                },
            )
        }) { insets ->
            Box(
                modifier = Modifier.padding(insets).consumeWindowInsets(insets).imePadding().fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    if (!state.paired) {
                        PairingScreen(state.pendingFingerprint, state.error) { dispatch(Action.Pair(it)) }
                    } else {
                        ConnectionStatus(state.connected) { dispatch(Action.Retry) }
                        state.error?.takeIf { it.isNotBlank() }?.let { ErrorText(it) }
                        state.dialog?.let { question ->
                            if (!question.remote) ErrorText("Use the PC for this ${question.kind} dialog.")
                            else if (!state.control) Text("Pending question: ${question.title}")
                        }
                        if (session == null) {
                            SessionList(state.sessions, state.connected, dispatch)
                        } else {
                            key(session.id) {
                                Transcript(
                                    state = state,
                                    session = session,
                                    draft = state.draft?.takeIf { it.first == session.id }?.second.orEmpty(),
                                    onDraftChange = { dispatch(Action.Edit(it)) },
                                    dispatch = dispatch,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (showDetails && session != null && state.ready && state.connected && !state.dialogOpen) {
            val dismiss = { showDetails = false }
            val context = LocalContext.current
            val reply = state.messages.lastOrNull { it.role == "assistant" && it.text.isNotBlank() }?.text
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Session details") },
                text = {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { Text(session.cwd) }
                        item { Text("Pi ID: ${session.piId}") }
                        if (reply != null) item {
                            TextButton(onClick = {
                                val copied = reply.length <= 100_000 && runCatching {
                                    val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                                    clipboard.setPrimaryClip(replyClip(reply))
                                }.isSuccess
                                val message = if (copied) "Reply copied." else "Cannot copy this reply."
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            }) { Text("Copy last reply to clipboard") }
                        }
                        if (state.details.isEmpty()) item { Text(state.error ?: "Waiting for Pi…") }
                        items(state.details) { detail -> Text("${detail.role}: ${detail.text}") }
                        item { Text("Change these settings on the PC.") }
                        if (canManage && !session.busy) {
                            item {
                                TextButton(onClick = { dismiss(); dispatch(Action.Clone) }) { Text("Clone session") }
                            }
                            item {
                                TextButton(onClick = { dismiss(); dispatch(Action.Reload) }) { Text("Reload Pi resources") }
                            }
                            item {
                                TextButton(onClick = { dismiss(); confirmQuit = true }) { Text("Quit session") }
                            }
                            item {
                                Text("Pi uses the model to summarize older messages. This can cost money.")
                                TextButton(onClick = { dismiss(); dispatch(Action.Compact) }) { Text("Compact session") }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = dismiss) { Text("Close") } },
            )
        }
        if (confirmQuit && canManage && session?.busy == false) {
            AlertDialog(
                onDismissRequest = { confirmQuit = false },
                title = { Text("Quit this session?") },
                text = { Text("Pi will exit on the PC. Saved history stays on the PC.") },
                confirmButton = {
                    TextButton(onClick = { confirmQuit = false; dispatch(Action.Quit) }) { Text("Quit") }
                },
                dismissButton = { TextButton(onClick = { confirmQuit = false }) { Text("Cancel") } },
            )
        }
        val question = state.dialog
        if (question?.remote == true && state.connected && state.control && state.ready) {
            val editor = question.kind == "editor"
            var input by remember(question.id, state.epoch) { mutableStateOf(if (editor) question.message else "") }
            fun answer(value: String?) = dispatch(Action.Answer(question.id, state.epoch, value))
            AlertDialog(
                onDismissRequest = { answer(null) },
                title = { Text(question.title) },
                text = {
                    LazyColumn {
                        if (!editor && question.message.isNotEmpty()) item { Text(question.message) }
                        if (question.deadline > 0) item {
                            val time = java.text.DateFormat.getTimeInstance().format(java.util.Date(question.deadline))
                            Text("Answer before $time")
                        }
                        if (question.kind == "select") items(question.choices) { choice ->
                            TextButton(onClick = { answer(choice) }) { Text(choice) }
                        }
                        if (editor || question.kind == "input") item {
                            OutlinedTextField(value = input, onValueChange = { input = it }, singleLine = !editor, maxLines = if (editor) 8 else 1,
                                label = { Text("Answer") })
                        }
                    }
                },
                confirmButton = {
                    if (question.kind == "confirm") TextButton(onClick = { answer("yes") }) { Text("Yes") }
                    if (editor || question.kind == "input") TextButton(onClick = { answer(input) }) { Text("Submit") }
                },
                dismissButton = {
                    if (question.kind == "confirm") TextButton(onClick = { answer("no") }) { Text("No") }
                    else TextButton(onClick = { answer(null) }) { Text("Cancel") }
                },
            )
        }
        val options = state.options
        if (showModels && canManage && session?.busy == false && options != null) {
            val dismiss = { showModels = false }
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Model and thinking") },
                text = {
                    LazyColumn(Modifier.fillMaxWidth()) {
                        item { Text("Thinking: ${options.thinking}") }
                        items(options.levels) { level ->
                            TextButton(enabled = level != options.thinking, onClick = { dispatch(Action.Thinking(level)) }) {
                                Text(level)
                            }
                        }
                        item { Text("Model: ${options.model}") }
                        items(options.models) { model ->
                            TextButton(enabled = model != options.model, onClick = { dispatch(Action.Model(model)) }) {
                                Text(model)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = dismiss) { Text("Close") } },
            )
        }
        if (canManage && state.forkPoints != null) {
            val dismiss = { dispatch(Action.DismissFork) }
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Session tree") },
                text = {
                    LazyColumn(Modifier.fillMaxWidth()) {
                        item {
                            Text(if (state.forkPoints.isEmpty()) "No messages." else "Open a reply here or fork a new session.")
                        }
                        items(state.forkPoints, key = { it.entryId }) { point ->
                            Column {
                                if (point.inactive) Text("Other branch")
                                Text("${point.role}: ${point.text}")
                                Row {
                                    if (point.role == "assistant") {
                                        TextButton(onClick = { dispatch(Action.Navigate(point.entryId)) }) { Text("Open") }
                                    }
                                    if (!point.inactive) {
                                        TextButton(onClick = { dispatch(Action.Fork(point.entryId)) }) { Text("Fork here") }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
            )
        }
        if (rename && canManage && session != null) {
            var name by remember { mutableStateOf(session.name) }
            val invalid = name.codePointCount(0, name.length) > 120 || name.any { it.isISOControl() }
            AlertDialog(
                onDismissRequest = { rename = false },
                title = { Text("Rename session") },
                text = {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Session name") },
                        singleLine = true,
                        isError = invalid,
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = name.isNotBlank() && !invalid,
                        onClick = {
                            rename = false
                            dispatch(Action.Rename(name.trim()))
                        },
                    ) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { rename = false }) { Text("Cancel") } },
            )
        }
        if (state.paired && showForget) {
            AlertDialog(
                onDismissRequest = { showForget = false },
                title = { Text("Forget this PC?") },
                text = { Text("This removes the pairing from this phone. Revoke access on the PC if needed.") },
                dismissButton = { TextButton(onClick = { showForget = false }) { Text("Cancel") } },
                confirmButton = {
                    TextButton(onClick = {
                        showForget = false
                        dispatch(Action.Forget)
                    }) { Text("Forget PC", color = MaterialTheme.colorScheme.error) }
                },
            )
        }
    }
}

@Composable
private fun PairingScreen(fingerprint: String?, error: String?, onPair: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            if (fingerprint == null) "Pair with your PC" else "Connect to PC",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        if (fingerprint != null) {
            Text("For a manual PC prompt, approve only if the fingerprints match.")
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                Text(
                    text = fingerprint,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                )
            }
        } else {
            var scanError by remember { mutableStateOf(false) }
            val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
                val text = result.contents
                if (text != null && runCatching { Pc.invitation(text) }.isSuccess) {
                    onPair(text)
                } else if (result.originalIntent != null) {
                    scanError = true
                }
            }
            Text("Run remote-pi pair on your PC. Scan the QR code within two minutes.")
            Button(onClick = {
                scanError = false
                scanner.launch(ScanOptions().setCaptureActivity(PairScanner::class.java)
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setBeepEnabled(false).setBarcodeImageEnabled(false)
                    .setPrompt("Scan the code on your PC"))
            }) { Text("Scan QR code") }
            if (scanError) ErrorText("Check camera access and scan a Remote Pi code.")
        }
        error?.takeIf { it.isNotBlank() }?.let { ErrorText(it) }
    }
}

@Composable
private fun ConnectionStatus(connected: Boolean, onRetry: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (connected) "Connected to PC" else "Disconnected from PC",
                modifier = Modifier.weight(1f).padding(vertical = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelLarge,
            )
            if (!connected) TextButton(onClick = onRetry) { Text("Reconnect") }
        }
    }
}

@Composable
private fun ErrorText(error: String) {
    Text(
        text = error,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SessionList(sessions: List<Session>, connected: Boolean, dispatch: (Action) -> Unit) {
    var startPath by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val byId = remember(sessions) { sessions.associateBy { it.id } }
    val matches = remember(sessions, query) {
        val term = query.trim()
        if (term.isEmpty()) sessions else sessions.filter {
            it.displayName().contains(term, ignoreCase = true) || it.cwd.contains(term, ignoreCase = true)
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                Text("Sessions", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = connected, onClick = { startPath = "" }) { Text("New session") }
                    TextButton(enabled = connected, onClick = { dispatch(Action.Refresh) }) { Text("Refresh") }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search sessions or projects") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (matches.isEmpty()) {
            item {
                Text(
                    when {
                        sessions.isNotEmpty() -> "No matching sessions."
                        connected -> "No sessions to show."
                        else -> "Reconnect to see your sessions."
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        items(matches, key = { it.id }) { session ->
            Card(
                onClick = { dispatch(Action.Open(session)) },
                enabled = connected,
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val title = session.displayName()
                    val project = session.projectName()
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (session.cwd.isNotBlank() && session.cwd != title) {
                        Text(session.cwd, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    val labels = buildList {
                        if (project.isNotEmpty() && project != title) add(project)
                        add(when {
                            !session.live -> "Saved"
                            connected && session.busy -> "Live · Pi is busy"
                            connected -> "Live"
                            else -> "Last seen live"
                        })
                        if (session.parent.isNotBlank()) add("Child session")
                        if (session.live && connected) {
                            when (session.owner) {
                                "pc" -> add("PC control")
                                "phone" -> add("Phone control")
                            }
                        }
                    }
                    Text(labels.joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                    byId[session.parent]?.let { parent ->
                        TextButton(enabled = connected, onClick = { dispatch(Action.Open(parent)) }) {
                            Text("Parent: ${parent.displayName()}")
                        }
                    }
                    if (session.cwd.startsWith('/')) {
                        TextButton(enabled = connected, onClick = { startPath = session.cwd }) {
                            Text("New session here")
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(4.dp)) }
    }
    startPath?.let { initial ->
        StartSessionDialog(connected, initial, onDismiss = { startPath = null }) { path ->
            startPath = null
            dispatch(Action.Start(path))
        }
    }
}

private fun Session.displayName(): String = name.ifBlank { projectName().ifEmpty { "Untitled session" } }

private fun Session.projectName(): String = cwd.trimEnd('/').substringAfterLast('/').ifEmpty {
    if (cwd.startsWith('/')) "Root directory" else ""
}

@Composable
private fun StartSessionDialog(connected: Boolean, initial: String, onDismiss: () -> Unit, onStart: (String) -> Unit) {
    var path by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New session") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter the full Linux project path. Start the path with /.")
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Project path") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                )
                if (!connected) Text("Reconnect to start this session.")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(enabled = connected && path.startsWith('/'), onClick = { onStart(path) }) { Text("Start") }
        },
    )
}

@Composable
private fun Transcript(
    state: UiState,
    session: Session,
    draft: String,
    onDraftChange: (String) -> Unit,
    dispatch: (Action) -> Unit,
) {
    val canChangeControl = state.connected && session.live
    val hasControl = canChangeControl && state.control
    val canWrite = hasControl && state.ready
    val canEdit = canWrite && !session.compacting && !state.dialogOpen && state.pendingPrompt == null && !state.readingImage
    val canSubmit = canEdit && draft.isNotBlank() && (!session.busy || state.image == null)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) dispatch(Action.Attach(uri))
    }
    Column(Modifier.fillMaxSize()) {
        if (state.panels.isNotEmpty()) {
            var expanded by remember(session.piId) { mutableStateOf(false) }
            val first = state.panels.first()
            TextButton(onClick = { expanded = true }) {
                Text("Extensions (${state.panels.size}) · ${first.role}: ${first.text}", maxLines = 1,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (expanded) {
                AlertDialog(
                    onDismissRequest = { expanded = false },
                    title = { Text("Extension updates") },
                    text = {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(state.panels) { panel -> TranscriptMessage(panel.role, panel.text) }
                        }
                    },
                    confirmButton = { TextButton(onClick = { expanded = false }) { Text("Close") } },
                )
            }
        }
        val buttons = remember(state.commands) {
            state.commands.filter { it.source == "extension" && it.button.isNotBlank() }
        }
        if (state.related.isNotEmpty() || buttons.isNotEmpty()) {
            LazyRow(Modifier.fillMaxWidth()) {
                items(buttons) { command ->
                    TextButton(
                        enabled = canEdit && !session.busy,
                        onClick = { dispatch(Action.Press(command.name, state.epoch)) },
                    ) { Text("${command.button} · /${command.name}") }
                }
                items(state.related, key = { it.id }) { other ->
                    val label = if (other.id == session.parent) "Parent" else "Child"
                    TextButton(
                        enabled = state.connected && state.pendingPrompt == null && !state.readingImage,
                        onClick = { dispatch(Action.Open(other)) },
                    ) { Text("$label: ${other.name.ifBlank { other.id.take(8) }}") }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.tools) { tool ->
                TranscriptMessage(tool.role, tool.text, if (state.connected) "In progress" else "Last update")
            }
            // Keep the latest position stable when a live reply becomes a complete message.
            item(key = "latest") {
                if (state.delta.isNotEmpty()) {
                    val replyStatus = if (state.connected) "Live reply" else "Partial reply"
                    TranscriptMessage("assistant", state.delta, replyStatus)
                } else {
                    Spacer(Modifier.height(1.dp))
                }
            }
            items(count = state.messages.size, key = { state.messages.lastIndex - it }) { index ->
                val message = state.messages[state.messages.lastIndex - index]
                TranscriptMessage(message.role, message.text)
            }
            if (state.messages.isEmpty() && state.delta.isEmpty()) {
                item { Text("No messages yet.", style = MaterialTheme.typography.bodyMedium) }
            }
            item { Spacer(Modifier.height(4.dp)) }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = when {
                            !state.connected -> "Read only · Offline"
                            !session.live -> "Read only · Session ended"
                            !hasControl && session.owner == "pc" -> "Read only · PC has control"
                            !hasControl -> "Read only"
                            !state.ready -> "Pi is not ready. Check the PC."
                            session.compacting -> "Session compaction"
                            session.busy -> "Pi is busy"
                            else -> "You have control"
                        },
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (canChangeControl) {
                        TextButton(onClick = { dispatch(if (hasControl) Action.Release else Action.Take) }) {
                            Text(if (hasControl) "Release control" else "Take control")
                        }
                    }
                }
                if (canEdit && !session.busy && state.image == null && draft.startsWith("/") && ' ' !in draft) {
                    val matches = state.commands.filter { it.name.startsWith(draft.drop(1), ignoreCase = true) }
                    if (matches.isEmpty()) Text("No matching commands.")
                    LazyRow(Modifier.fillMaxWidth()) {
                        items(matches) { command ->
                            TextButton(onClick = { onDraftChange("/${command.name} ") }) {
                                Text("/${command.name} · ${command.source}")
                            }
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = onDraftChange,
                        readOnly = !canWrite || state.pendingPrompt != null,
                        label = { Text("Message") },
                        maxLines = 4,
                        modifier = Modifier.weight(1f),
                    )
                    if (!session.busy) {
                        Button(enabled = canSubmit, onClick = { dispatch(Action.Send(draft)) }) { Text("Send") }
                    }
                }
                when {
                    state.readingImage -> Text("Read image…")
                    state.image != null -> TextButton(
                        enabled = state.pendingPrompt == null,
                        onClick = { dispatch(Action.RemoveImage) },
                    ) { Text("Remove image · ${state.image.mimeType}") }
                    canEdit -> Row {
                        if (!session.busy) {
                            TextButton(onClick = { picker.launch("image/*") }) { Text("Attach image") }
                        }
                        TextButton(enabled = canSubmit, onClick = { dispatch(Action.Child(draft)) }) {
                            Text("Start subtask")
                        }
                    }
                }
                if (canWrite && session.busy) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        if (!session.compacting) {
                            Button(enabled = canSubmit, onClick = { dispatch(Action.Steer(draft)) }) { Text("Steer") }
                            TextButton(enabled = canSubmit, onClick = { dispatch(Action.Queue(draft)) }) { Text("Queue") }
                        }
                        TextButton(onClick = { dispatch(Action.Abort) }) {
                            Text(if (session.compacting) "Stop compaction" else "Stop reply", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

internal fun replyClip(text: String): ClipData = ClipData.newPlainText("Pi reply", text).apply {
    description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
}

@Composable
private fun TranscriptMessage(role: String, text: String, replyStatus: String? = null) {
    val user = role == "user"
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = if (user) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(
            modifier = Modifier.fillMaxWidth(if (user) 0.88f else 1f),
            color = if (user) colors.primaryContainer else colors.surfaceContainer,
            shape = MaterialTheme.shapes.large,
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = when (role) {
                        "user" -> "You"
                        "assistant" -> if (replyStatus == null) "Pi" else "Pi · $replyStatus"
                        "tool" -> "Tool · $replyStatus"
                        "toolError" -> "Tool failed"
                        "toolResult" -> "Tool result"
                        "warning" -> "Warning"
                        "error" -> "Error"
                        "info" -> "Notice"
                        "status" -> "Status"
                        "widget" -> "Widget"
                        else -> "Session update"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
