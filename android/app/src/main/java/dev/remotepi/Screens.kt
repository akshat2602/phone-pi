package dev.remotepi

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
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
    val colors = if (isSystemInDarkTheme()) Night else Day
    var menu by remember(session?.id, session?.piId, state.epoch, state.control, state.dialogOpen) { mutableStateOf(false) }
    var rename by remember(session?.id, session?.piId, state.epoch) { mutableStateOf(false) }
    var confirmQuit by remember(session?.id, session?.piId, state.epoch, session?.busy) { mutableStateOf(false) }
    var showDetails by remember(session?.id, session?.piId, state.epoch) { mutableStateOf(false) }
    var showModels by remember(session?.id, session?.piId, state.epoch) { mutableStateOf(false) }
    val canManage = session?.live == true && state.connected && state.control && state.ready && !state.dialogOpen
    var showForget by remember { mutableStateOf(false) }
    val positions = remember(session != null) { mutableMapOf<Triple<String, String, String>, LazyListState>() }
    val parent = session?.let { child ->
        state.related.firstOrNull { child.isChildOf(it) && state.connected && state.pendingPrompt == null && !state.readingImage }
    }
    fun back() = dispatch(if (parent == null) Action.Back else Action.Open(parent))
    BackHandler(enabled = session != null) { back() }

    MaterialTheme(colorScheme = colors, typography = AppTypography) {
        Scaffold(topBar = {
            if (state.paired) TopAppBar(
                expandedHeight = maxOf(56.dp, 48.dp * LocalDensity.current.fontScale),
                title = {
                    val project = session?.projectName().orEmpty()
                    val title = session?.displayName() ?: "Sessions"
                    val details = if (session?.live == true && state.ready && state.connected) {
                        Modifier.clickable(onClickLabel = "Session details") {
                            showDetails = true
                            dispatch(Action.Details)
                        }
                    } else Modifier
                    Column(details.heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                        Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold, style = if (session == null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
                        if (state.connected) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).background(colors.primary, CircleShape))
                                Spacer(Modifier.width(6.dp))
                                Text(if (project.isNotEmpty() && project != title) project else "Connected to PC",
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                },
                navigationIcon = {
                    if (session == null) Box(Modifier.padding(start = 14.dp)) { PiMark(36.dp) }
                    else IconButton(onClick = { back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = if (parent == null) "Back to sessions" else "Back to ${parent.displayName()}")
                    }
                },
                actions = {
                    if (session == null) IconButton(enabled = state.connected, onClick = { dispatch(Action.Refresh) }) {
                        Icon(Icons.Default.Refresh, "Refresh")
                    }
                    if (session == null || session.live && state.connected && (state.control || state.ready && !state.dialogOpen)) {
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (session == null) {
                                    DropdownMenuItem(text = { Text("Forget PC", color = colors.error) },
                                        onClick = { menu = false; showForget = true })
                                } else if (state.ready && !state.dialogOpen) {
                                    DropdownMenuItem(text = { Text("Session details") },
                                        onClick = { menu = false; showDetails = true; dispatch(Action.Details) })
                                    if (canManage) {
                                        if (!session.busy) {
                                            if (state.options != null) DropdownMenuItem(text = { Text("Model") },
                                                onClick = { menu = false; showModels = true })
                                            DropdownMenuItem(text = { Text("Tree") },
                                                onClick = { menu = false; dispatch(Action.ForkPoints) })
                                        }
                                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; rename = true })
                                    }
                                }
                                if (session != null && state.control) {
                                    DropdownMenuItem(text = { Text("Release") },
                                        onClick = { menu = false; dispatch(Action.Release) })
                                }
                            }
                        }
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
                        PairingScreen(state, { showForget = true }, dispatch)
                    } else {
                        if (!state.connected) OfflineBanner { dispatch(Action.Retry) }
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
                                    scroll = positions.getOrPut(Triple(session.id, session.piId, session.viewId)) { LazyListState() },
                                    state = state,
                                    session = session,
                                    draft = state.draft?.takeIf { it.first == session.id }?.second.orEmpty(),
                                    onDraftChange = { dispatch(Action.Edit(it)) },
                                    onModels = { showModels = true },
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
            SessionSheet("Session details", dismiss) {
                item { Text(session.cwd, style = CodeStyle) }
                if (session.piId.isNotBlank()) item { Text("Pi ID: ${session.piId}", style = CodeStyle, color = colors.onSurfaceVariant) }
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
                items(state.details) { detail ->
                    if (detail.role == "Model") SectionLabel("PC settings · Read only")
                    Text("${detail.role}: ${detail.text}", Modifier.padding(vertical = 4.dp))
                }
                if (canManage && !session.busy) {
                    item { SectionLabel("Manage session") }
                    item { TextButton(onClick = { dismiss(); dispatch(Action.Clone) }) { Text("Clone session") } }
                    item { TextButton(onClick = { dismiss(); dispatch(Action.Reload) }) { Text("Reload Pi resources") } }
                    item {
                        TextButton(onClick = { dismiss(); dispatch(Action.Compact) }) { Text("Compact session") }
                        Text("Pi uses the model to summarize older messages. This can cost money.",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    item { TextButton(onClick = { dismiss(); confirmQuit = true }) { Text("Quit session", color = colors.error) } }
                }
            }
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
            var query by remember { mutableStateOf("") }
            val models = options.models.filter { it.contains(query.trim(), ignoreCase = true) }
            SessionSheet("Model and thinking", dismiss) {
                item {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Find a model") }, leadingIcon = { Icon(Icons.Default.Search, null) })
                }
                item { SectionLabel("Thinking") }
                item {
                    LazyRow(Modifier.fillMaxWidth()) {
                        items(options.levels) { level ->
                            val selected = level == options.thinking
                            TextButton(onClick = { dispatch(Action.Thinking(level)) }, enabled = !selected,
                                modifier = Modifier.heightIn(min = 48.dp)
                                    .background(if (selected) colors.primaryContainer else Color.Transparent, MaterialTheme.shapes.medium)
                                    .semantics { if (selected) stateDescription = "Selected" }) {
                                Text(level, color = if (selected) colors.onPrimaryContainer else colors.onSurface, maxLines = 1)
                            }
                        }
                    }
                }
                item { SectionLabel("Model") }
                if (models.isEmpty()) item { Text("No matching models.") }
                items(models) { model ->
                    OptionRow(model, model == options.model) { dispatch(Action.Model(model)) }
                }
            }
        }
        if (canManage && state.forkPoints != null) {
            val dismiss = { dispatch(Action.DismissFork) }
            SessionSheet("Session tree", dismiss) {
                if (state.forkPoints.isEmpty()) item { Text("No messages.") }
                items(state.forkPoints, key = { it.entryId }) { point ->
                    Column(Modifier.fillMaxWidth().padding(start = if (point.inactive) 16.dp else 0.dp, top = 6.dp)
                        .background(colors.surfaceContainer, MaterialTheme.shapes.medium).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        if (point.inactive) Text("Other branch", color = colors.tertiary, style = MaterialTheme.typography.labelMedium)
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
        }
        if (rename && canManage) {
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
                        supportingText = { Text("${name.codePointCount(0, name.length)} / 120") },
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
        if ((state.paired || state.verifyAccess) && showForget) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionSheet(title: String, dismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = dismiss) { Icon(Icons.Default.Close, "Close") }
        }
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp), content = content)
    }
}

@Composable
private fun SectionLabel(label: String) {
    Text(label, Modifier.padding(horizontal = 12.dp, vertical = 10.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .background(if (selected) colors.primaryContainer else Color.Transparent, MaterialTheme.shapes.medium)
        .clickable(enabled = !selected, onClick = onClick)
        .semantics { if (selected) stateDescription = "Selected" }
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = if (selected) colors.onPrimaryContainer else colors.onSurface)
        if (selected) Icon(Icons.Default.Check, null, tint = colors.primary)
    }
}

@Composable
private fun PairingScreen(state: UiState, onForget: () -> Unit, dispatch: (Action) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PiMark(36.dp)
            Text("Remote Pi", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.weight(1f))
        PairIllustration()
        Spacer(Modifier.height(10.dp))
        Text(
            "Pair with your PC",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(12.dp))
        if (state.pairing || state.verifyAccess) {
            if (state.error == null) {
                Text(if (state.pairing) "Contacting the PC…" else "Checking access…",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            } else {
                ErrorText(state.error)
                Button(onClick = { dispatch(Action.Retry) }) { Text("Reconnect") }
                TextButton(onClick = onForget) { Text("Forget PC") }
            }
            Spacer(Modifier.weight(1f))
        } else {
            var scanError by remember { mutableStateOf(false) }
            val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
                val text = result.contents
                if (text != null && runCatching { Pc.invitation(text) }.isSuccess) {
                    dispatch(Action.Pair(text))
                } else if (result.originalIntent != null) {
                    scanError = true
                }
            }
            Text("Connect both devices to Tailscale. Run this command in a private terminal on your PC.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("$ ", color = MaterialTheme.colorScheme.primary, style = CodeStyle)
                    Text("remote-pi pair", style = CodeStyle)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("The first scan grants access. The code expires in two minutes.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(24.dp))
            Button(onClick = {
                scanError = false
                scanner.launch(ScanOptions().setCaptureActivity(PairScanner::class.java)
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setBeepEnabled(false).setBarcodeImageEnabled(false)
                    .setPrompt("Scan the code on your PC"))
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Scan QR code", style = MaterialTheme.typography.titleMedium)
            }
            if (scanError) ErrorText("Check camera access and scan a Remote Pi code.")
            state.error?.let { ErrorText(it) }
        }
        }
    }
}

@Composable
private fun OfflineBanner(onRetry: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Disconnected from PC",
                modifier = Modifier.weight(1f).padding(vertical = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelLarge,
            )
            TextButton(onClick = onRetry) {
                Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reconnect")
            }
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
    var expanded by remember { mutableStateOf(emptySet<String>()) }
    val groups = remember(matches, expanded, query) {
        val rows = if (query.isBlank()) sessionTree(matches, expanded) else matches.map { SessionRow(it, 0, 0) }
        rows.partition { it.session.live }
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search sessions or projects", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isBlank()) null else ({
                IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear search") }
            }),
            singleLine = true, shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Color.Transparent,
                unfocusedContainerColor = colors.surfaceContainer, focusedContainerColor = colors.surfaceContainerLowest),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)
                .semantics { contentDescription = "Search sessions or projects" },
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 12.dp)) {
            if (matches.isEmpty()) item {
                Text(
                    when {
                        sessions.isNotEmpty() -> "No matching sessions."
                        connected -> "No sessions to show."
                        else -> "Reconnect to see your sessions."
                    },
                    modifier = Modifier.padding(20.dp), color = colors.onSurfaceVariant,
                )
            }
            listOf(groups.first, groups.second).forEach { group ->
                if (group.isNotEmpty()) {
                    val live = group.first().session.live
                    item(key = if (live) "heading-live" else "heading-saved") {
                        Text(when {
                            !live -> "Saved"
                            connected -> "Live"
                            else -> "Last seen live"
                        } + "  ·  " + group.size, Modifier.padding(start = 11.dp, top = 4.dp, bottom = 2.dp)
                            .semantics { heading() }, color = if (live && connected) colors.primary else colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge)
                    }
                    items(group, key = { "session:${it.session.id}" }) { row ->
                        val session = row.session
                        val title = session.displayName()
                        val parent = byId[session.parent]?.takeIf { session.isChildOf(it) }
                        val open = session.id in expanded
                        Column(Modifier.fillMaxWidth().clickable(enabled = connected && !session.resumeBlocked) { dispatch(Action.Open(session)) }
                            .padding(start = (8 + row.depth.coerceAtMost(4) * 12).dp, end = 2.dp)) {
                            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (query.isNotBlank() && parent != null) {
                                    IconButton(enabled = connected, onClick = { dispatch(Action.Open(parent)) }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Parent: ${parent.displayName()}")
                                    }
                                } else if (row.depth > 0) Text("└ ", style = CodeStyle, color = colors.onSurfaceVariant)
                                if (row.children > 0) {
                                    val label = if (open) "Collapse" else "Expand"
                                    IconButton(onClick = {
                                        expanded = if (open) expanded - session.id else expanded + session.id
                                    }, modifier = Modifier.semantics { contentDescription = "$label subtasks for $title" }) {
                                        Text(if (open) "▾" else "▸ ${row.children}", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(title, style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (session.cwd.isNotBlank() && session.cwd != title) {
                                        Text(session.cwd, color = colors.onSurfaceVariant, style = CodeStyle,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                val status = buildList {
                                    if (live && connected) {
                                        if (session.busy) add(if (session.compacting) "Compaction" else "Busy")
                                        when (session.owner) {
                                            "pc" -> add("PC control")
                                            "phone" -> add("Phone control")
                                        }
                                    }
                                    if (session.parent.isNotBlank() && parent == null) add("Child session")
                                    if (session.resumeBlocked) add("PC only")
                                }
                                if (status.isNotEmpty()) Text(status.joinToString("\n"), Modifier.widthIn(max = 110.dp),
                                    color = if (session.owner == "pc") colors.tertiary else colors.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                if (session.cwd.startsWith('/')) IconButton(
                                    enabled = connected, onClick = { startPath = session.cwd },
                                ) { Icon(Icons.Default.Add, "New session here", tint = colors.onSurfaceVariant) }
                            }
                        }
                    }
                }
            }
        }
        Button(enabled = connected, onClick = { startPath = "" },
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp).fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("New session", style = MaterialTheme.typography.titleMedium)
        }
    }
    startPath?.let { initial ->
        StartSessionDialog(connected, initial, sessions, onDismiss = { startPath = null }) { path ->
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
private fun StartSessionDialog(connected: Boolean, initial: String, sessions: List<Session>, onDismiss: () -> Unit, onStart: (String) -> Unit) {
    var path by remember(initial) { mutableStateOf(initial) }
    val projects = remember(sessions) { sessions.map { it.cwd }.filter { it.startsWith('/') }.distinct() }
    val matches = remember(projects, path) {
        projects.filter { it != path && it.contains(path, ignoreCase = true) }.take(6)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New session") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose a recent project or enter a full PC path.")
                OutlinedTextField(
                    value = path,
                    textStyle = CodeStyle,
                    onValueChange = { path = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Project path") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                )
                if (!connected) Text("Reconnect to start this session.")
                else if (matches.isNotEmpty()) {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 192.dp)) {
                        items(matches) { project ->
                            Text(project, Modifier.fillMaxWidth().clickable { path = project }
                                .heightIn(min = 48.dp).padding(vertical = 10.dp), style = CodeStyle)
                        }
                    }
                } else if (path.isNotBlank() && !path.startsWith('/')) Text("No recent match. Enter a path that starts with /.")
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
    scroll: LazyListState,
    state: UiState,
    session: Session,
    draft: String,
    onDraftChange: (String) -> Unit,
    onModels: () -> Unit,
    dispatch: (Action) -> Unit,
) {
    val hasControl = state.connected && session.live && state.control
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
                SessionSheet("Extension updates", { expanded = false }) {
                    items(state.panels) { panel -> TranscriptMessage(panel.role, panel.text) }
                }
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
                items(state.related.filter { it.isChildOf(session) }, key = { it.id }) { other ->
                    TextButton(
                        enabled = state.connected && state.pendingPrompt == null && !state.readingImage,
                        onClick = { dispatch(Action.Open(other)) },
                    ) {
                        Text("↳ ${other.displayName()}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 200.dp).semantics { contentDescription = "Subtask: ${other.displayName()}" })
                    }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 11.dp),
            state = scroll,
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // Anchor the bottom even when a tool starts before the first reply token.
            item(key = "bottom") { Spacer(Modifier.height(1.dp)) }
            items(state.tools) { tool ->
                ToolCard(tool, state.connected)
            }
            if (state.delta.isNotEmpty()) item(key = "latest") {
                val replyStatus = if (state.connected) "Live reply" else "Partial reply"
                TranscriptMessage("assistant", state.delta, replyStatus)
            }
            items(count = state.messages.size, key = { state.messages.lastIndex - it }) { index ->
                val message = state.messages[state.messages.lastIndex - index]
                if (message.role == "toolResult" || message.role == "toolError") ToolCard(message, state.connected)
                else TranscriptMessage(message.role, message.text)
            }
            if (state.messages.isEmpty() && state.delta.isEmpty()) {
                item { Text("No messages yet.", style = MaterialTheme.typography.bodyMedium) }
            }
            item { Spacer(Modifier.height(4.dp)) }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
            ControlLine(state, session, hasControl, onModels, dispatch)
            if (state.uncertainSession == (session.id to session.piId) && draft.isNotEmpty()) {
                Text("Delivery unknown. Check the conversation before you send this message again.",
                    Modifier.padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodyMedium)
            }
            if (canWrite || draft.isNotEmpty() || state.image != null) {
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
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                        val clear = Color.Transparent
                        TextField(
                            value = draft,
                            onValueChange = onDraftChange,
                            readOnly = !canWrite || state.pendingPrompt != null,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            placeholder = { Text("Message Pi", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant) },
                            leadingIcon = if (canEdit && !session.busy && state.image == null) {
                                { IconButton(onClick = { picker.launch("image/*") }) { Icon(Icons.Default.Add, "Attach image") } }
                            } else null,
                            trailingIcon = if (canWrite && !session.busy) {
                                { Button(enabled = canSubmit, onClick = { dispatch(Action.Send(draft)) },
                                    contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Send") } }
                            } else null,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = clear, unfocusedContainerColor = clear,
                                focusedIndicatorColor = clear, unfocusedIndicatorColor = clear,
                            ),
                            maxLines = if (session.busy) 2 else 4,
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Message" },
                        )
                        if (state.readingImage) Text("Read image…", Modifier.padding(horizontal = 12.dp))
                        if (state.image != null) TextButton(
                            enabled = state.pendingPrompt == null,
                            onClick = { dispatch(Action.RemoveImage) },
                        ) { Text("Remove image · ${state.image.mimeType}") }
                        if (canEdit && state.image == null && draft.isNotBlank()) {
                            TextButton(onClick = { dispatch(Action.Child(draft)) }) { Text("Start subtask") }
                        }
                    }
                }
                if (canWrite && session.busy) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { dispatch(Action.Abort) }, modifier = Modifier.weight(1f)) {
                            Text(if (session.compacting) "Stop compaction" else "Stop reply", color = MaterialTheme.colorScheme.error)
                        }
                        if (!session.compacting) {
                            Button(enabled = canSubmit, onClick = { dispatch(Action.Steer(draft)) },
                                modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text("Steer now") }
                            TextButton(enabled = canSubmit, onClick = { dispatch(Action.Queue(draft)) },
                                modifier = Modifier.weight(1f)) { Text("Queue next") }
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
private fun ToolCard(message: Message, connected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val failed = message.role == "toolError"
    val active = message.role == "tool"
    val name = message.tool.ifBlank { message.text.substringBefore('\n') }
    val action = when (name) {
        "bash" -> "Run command"
        "read" -> "Read file"
        "edit" -> "Edit file"
        "write" -> "Write file"
        "ls" -> "List files"
        "grep", "find" -> "Search"
        "subagent" -> "Run subagent"
        else -> if (message.tool.isNotBlank()) "Run ${message.tool}" else "Tool output"
    }
    val output = if (message.tool.isNotBlank() || action != "Tool output")
        message.text.substringAfter('\n', "") else message.text
    val status = when {
        failed -> "Failed"
        active && !connected -> "Last update"
        active -> "In progress"
        else -> "Complete"
    }
    val tint = when {
        failed -> colors.onErrorContainer
        active -> colors.secondary
        else -> colors.primary
    }
    var expanded by remember(message.callId, message.role) { mutableStateOf(false) }
    val fold = output.length > 160 || output.count { it == '\n' } >= 3
    val preview = if (fold && !expanded) output.trimEnd().takeLast(240).lines().takeLast(2).joinToString("\n") else output
    Column(Modifier.fillMaxWidth().background(if (failed) colors.errorContainer else colors.surfaceContainer,
        MaterialTheme.shapes.medium).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!active) Icon(if (failed) Icons.Default.Close else Icons.Default.Check, null, Modifier.size(16.dp), tint = tint)
            Text(if (message.target.isBlank()) action else "$action · ${message.target}",
                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(status, style = MaterialTheme.typography.labelMedium, color = tint)
        }
        if (preview.isNotEmpty()) Text(preview, style = CodeStyle,
            color = if (failed) colors.onErrorContainer else colors.onSurface,
            maxLines = if (fold && !expanded) 3 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
        if (fold) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Show less" else "Show full output")
        }
    }
}

@Composable
private fun TranscriptMessage(role: String, text: String, replyStatus: String? = null) {
    val colors = MaterialTheme.colorScheme
    if (role == "user") {
        Box(Modifier.fillMaxWidth().padding(start = 32.dp), contentAlignment = Alignment.CenterEnd) {
            Surface(shape = RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp), color = colors.primaryContainer) {
                Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp).semantics { stateDescription = "You" },
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }
    val assistant = role == "assistant"
    val failed = role == "error"
    val title = when (role) {
        "assistant" -> if (replyStatus == null) "Pi" else "Pi · $replyStatus"
        "warning" -> "Warning"
        "error" -> "Error"
        "info" -> "Notice"
        "status" -> "Status"
        "widget" -> "Widget"
        else -> "Session update"
    }
    Column(if (assistant) Modifier.fillMaxWidth().padding(vertical = 4.dp)
        else Modifier.fillMaxWidth().background(if (failed) colors.errorContainer else colors.surfaceContainer,
            MaterialTheme.shapes.medium).padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (assistant) PiMark(24.dp)
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                color = when {
                    failed -> colors.onErrorContainer
                    role == "warning" -> colors.tertiary
                    else -> colors.primary
                })
        }
        Text(text, style = MaterialTheme.typography.bodyMedium,
            color = if (failed) colors.onErrorContainer else colors.onSurface)
    }
}