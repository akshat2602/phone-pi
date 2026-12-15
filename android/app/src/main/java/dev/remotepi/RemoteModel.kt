package dev.remotepi

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    private val updates = MutableStateFlow(UiState(paired = connection.paired()))
    val state = updates.asStateFlow()
    private var socket: WebSocket? = null
    private var foreground = false
    private var generation = 0L
    private var requestId = 0L
    private var retry: Job? = null
    private var backoff = 1000L
    private var pairing = false
    private var opening = 0L

    fun start() {
        if (foreground) return
        foreground = true
        if (state.value.paired) connect()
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
        opening = 0
        updates.value = state.value.copy(connected = false, control = false, ready = false, pendingPrompt = null, forkPoints = null)
    }

    private fun lost(revoked: Boolean = false) {
        disconnect()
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
        if (!foreground || !state.value.paired) return
        disconnect()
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
                    updates.value = state.value.copy(connected = true, error = null)
                    val selected = saved.get<String>("session")
                    if (selected == null) send(Op.list) else send(Op.watch, selected)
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
                    if (frame.type == "snapshot") saved["session"] = frame.session?.id
                    if (frame.id != 0L && frame.id == opening) {
                        opening = 0
                        if (frame.type == "error") {
                            saved.remove<String>("session")
                            updates.value = UiState(paired = true, connected = true)
                            send(Op.list)
                        }
                    }
                    updates.value = state.value.applyFrame(frame)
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

    private fun send(op: Op, session: String = state.value.current?.id.orEmpty(), text: String = "", cwd: String = "") {
        if (!state.value.connected) return
        val request = RequestFrame(1, ++requestId, op, session, state.value.epoch, text, cwd)
        if (op == Op.watch || op == Op.start || op == Op.resume) {
            if (opening != 0L) return
            opening = request.id
        }
        if (op == Op.prompt || op == Op.steer || op == Op.queue) {
            val ui = state.value
            if (!ui.ready || !ui.control || ui.dialogOpen || ui.pendingPrompt != null) return
            if (text.isBlank() || ui.current?.busy != (op != Op.prompt)) return
            updates.value = ui.copy(pendingPrompt = request.id)
        }
        // Never retry a command after a disconnect. Its effect on Pi is unknown.
        if (socket?.send(protocol.encodeToString(request) + "\n") != true) lost()
    }

    private fun pair(invitation: String) {
        if (pairing || state.value.paired) return
        pairing = true
        viewModelScope.launch {
            try {
                connection.pair(invitation) { code -> updates.value = UiState(pendingFingerprint = code) }
                updates.value = UiState(paired = true)
                connect()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                updates.value = UiState(error = "Pairing failed. Check Tailscale and request a new invitation.")
            } finally {
                pairing = false
            }
        }
    }

    fun dispatch(action: Action) {
        when (action) {
            is Action.Pair -> pair(action.invitation)
            Action.Forget -> {
                disconnect()
                saved.remove<String>("session")
                connection.forget()
                updates.value = UiState()
            }
            Action.Retry -> connect()
            Action.Refresh -> send(Op.list)
            Action.Back -> {
                disconnect()
                saved.remove<String>("session")
                updates.value = UiState(paired = true, sessions = state.value.sessions, draft = state.value.draft)
                connect()
            }
            is Action.Open -> send(if (action.session.live) Op.watch else Op.resume, action.session.id)
            is Action.Start -> send(Op.start, cwd = action.cwd)
            is Action.Edit -> {
                val ui = state.value
                if (ui.pendingPrompt == null && ui.current != null) {
                    updates.value = ui.copy(draft = ui.current.id to action.text)
                }
            }
            is Action.Send -> send(Op.prompt, text = action.text)
            Action.ForkPoints -> send(Op.forkPoints)
            Action.DismissFork -> updates.value = state.value.copy(forkPoints = null)
            is Action.Fork -> {
                if (state.value.forkPoints?.any { it.entryId == action.entryId } == true) {
                    updates.value = state.value.copy(forkPoints = null)
                    send(Op.fork, text = action.entryId)
                }
            }
            is Action.Rename -> send(Op.rename, text = action.name)
            is Action.Steer -> send(Op.steer, text = action.text)
            is Action.Queue -> send(Op.queue, text = action.text)
            Action.Abort -> send(Op.abort)
            Action.Take -> send(Op.take)
            Action.Release -> send(Op.release)
        }
    }
}
