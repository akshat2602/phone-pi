package dev.remotepi

import android.app.Application
import android.content.ContentResolver
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

class RemoteModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val connection = Connection(app)
    private val updates = MutableStateFlow(UiState(verifyAccess = connection.hasRecord()))
    val state = updates.asStateFlow()
    private var socket: WebSocket? = null
    private var foreground = false
    private var generation = 0L
    private var requestId = 0L
    private var retry: Job? = null
    private var backoff = 1000L
    private var opening: SessionOpening? = null
    private var imageRead: Job? = null

    fun start() {
        if (foreground) return
        foreground = true
        if (state.value.paired || state.value.verifyAccess) connect()
    }

    fun stop() {
        foreground = false
        disconnect()
    }

    override fun onCleared() = stop()

    private fun disconnect() {
        generation++
        retry?.cancel()
        socket?.cancel()
        socket = null
        opening = null
        updates.value = state.value.disconnected()
    }

    private fun lost(revoked: Boolean = false) {
        disconnect()
        if (state.value.verifyAccess) {
            updates.value = state.value.copy(error = if (revoked)
                "PC denied access. Select Forget PC and scan a new code."
            else "Cannot reach the PC. Check Tailscale access to TCP port 8443 and select Reconnect.")
            return
        }
        updates.value = state.value.copy(error = if (revoked) "PC denied access. Check pairing." else "Connection lost. Check Tailscale.")
        if (!revoked && foreground) {
            retry = viewModelScope.launch {
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(30000)
                connect()
            }
        }
    }

    private fun connect() {
        if (!foreground || !(state.value.paired || state.value.verifyAccess)) return
        disconnect()
        if (state.value.verifyAccess) updates.value = state.value.copy(error = null)
        val attempt = generation
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                viewModelScope.launch {
                    if (generation != attempt) {
                        webSocket.cancel()
                        return@launch
                    }
                    socket = webSocket
                    backoff = 1000L
                    val connected = state.value.copy(paired = true, verifyAccess = false, connected = true, error = null)
                    val selected = connected.restoreFrom ?: saved.get<String>("session")?.let {
                        DraftKey(it, saved.get<String>("sessionPi").orEmpty(), saved.get<String>("sessionView").orEmpty(), 0)
                    }
                    if (selected == null) {
                        updates.value = connected
                        send(Op.list)
                    } else open(Op.watch, selected.live, restoreFrom = selected, ui = connected)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = runCatching { protocol.decodeFromString<Frame>(text) }.getOrNull()
                viewModelScope.launch {
                    if (generation != attempt) return@launch
                    if (frame == null || (frame.type == "snapshot" && frame.session == null)) {
                        lost()
                        return@launch
                    }
                    val before = state.value
                    val next = try {
                        before.applyStreamFrame(frame, opening)
                    } catch (_: IllegalArgumentException) {
                        lost()
                        return@launch
                    }
                    if (next === before) return@launch
                    if (!next.opening && !next.restoring) opening = null
                    // Keep the expected identity across process death until restoration is ready.
                    if (frame.type == "snapshot" && next.restoreFrom == null) rememberSelection(next.current)
                    if (frame.type == "exit") rememberSelection(null)
                    updates.value = next
                    if (before.restoring && !next.restoring && next.current == null) {
                        rememberSelection(null)
                        send(Op.list)
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                viewModelScope.launch { if (generation == attempt) lost() }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                viewModelScope.launch { if (generation == attempt) lost(response?.code == 403) }
            }
        }
        viewModelScope.launch {
            try {
                val ws = connection.connect(listener)
                if (generation == attempt) socket = ws else ws.cancel()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation == attempt) lost()
            }
        }
    }

    private fun rememberSelection(session: Session?) {
        if (session == null) {
            saved.remove<String>("session")
            saved.remove<String>("sessionPi")
            saved.remove<String>("sessionView")
        } else {
            saved["session"] = session.id
            saved["sessionPi"] = session.piId
            saved["sessionView"] = session.viewId
        }
    }

    private fun open(
        op: Op, session: String = "", cwd: String = "", piId: String = "",
        restoreFrom: DraftKey? = null, ui: UiState = state.value,
    ) {
        if (restoreFrom == null && !ui.canOpen) return
        val request = RequestFrame(1, ++requestId, op, session = session, cwd = cwd, piId = piId.takeIf { op == Op.watch }.orEmpty())
        val transition = SessionOpening(request, expectedPiId = piId)
        opening = transition
        updates.value = transition.begin(ui, restoreFrom)
        transmit(request)
    }

    private fun send(op: Op, text: String = "", dialog: String = "") {
        val ui = state.value
        if (!ui.connected) return
        if (op == Op.list) {
            transmit(RequestFrame(1, ++requestId, op))
            return
        }
        val session = ui.current ?: return
        if (!session.live || ui.opening || ui.restoring) return
        when (op) {
            Op.take -> if (ui.control) return
            Op.release -> if (!ui.control) return
            Op.details -> if (!ui.ready) return
            else -> if (!ui.control || !ui.ready) return
        }
        val input = op == Op.prompt || op == Op.steer || op == Op.queue || op == Op.child
        if (input) {
            if (session.compacting || ui.dialogOpen || ui.pendingPrompt != null || ui.readingImage) return
            if (text.isBlank() || ui.draft != (session.id to text)) return
            if (op != Op.child && session.busy != (op != Op.prompt)) return
            if (ui.image != null && op != Op.prompt) return
        }
        val request = RequestFrame(1, ++requestId, op, session.id, ui.epoch, text,
            image = ui.image.takeIf { op == Op.prompt }, dialog = dialog)
        if (input) updates.value = ui.copy(pendingPrompt = request.id)
        if (op == Op.details) updates.value = ui.copy(details = emptyList())
        transmit(request)
    }

    private fun transmit(request: RequestFrame) {
        // Never retry a command after a disconnect. Its effect on Pi is unknown.
        if (socket?.send(protocol.encodeToString(request) + "\n") != true) lost()
    }

    private fun attach(action: Action.Attach) {
        updates.value = state.value.beginImageRead(action.draftKey) ?: return
        imageRead?.cancel()
        imageRead = viewModelScope.launch {
            val image = try {
                withContext(Dispatchers.IO) {
                    require(action.uri.scheme == ContentResolver.SCHEME_CONTENT)
                    val resolver = getApplication<Application>().contentResolver
                    requireNotNull(resolver.openInputStream(action.uri)).use { readImage(it) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            updates.value = state.value.finishImageRead(action.draftKey, image)
        }
    }

    private fun pair(invitation: String) {
        if (state.value.pairing || state.value.paired || state.value.verifyAccess) return
        updates.value = UiState(pairing = true)
        viewModelScope.launch {
            val status = try {
                connection.pair(invitation)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            updates.value = pairingResult(status, connection.hasRecord())
            if (status == 204) connect()
        }
    }

    fun dispatch(action: Action) {
        when (action) {
            is Action.Pair -> pair(action.invitation)
            Action.Forget -> {
                disconnect()
                imageRead?.cancel()
                rememberSelection(null)
                connection.forget()
                updates.value = UiState()
            }
            Action.Retry -> if (!state.value.connected) connect()
            Action.Refresh -> send(Op.list)
            Action.Back -> {
                disconnect()
                imageRead?.cancel()
                rememberSelection(null)
                updates.value = state.value.leaveConversation()
                connect()
            }
            is Action.Open -> {
                val target = action.session
                val current = state.value.current
                if (target.live) {
                    if (current?.live != true || current.id != target.id || target.piId.isNotEmpty() && current.piId != target.piId) {
                        open(Op.watch, target.id, piId = target.piId)
                    }
                } else if (!target.resumeBlocked) open(Op.resume, target.id, piId = target.piId)
            }
            is Action.Start -> open(Op.start, cwd = action.cwd)
            is Action.Attach -> attach(action)
            Action.RemoveImage -> {
                val ui = state.value
                if (ui.current != null && !ui.opening && !ui.restoring && ui.pendingPrompt == null && !ui.readingImage) {
                    updates.value = ui.copy(image = null)
                }
            }
            is Action.Edit -> {
                val ui = state.value
                val session = ui.current
                if (session?.live == true && !session.compacting && ui.canOpen && ui.ready && ui.control && !ui.dialogOpen) {
                    updates.value = ui.copy(draft = session.id to action.text,
                        uncertainSession = ui.uncertainSession.takeIf { action.text.isNotEmpty() && ui.draft?.first == session.id })
                }
            }
            is Action.Answer -> if (state.value.canAnswer(action)) {
                send(if (action.text == null) Op.cancelDialog else Op.answer, text = action.text.orEmpty(), dialog = action.id)
            }
            is Action.Child -> send(Op.child, text = action.task)
            is Action.Send -> send(Op.prompt, text = action.text)
            Action.Clone -> send(Op.clone)
            Action.Reload -> send(Op.reload)
            Action.Quit -> send(Op.stop)
            Action.Compact -> send(Op.compact)
            Action.Details -> send(Op.details)
            Action.ForkPoints -> send(Op.forkPoints)
            Action.DismissFork -> updates.value = state.value.copy(forkPoints = null)
            is Action.Navigate -> {
                if (state.value.forkPoints?.any { it.entryId == action.entryId && it.role == "assistant" } == true) {
                    updates.value = state.value.copy(forkPoints = null)
                    send(Op.navigate, text = action.entryId)
                }
            }
            is Action.Fork -> {
                if (state.value.forkPoints?.any { !it.inactive && it.entryId == action.entryId } == true) {
                    updates.value = state.value.copy(forkPoints = null)
                    send(Op.fork, text = action.entryId)
                }
            }
            is Action.Press -> {
                val ui = state.value
                if (ui.epoch == action.epoch && ui.current?.busy == false && !ui.dialogOpen &&
                    ui.commands.any { it.name == action.command && it.source == "extension" && it.button.isNotBlank() }) {
                    send(Op.button, text = action.command)
                }
            }
            is Action.Model -> send(Op.model, text = action.name)
            is Action.Thinking -> send(Op.thinking, text = action.level)
            is Action.Rename -> send(Op.rename, text = action.name)
            is Action.Steer -> send(Op.steer, text = action.text)
            is Action.Queue -> send(Op.queue, text = action.text)
            Action.Abort -> send(Op.abort)
            Action.Take -> send(Op.take)
            Action.Release -> send(Op.release)
        }
    }
}
