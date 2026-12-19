/*
MIT License

Copyright (c) 2026 Anomaly

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

Upstream: android/feature/session/src/main/kotlin/ai/opencode/feature/session/SessionView.kt
Revision: 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e

See assets/licenses/OpenCode.txt for the OpenCode MIT notice.
*/
package dev.remotepi

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

internal fun Session.displayName(): String = name.ifBlank { projectName().ifEmpty { "Untitled session" } }

internal fun Session.projectName(): String = cwd.trimEnd('/').substringAfterLast('/').ifEmpty {
    if (cwd.startsWith('/')) "Root directory" else ""
}

internal data class SessionIdentity(val id: String, val piId: String) {
    fun matches(session: Session) = matches(session.identity())
    fun matches(other: SessionIdentity) = id == other.id && (piId.isBlank() || piId == other.piId)
}

private fun Session.identity() = SessionIdentity(id, piId)

private val sessionIdentitiesSaver = listSaver<List<SessionIdentity>, String>(
    save = { identities -> identities.flatMap { listOf(it.id, it.piId) } },
    restore = { ids -> ids.chunked(2).map { (id, piId) -> SessionIdentity(id, piId) } },
)

private fun UiState.navigationParent(): Session? {
    val child = current ?: return null
    if (!canOpen) return null
    return related.firstOrNull { child.isChildOf(it) }
}

internal fun UiState.conversationBack(parentEntry: SessionIdentity?): Action =
    navigationParent()?.takeIf { parentEntry?.matches(it) == true }?.let { Action.Open(it) } ?: Action.Back

private data class SessionSwitch(
    val target: SessionIdentity,
    val returnPath: List<SessionIdentity> = emptyList(),
    val returnToDrawer: Boolean = false,
)

@Composable
fun Screens(state: UiState, dispatch: (Action) -> Unit) {
    val dark = isSystemInDarkTheme()
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    RemoteTheme(dark = dark) {
        RemoteDialogHost(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            if (state.paired) {
                PairedScreens(state, dispatch)
            } else {
                var forget by remember(state.verifyAccess) { mutableStateOf(false) }
                PairingScreen(state, onForget = { forget = true }, dispatch = dispatch)
                if (forget && state.verifyAccess) ForgetDialog(dismiss = { forget = false }, dispatch = dispatch)
            }
        }
    }
}

@Composable
private fun PairedScreens(state: UiState, dispatch: (Action) -> Unit) {
    val session = state.current
    val identity = session?.identity()
    val positions = remember { mutableMapOf<Triple<String, String, String>, LazyListState>() }
    var previous by remember { mutableStateOf(identity) }
    var previousView by remember { mutableStateOf(session?.viewId) }
    // The last ID binds the saved ancestors to the conversation actually entered.
    var enteredPath by rememberSaveable(stateSaver = sessionIdentitiesSaver) { mutableStateOf(emptyList<SessionIdentity>()) }
    // Disconnect clears restoring but keeps the selection for the next automatic watch.
    val unresolvedSelection = state.restoreFrom?.takeIf { session == null && (state.restoring || !state.connected) }
        ?.let { SessionIdentity(it.live, it.pi) }
    // Keep the model's selection, which can have the first Pi ID before the saved path does.
    var pendingLinkedRestore by remember {
        mutableStateOf(unresolvedSelection?.takeIf { enteredPath.lastOrNull()?.matches(it) == true })
    }
    var sessionSwitch by remember { mutableStateOf<SessionSwitch?>(null) }
    val switched = identity != previous && (session == null || previous?.matches(session) != true)
    val resolvedLinkedRestore = session != null && pendingLinkedRestore?.matches(session) == true && sessionSwitch == null
    val returnPath = if ((!switched || resolvedLinkedRestore) &&
        session?.live == true && enteredPath.lastOrNull()?.matches(session) == true
    ) enteredPath.dropLast(1) else emptyList()
    var drawerOpen by remember { mutableStateOf(session == null) }
    var projectOpen by remember { mutableStateOf(false) }
    var projectPath by remember { mutableStateOf<String?>(null) }
    var projectEntry by remember { mutableIntStateOf(0) }
    var forget by remember { mutableStateOf(false) }

    val changedView = previousView != session?.viewId
    val transitioned = switched || changedView
    val drawer = !state.restoring && (if (transitioned) session == null else drawerOpen)
    val project = session == null || projectOpen && !transitioned
    val active = !drawer && !project && !forget
    val available = session?.live == true && state.connected && !state.restoring
    val question = state.dialog.takeIf { available }
    val canRelease = available && state.control
    val canDetails = active && available && state.ready && !state.opening && !state.dialogOpen
    val canRename = canDetails && canRelease && session?.compacting == false &&
        state.pendingPrompt == null && !state.readingImage
    val canTree = canRename && session?.busy == false
    val canModels = canTree && state.options != null
    var panel by remember(identity, session?.viewId, state.epoch, active, canDetails, canRename, canModels) {
        mutableStateOf<SessionPanel?>(null)
    }

    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val imeOpen = WindowInsets.ime.getBottom(density) > 0

    fun hideInput() {
        focus.clearFocus(force = true)
        keyboard?.hide()
    }

    fun dismissPanel() {
        panel = null
        if (state.forkPoints != null) dispatch(Action.DismissFork)
    }

    fun returnToConversation() {
        hideInput()
        drawerOpen = false
        projectOpen = false
    }

    fun showSessions() {
        hideInput()
        dismissPanel()
        drawerOpen = true
        if (state.connected) dispatch(Action.Refresh)
    }

    fun open(target: Session, path: List<SessionIdentity> = emptyList(), fromDrawer: Boolean = false) {
        if (!state.canOpen || !target.live && target.resumeBlocked) return
        hideInput()
        dismissPanel()
        drawerOpen = false
        projectOpen = false
        // Rewatching the active live row would detach it and release control.
        if (target.live && session?.live == true && target.id == session.id) return
        sessionSwitch = SessionSwitch(target.identity(), path, returnToDrawer = fromDrawer && session == null)
        dispatch(Action.Open(target))
    }

    fun showPanel(next: SessionPanel) {
        val enabled = when (next) {
            SessionPanel.Details -> canDetails
            SessionPanel.Rename -> canRename
            SessionPanel.Models -> canModels
        }
        if (!enabled) return
        hideInput()
        panel = next
        if (next == SessionPanel.Details) dispatch(Action.Details)
    }

    LaunchedEffect(
        identity, session?.viewId, session?.live, state.opening, state.error, state.connected, unresolvedSelection, sessionSwitch,
    ) {
        if (unresolvedSelection != null && unresolvedSelection == pendingLinkedRestore) return@LaunchedEffect
        if (switched && !resolvedLinkedRestore) {
            val ancestors = sessionSwitch?.takeIf { request -> session?.live == true && request.target.matches(session) }
                ?.returnPath.orEmpty()
            enteredPath = if (identity != null && ancestors.isNotEmpty()) ancestors + identity else emptyList()
            sessionSwitch = null
        } else {
            // Pin the Pi ID once a newly launched child reports it, and discard stale restored entries.
            enteredPath = if (identity != null && returnPath.isNotEmpty()) returnPath + identity else emptyList()
        }
        pendingLinkedRestore = null
        if (sessionSwitch != null && !state.opening && (state.error != null || !state.connected)) {
            if (sessionSwitch?.returnToDrawer == true) drawerOpen = true
            sessionSwitch = null
        }
        if (transitioned) {
            drawerOpen = session == null
            projectOpen = false
            projectPath = null
            forget = false
        }
        previous = identity
        previousView = session?.viewId
    }

    LaunchedEffect(identity, question?.id, state.epoch, state.control) {
        if (question != null && state.control) {
            returnToConversation()
            forget = false
        }
    }
    LaunchedEffect(active, canTree, state.forkPoints) {
        if ((!active || !canTree) && state.forkPoints != null) dispatch(Action.DismissFork)
    }

    BackHandler(enabled = session != null) {
        when {
            imeOpen -> keyboard?.hide()
            drawer -> drawerOpen = false
            panel != null || state.forkPoints != null -> dismissPanel()
            project -> returnToConversation()
            else -> when (val back = state.conversationBack(returnPath.lastOrNull())) {
                is Action.Open -> open(back.session, returnPath.dropLast(1))
                else -> {
                    enteredPath = emptyList()
                    hideInput()
                    dispatch(back)
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 300.dp || imeOpen && density.fontScale > 1.4f
        val noticeHeight = if (compact) 48.dp else 112.dp
        val supportedQuestion = question?.remote == true && when (question.kind) {
            "confirm", "select", "input", "editor" -> true
            else -> false
        }
        val answering = supportedQuestion && state.control && state.ready
        val questionSummary = when {
            question == null || answering -> null
            !supportedQuestion -> "Pending question: ${question.title}\nUse the PC to answer."
            else -> "Pending question: ${question.title}"
        }
        val notice = state.changeNotice ?: "Checking session…".takeIf { state.restoring && session == null }
        val hasNotice = !state.error.isNullOrBlank() || notice != null || questionSummary != null
        val hideHeader = imeOpen && maxHeight - (if (hasNotice) noticeHeight else 0.dp) < 220.dp
        Column(Modifier.fillMaxSize()) {
            ScreenNotices(state.error, notice, questionSummary, Modifier.heightIn(max = noticeHeight))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val background = if (drawer) Modifier.clearAndSetSemantics {} else Modifier
                if (project) {
                    if (session != null || !state.restoring) {
                        Column(background.fillMaxSize()) {
                            if (session != null) ProjectReturn(canRelease, ::returnToConversation)
                            key(projectEntry) {
                                NewSession(state, initial = projectPath, onSessions = ::showSessions) { action ->
                                    if (action !is Action.Start) dispatch(action)
                                    else if (state.canOpen) {
                                        hideInput()
                                        projectOpen = false
                                        sessionSwitch = null
                                        dispatch(action)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val view = Triple(session.id, session.piId, session.viewId)
                    key(view) {
                        val scroll = remember(view) { positions.getOrPut(view) { LazyListState() } }
                        Column(background.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (!hideHeader) {
                                val parent = state.navigationParent()
                                val parentFromEntry = parent?.takeIf { returnPath.lastOrNull()?.matches(it) == true }
                                val actions = buildList<Pair<String, () -> Unit>> {
                                    if (canRelease) add("Release" to { dispatch(Action.Release) })
                                    if (canDetails) add("Session details" to { showPanel(SessionPanel.Details) })
                                    if (canModels) add("Model" to { showPanel(SessionPanel.Models) })
                                    if (canTree) add("Tree" to { hideInput(); dispatch(Action.ForkPoints) })
                                    if (canRename) add("Rename" to { showPanel(SessionPanel.Rename) })
                                    if (parent != null) {
                                        val label = if (parentFromEntry != null) "Back to ${parent.displayName()}" else "Parent: ${parent.displayName()}"
                                        add(label to { open(parent, if (parentFromEntry != null) returnPath.dropLast(1) else emptyList()) })
                                    }
                                }
                                key(state.epoch, drawer, state.opening) {
                                    SessionHeader(
                                        session, pcHasControl = available && !state.control && session.owner == "pc",
                                        compact = compact, sessionsEnabled = !state.opening && !state.restoring &&
                                            state.pendingPrompt == null && !state.readingImage,
                                        onSessions = ::showSessions,
                                        onDetails = if (canDetails) ({ showPanel(SessionPanel.Details) }) else null,
                                        actions = actions,
                                    )
                                }
                            }
                            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                                val dockModifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()
                                    .heightIn(max = (maxHeight - 48.dp).coerceAtLeast(0.dp))
                                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                                    key(question?.id?.takeIf { state.control }) {
                                        Conversation(state, session, scroll, dispatch = { action ->
                                            if (action is Action.Open) {
                                                val child = state.related.firstOrNull {
                                                    action.session.identity().matches(it) && it.isChildOf(session)
                                                }
                                                if (child != null) open(child, returnPath + session.identity())
                                            } else dispatch(action)
                                        }, modifier = Modifier.fillMaxWidth().weight(1f))
                                    }
                                    SessionDock(
                                        state = state,
                                        session = session,
                                        compact = compact,
                                        onModels = { showPanel(SessionPanel.Models) },
                                        dispatch = dispatch,
                                        question = question.takeIf { answering },
                                        modifier = dockModifier,
                                    )
                                }
                            }
                        }
                    }
                }
                if (drawer) {
                    SessionDrawer(
                        state,
                        dismiss = { drawerOpen = false },
                        onNew = { cwd ->
                            hideInput()
                            projectEntry++
                            projectPath = cwd
                            projectOpen = true
                            drawerOpen = false
                        },
                        onForget = { hideInput(); forget = true },
                        dispatch = { action ->
                            if (action is Action.Open) open(action.session, fromDrawer = true) else dispatch(action)
                        },
                    )
                }
            }
        }
    }
    if (active) {
        val actionsState = if (!canTree && state.forkPoints != null) state.copy(forkPoints = null) else state
        SessionActions(actionsState, panel, dismiss = ::dismissPanel, dispatch = dispatch)
    }
    if (forget) ForgetDialog(dismiss = { forget = false }) { action ->
        enteredPath = emptyList()
        dispatch(action)
    }
}

@Composable
private fun ProjectReturn(hasControl: Boolean, onReturn: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (hasControl) {
            Text("You have control", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelMedium)
        }
        val button = if (hasControl) Modifier.weight(1f) else Modifier
        TextButton(onClick = onReturn, modifier = button.heightIn(min = 48.dp)) { Text("Return to session") }
    }
}

@Composable
private fun ScreenNotices(error: String?, changeNotice: String?, question: String?, modifier: Modifier) {
    val messages = listOfNotNull(error?.takeIf { it.isNotBlank() }, changeNotice, question)
    if (messages.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    key(error, changeNotice, question) {
        Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            messages.forEach { message ->
                val failure = message == error
                Text(
                    message,
                    Modifier.fillMaxWidth().background(if (failure) colors.errorContainer else colors.surfaceContainer)
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (failure) colors.onErrorContainer else colors.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
