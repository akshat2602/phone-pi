/*
 * Adapted from OpenCode Mobile, revision 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e.
 * Copyright (c) 2026 Anomaly. MIT; see assets/licenses/OpenCode.txt.
 * Sources under android/feature/: session/src/main/kotlin/ai/opencode/feature/session/
 * DraftProjects.kt, SessionViewHeader.kt; composer/src/main/kotlin/ai/opencode/feature/composer/OpenCodeBottomSheet.kt.
 */
package dev.remotepi

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val projectCorner = RoundedCornerShape(4.dp)

internal fun isAbsolutePcPath(path: String): Boolean = path.startsWith('/') && '\u0000' !in path

private fun String.projectDirectoryName(): String = trimEnd('/').substringAfterLast('/').ifEmpty { "Root directory" }

@Composable
internal fun NewSession(state: UiState, initial: String?, onSessions: () -> Unit, dispatch: (Action) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val projects = remember(state.sessions, state.related, state.current?.cwd) {
        (state.sessions.map(Session::cwd) + state.related.map(Session::cwd) + listOfNotNull(state.current?.cwd))
            .filter(::isAbsolutePcPath).distinct()
    }
    var chosen by remember(initial) { mutableStateOf(initial?.takeIf(::isAbsolutePcPath)) }
    val cwd = chosen ?: projects.firstOrNull()
    var showProjects by remember(initial) { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val canStart = state.canOpen
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.surface)) {
        Column(
            Modifier.fillMaxSize().then(if (showProjects) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 64.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(projectCorner).clickable(role = Role.Button, onClick = onSessions)
                        .semantics { contentDescription = "Sessions" },
                    contentAlignment = Alignment.Center,
                ) { OcIcon("menu") }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text("New Session", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    if (cwd != null) Text(cwd.projectDirectoryName(), style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.size(48.dp))
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    if (cwd != null) DraftProjectRow(cwd.projectDirectoryName(), "folder", directory = cwd) { showProjects = true }
                    DraftProjectRow("All Projects", "search") { showProjects = true }
                    val status = when {
                        !state.connected -> "Reconnect to start a session."
                        state.opening -> "Opening session…"
                        state.restoring -> "Checking session…"
                        state.readingImage -> "Reading image…"
                        state.pendingPrompt != null -> "Sending…"
                        cwd == null -> "Choose a project or enter a full PC path."
                        else -> null
                    }
                    if (status != null) Text(status, Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = OpenCodeTextStyles.body, color = colors.onSurfaceVariant)
                    if (!state.connected) TextButton(onClick = { dispatch(Action.Retry) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Reconnect")
                    }
                    Button(
                        enabled = cwd != null && canStart,
                        onClick = { if (cwd != null && canStart) dispatch(Action.Start(cwd)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
                        shape = projectCorner,
                    ) { Text("Start session") }
                }
            }
        }
        if (showProjects) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
                    .clickable(interactionSource = null, indication = null, role = Role.Button) {
                        keyboard?.hide()
                        showProjects = false
                    }.semantics { contentDescription = "Dismiss project picker" },
            )
            ProjectPicker(
                modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 720.dp)
                    .height(if (maxHeight < 480.dp || LocalDensity.current.fontScale >= 1.65f) maxHeight else maxHeight / 2),
                projects = projects,
                chosen = cwd,
                onChoose = { chosen = it; showProjects = false },
                onClose = { showProjects = false },
            )
        }
    }
}

@Composable
private fun DraftProjectRow(title: String, symbol: String, directory: String? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val chosen = directory != null
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(projectCorner)
            .background(if (chosen) colors.secondaryContainer else colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (chosen) selected = true }
            .padding(start = 17.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val ink = if (chosen) colors.onSecondaryContainer else colors.onSurface
        OcIcon(symbol, tint = if (chosen) ink else colors.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = OpenCodeTextStyles.body.copy(fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal),
                color = ink, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            if (directory != null) Text(directory, style = OpenCodeTextStyles.footnote, color = ink,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
        if (chosen) OcIcon("check", size = 16.dp, tint = ink)
    }
}

@Composable
private fun ProjectPicker(
    modifier: Modifier,
    projects: List<String>,
    chosen: String?,
    onChoose: (String) -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var filter by remember { mutableStateOf("") }
    var editPath by remember { mutableStateOf(false) }
    fun clearFocus() {
        keyboard?.hide()
        focus.clearFocus()
    }
    fun close() {
        clearFocus()
        onClose()
    }
    fun choose(directory: String) {
        clearFocus()
        onChoose(directory)
    }
    BackHandler {
        when {
            imeVisible -> keyboard?.hide()
            editPath -> { clearFocus(); editPath = false }
            else -> close()
        }
    }
    Surface(
        modifier.fillMaxWidth().panelSurface().semantics { paneTitle = "Project"; isTraversalGroup = true },
        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
        color = colors.surface,
    ) {
        Column {
            if (!imeVisible) Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(40.dp, 4.dp).background(colors.outline, projectCorner))
            }
            SheetTitleBar(::close)
            if (editPath) {
                ProjectPathEditor(chosen.orEmpty(), ::choose)
            } else {
                ProjectList(projects, chosen, filter, { filter = it }, ::choose) {
                    clearFocus()
                    editPath = true
                }
            }
        }
    }
}

@Composable
private fun ProjectList(
    projects: List<String>,
    chosen: String?,
    filter: String,
    onFilterChange: (String) -> Unit,
    onChoose: (String) -> Unit,
    onEnterPath: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val needle = filter.trim()
    val visibleProjects = remember(projects, needle) {
        projects.filter { it.contains(needle, ignoreCase = true) || it.projectDirectoryName().contains(needle, ignoreCase = true) }
    }
    val list = rememberLazyListState()
    LaunchedEffect(needle) { list.scrollToItem(0) }
    Column(Modifier.fillMaxWidth()) {
        PanelSearch("Search projects", filter, onFilterChange, Modifier.padding(horizontal = 16.dp), clearable = true)
        LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp), state = list) {
            item(key = "enter-pc-path") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(projectCorner)
                        .background(colors.surfaceVariant).clickable(role = Role.Button, onClick = onEnterPath)
                        .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Enter full PC path", style = OpenCodeTextStyles.body, modifier = Modifier.weight(1f))
                    OcIcon("edit", size = 20.dp)
                }
                Spacer(Modifier.height(12.dp))
            }
            items(visibleProjects, key = { it }) { directory ->
                val selected = directory == chosen
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(projectCorner)
                        .background(if (selected) colors.secondaryContainer else colors.surface)
                        .selectable(selected = selected, role = Role.RadioButton) { onChoose(directory) }
                        .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(directory.projectDirectoryName(), style = OpenCodeTextStyles.body,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(directory, style = OpenCodeTextStyles.footnote,
                            color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    }
                    Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                        if (selected) OcIcon("check", size = 18.dp)
                    }
                }
            }
            if (visibleProjects.isEmpty()) item {
                Text(if (needle.isEmpty()) "No recent projects" else "No matching projects",
                    Modifier.padding(20.dp), style = OpenCodeTextStyles.title3, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ProjectPathEditor(initial: String, onChoose: (String) -> Unit) {
    var path by remember(initial) { mutableStateOf(initial) }
    val valid = isAbsolutePcPath(path)
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = path,
            onValueChange = { path = it },
            label = { Text("Project path") },
            singleLine = true,
            isError = path.isNotEmpty() && !valid,
            supportingText = if (valid) null else ({ Text(if (path.startsWith('/')) "Remove the null character from the path." else "Enter a PC path starting with /.") }),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (valid) onChoose(path) }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Project path" },
            shape = projectCorner,
        )
        Button(enabled = valid, onClick = { onChoose(path) }, modifier = Modifier.heightIn(min = 48.dp), shape = projectCorner) {
            Text("Use project path")
        }
    }
}

@Composable
private fun SheetTitleBar(onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Project", Modifier.weight(1f).padding(start = 8.dp).semantics { heading() }, style = OpenCodeTextStyles.headline)
        TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Close", style = MaterialTheme.typography.labelLarge)
        }
    }
}
