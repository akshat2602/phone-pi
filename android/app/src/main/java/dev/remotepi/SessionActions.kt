/*
 * One Picker adapted from OpenCode Mobile, Copyright (c) 2026 Anomaly, MIT.
 * See assets/licenses/OpenCode.txt. Upstream revision: 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e.
 * Sources: android/feature/composer/src/main/kotlin/ai/opencode/feature/composer/modelpicker/
 * OnePickerSurface.kt, OnePickerListView.kt, ModelPickerSections.kt, OnePickerTunables.kt.
 */
package dev.remotepi

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

internal enum class SessionPanel { Details, Rename, Models }

@Composable
internal fun SessionActions(state: UiState, panel: SessionPanel?, dismiss: () -> Unit, dispatch: (Action) -> Unit) {
    val session = state.current ?: return
    val canInspect = state.connected && !state.restoring && !state.opening && state.ready && session.live && !state.dialogOpen
    val canRename = canInspect && state.control && !session.compacting
    val canWork = canRename && !session.busy && state.pendingPrompt == null && !state.readingImage
    val options = state.options
    val canShowPanel = when (panel) {
        SessionPanel.Details -> canInspect
        SessionPanel.Rename -> canRename
        SessionPanel.Models -> canWork && options != null
        null -> true
    }
    var confirmQuit by remember(session.id, session.piId, session.viewId, state.epoch, canWork) { mutableStateOf(false) }
    val points = state.forkPoints
    LaunchedEffect(panel, canShowPanel) {
        if (panel != null) confirmQuit = false
        if (!canShowPanel) dismiss()
    }
    LaunchedEffect(points, canWork, panel, confirmQuit) {
        if (points != null && (!canWork || panel != null || confirmQuit)) dispatch(Action.DismissFork)
    }

    key(session.id, session.piId, session.viewId, state.epoch) {
        when {
            confirmQuit && canWork && panel == null -> QuitDialog(dismiss = { confirmQuit = false }, dispatch = dispatch)
            !canShowPanel -> Unit
            panel == SessionPanel.Details -> SessionDetails(state, session, canWork, dismiss, dispatch, onQuit = {
                dismiss()
                confirmQuit = true
            })
            panel == SessionPanel.Rename -> RenameDialog(session.name, dismiss, dispatch)
            panel == SessionPanel.Models && options != null -> OnePicker(options, state.error, dismiss, dispatch)
            points != null && canWork && panel == null -> SessionTreeSheet(points, state.error, dispatch)
        }
    }
}

@Composable
private fun SessionDetails(
    state: UiState,
    session: Session,
    canWork: Boolean,
    dismiss: () -> Unit,
    dispatch: (Action) -> Unit,
    onQuit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val reply = state.messages.lastOrNull { it.role == "assistant" && it.text.isNotBlank() }?.text
    val mono = OpenCodeTextStyles.footnote.copy(fontFamily = OcMono)
    fun manage(action: Action) {
        dismiss()
        dispatch(action)
    }
    SessionSheet("Session details", dismiss) {
        actionError(state.error)
        item { Text(session.cwd, style = mono) }
        if (session.piId.isNotBlank()) item { Text("Pi ID: ${session.piId}", style = mono, color = colors.onSurfaceVariant) }
        if (reply != null) item {
            TextButton(onClick = {
                val copied = reply.length <= 100_000 && runCatching {
                    val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                    clipboard.setPrimaryClip(replyClip(reply))
                }.isSuccess
                Toast.makeText(context, if (copied) "Reply copied." else "Cannot copy this reply.", Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Copy last reply to clipboard") }
        }
        if (state.details.isEmpty() && state.error.isNullOrBlank()) item { Text("Waiting for Pi…") }
        items(state.details) { detail ->
            if (detail.role == "Model") SectionLabel("PC settings · Read only")
            Text("${detail.role}: ${detail.text}")
        }
        if (canWork) {
            item { SectionLabel("Manage session") }
            item { SheetAction("Clone session") { manage(Action.Clone) } }
            item { SheetAction("Reload Pi resources") { manage(Action.Reload) } }
            item {
                Text("Pi uses the model to summarize older messages. This can cost money.",
                    style = OpenCodeTextStyles.footnote, color = colors.onSurfaceVariant)
                SheetAction("Compact session") { manage(Action.Compact) }
            }
            item { SheetAction("Quit session", destructive = true, onClick = onQuit) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionTreeSheet(points: List<Message>, error: String?, dispatch: (Action) -> Unit) {
    SessionSheet("Session tree", { dispatch(Action.DismissFork) }) {
        actionError(error)
        if (points.isEmpty()) item { Text("No messages.") }
        items(points, key = { it.entryId }) { point ->
            Column(Modifier.fillMaxWidth().padding(start = if (point.inactive) 16.dp else 0.dp)) {
                if (point.inactive) Text("Other branch", style = OpenCodeTextStyles.footnote,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${point.role}: ${point.text}")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (point.role == "assistant") SheetAction("Open") { dispatch(Action.Navigate(point.entryId)) }
                    if (!point.inactive) SheetAction("Fork here") { dispatch(Action.Fork(point.entryId)) }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun RenameDialog(currentName: String, dismiss: () -> Unit, dispatch: (Action) -> Unit) {
    var name by remember { mutableStateOf(currentName) }
    val length = name.codePointCount(0, name.length)
    val hasControls = name.any { it.isISOControl() }
    val invalid = length > 120 || hasControls
    RemoteAlertDialog(
        onDismissRequest = dismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Rename session") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Session name") }, singleLine = true, isError = invalid,
                    supportingText = {
                        Text(if (hasControls) "Remove control characters. $length / 120" else "$length / 120")
                    })
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !invalid, onClick = {
                dismiss()
                dispatch(Action.Rename(name.trim()))
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Save") }
        },
        dismissButton = { SheetAction("Cancel", onClick = dismiss) },
    )
}

@Composable
private fun QuitDialog(dismiss: () -> Unit, dispatch: (Action) -> Unit) {
    RemoteAlertDialog(
        onDismissRequest = dismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Quit this session?") },
        text = {
            Text("Pi will exit on the PC. Saved history stays on the PC.", Modifier.verticalScroll(rememberScrollState()))
        },
        dismissButton = { SheetAction("Cancel", onClick = dismiss) },
        confirmButton = { SheetAction("Quit", destructive = true) { dismiss(); dispatch(Action.Quit) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionSheet(title: String, dismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.small,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = OpenCodeTextStyles.title3)
            IconButton(onClick = dismiss) { OcIcon("close", "Close") }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun SectionLabel(label: String) {
    Text(label, Modifier.padding(top = 12.dp, bottom = 2.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = OpenCodeTextStyles.headline)
}

@Composable
private fun SheetAction(label: String, destructive: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(label, color = if (destructive) colors.error else colors.onSurface)
    }
}

private fun LazyListScope.actionError(error: String?) {
    if (!error.isNullOrBlank()) item {
        val colors = MaterialTheme.colorScheme
        Surface(color = colors.errorContainer, contentColor = colors.onErrorContainer, shape = MaterialTheme.shapes.small) {
            Text(error, Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

internal fun replyClip(text: String): ClipData = ClipData.newPlainText("Pi reply", text).apply {
    description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
}

internal fun groupPickerModels(models: List<String>, query: String): Map<String?, List<String>> {
    val needle = query.trim()
    return models.distinct().filter { it.isNotBlank() && it.contains(needle, ignoreCase = true) }
        .groupBy { it.substringBefore('/', "").takeUnless(String::isBlank) }
}

@Composable
private fun OnePicker(options: ModelOptions, error: String?, onClose: () -> Unit, dispatch: (Action) -> Unit) {
    var query by remember { mutableStateOf("") }
    val sections = remember(options.models, query) { groupPickerModels(options.models, query) }
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val close = { focus.clearFocus(); onClose() }
    BackHandler(onBack = close)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, role = Role.Button, onClick = close)
            .semantics { contentDescription = "Dismiss model picker" })
        val height = if (maxHeight < 360.dp) maxHeight else minOf(460.dp, maxHeight - 80.dp)
        Surface(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp).padding(horizontal = 8.dp)
                .fillMaxWidth().height(height).panelSurface()
                .semantics { isTraversalGroup = true; paneTitle = "Model and thinking" },
            color = colors.surface,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, colors.outline),
        ) {
            Column(Modifier.fillMaxSize()) {
                Box {
                    OnePickerGrabber()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (options.levels.isNotEmpty()) {
                            ThinkingMenu(options, onOpen = { focus.clearFocus() }, dispatch = dispatch)
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = close, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") }
                    }
                }
                OnePickerListView(sections, options, query, error, Modifier.weight(1f)) { dispatch(Action.Model(it)) }
                // Keep search in the bottom band above the host's safe insets.
                PanelSearch("Find a model", query, { query = it },
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp), clearable = true)
            }
        }
    }
}

@Composable
private fun ThinkingMenu(options: ModelOptions, onOpen: () -> Unit, dispatch: (Action) -> Unit) {
    var open by remember(options.model) { mutableStateOf(false) }
    Box {
        TextButton(onClick = { onOpen(); open = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Thinking") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.levels.forEach { level ->
                val current = level == options.thinking
                DropdownMenuItem(
                    text = { Text(level, textDecoration = if (current) TextDecoration.Underline else null) },
                    enabled = !current,
                    modifier = Modifier.heightIn(min = 48.dp).semantics { selected = current },
                    trailingIcon = { if (current) OcIcon("check", size = 16.dp) },
                    onClick = { open = false; dispatch(Action.Thinking(level)) },
                )
            }
        }
    }
}

@Composable
private fun OnePickerGrabber() {
    Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.padding(top = 3.dp).size(40.dp, 4.dp)
            .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)))
    }
}

@Composable
private fun OnePickerListView(
    sections: Map<String?, List<String>>,
    options: ModelOptions,
    query: String,
    error: String?,
    modifier: Modifier,
    onSelect: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(query) { listState.scrollToItem(0) }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fadePx = 24.dp.toPx().coerceAtMost(size.height / 2)
                if (fadePx <= 0f) return@drawWithContent
                if (listState.canScrollBackward) {
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = fadePx),
                        size = size.copy(height = fadePx), blendMode = BlendMode.DstIn)
                }
                if (listState.canScrollForward) {
                    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - fadePx, endY = size.height),
                        size = size.copy(height = fadePx), topLeft = Offset(0f, size.height - fadePx), blendMode = BlendMode.DstIn)
                }
            },
    ) {
        actionError(error)
        sections.entries.forEachIndexed { index, (provider, models) ->
            item(contentType = "inset") { Spacer(Modifier.height(2.dp)) }
            item(contentType = "header") { OnePickerSectionHeader(provider ?: "Other models", isFirst = index == 0) }
            items(models, key = { "model:$it" }, contentType = { "row" }) { model ->
                OnePickerRowCell(model, isCurrent = model == options.model, thinking = options.thinking) { onSelect(model) }
            }
            item(contentType = "inset") { Spacer(Modifier.height(8.dp)) }
        }
        if (sections.isEmpty()) item {
            Text(if (query.isBlank()) "No models available. Check model access on the PC." else "No matching models.",
                Modifier.padding(22.dp), style = OpenCodeTextStyles.title3, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun OnePickerSectionHeader(title: String, isFirst: Boolean) {
    Text(title, style = OpenCodeTextStyles.footnote, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp,
            top = if (isFirst) 2.dp else 12.dp, bottom = 4.dp).semantics { heading() })
}

@Composable
private fun OnePickerRowCell(model: String, isCurrent: Boolean, thinking: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val secondary = if (isCurrent) colors.onSurface else colors.onSurfaceVariant
    val stackThinking = LocalDensity.current.fontScale > 1.4f
    val thinkingLabel = if (isCurrent && thinking.isNotBlank()) "Thinking: $thinking" else null
    Box(Modifier.fillMaxWidth().heightIn(min = 50.dp)
        .selectable(selected = isCurrent, enabled = !isCurrent, role = Role.RadioButton, onClick = onClick)
        .semantics { contentDescription = model }) {
        if (isCurrent) {
            Box(Modifier.matchParentSize().padding(horizontal = 12.dp, vertical = 1.dp)
                .background(colors.secondaryContainer, RoundedCornerShape(4.dp)))
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 22.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            // Keep a neutral spine rather than inferring provider marks from IDs.
            OcIcon("code", size = 20.dp, tint = secondary)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(model.substringAfter('/').ifBlank { model }, style = OpenCodeTextStyles.body,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal, color = colors.onSurface,
                    textDecoration = if (isCurrent) TextDecoration.Underline else null)
                if (stackThinking && thinkingLabel != null) {
                    Text(thinkingLabel, style = OpenCodeTextStyles.subheadline, color = secondary)
                }
            }
            if (!stackThinking && thinkingLabel != null) {
                Text(thinkingLabel, Modifier.padding(start = 12.dp), style = OpenCodeTextStyles.subheadline, color = secondary)
            }
            if (isCurrent) {
                Spacer(Modifier.size(6.dp))
                OcIcon("check", size = 16.dp)
            }
        }
    }
}
