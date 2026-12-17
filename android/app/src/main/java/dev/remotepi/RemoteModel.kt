package dev.remotepi

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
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
    private var opening = 0L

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
        opening = 0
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
                    updates.value = state.value.copy(paired = true, verifyAccess = false, connected = true, error = null)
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

    private fun send(op: Op, session: String = state.value.current?.id.orEmpty(), text: String = "", cwd: String = "", dialog: String = "", piId: String = "") {
        if (!state.value.connected) return
        val request = RequestFrame(1, ++requestId, op, session, state.value.epoch, text, cwd,
            image = state.value.image.takeIf { op == Op.prompt }, dialog = dialog, piId = piId)
        if (op == Op.watch || op == Op.start || op == Op.resume) {
            if (opening != 0L) return
            opening = request.id
        }
        if (op == Op.prompt || op == Op.steer || op == Op.queue || op == Op.child) {
            val ui = state.value
            if (!ui.ready || !ui.control || ui.dialogOpen || ui.pendingPrompt != null) return
            if (text.isBlank() || ui.readingImage || ui.draft != (ui.current?.id to text)) return
            if (op != Op.child && ui.current?.busy != (op != Op.prompt)) return
            if (ui.image != null && op != Op.prompt) return
            updates.value = ui.copy(pendingPrompt = request.id)
        }
        // Never retry a command after a disconnect. Its effect on Pi is unknown.
        if (socket?.send(protocol.encodeToString(request) + "\n") != true) lost()
    }

    private fun attach(uri: Uri) {
        val key = state.value.current?.draftKey(state.value.epoch) ?: return
        if (state.value.readingImage || state.value.pendingPrompt != null) return
        updates.value = state.value.copy(readingImage = true)
        viewModelScope.launch {
            val image = try {
                withContext(Dispatchers.IO) {
                    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
                    val resolver = getApplication<Application>().contentResolver
                    requireNotNull(resolver.openInputStream(uri)).use { readImage(it) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            val ui = state.value
            if (!ui.readingImage || ui.draftKey != key) return@launch
            updates.value = ui.copy(readingImage = false, image = image,
                error = if (image == null) "Select a PNG or JPEG image up to 4 MiB." else null)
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
                saved.remove<String>("session")
                connection.forget()
                updates.value = UiState()
            }
            Action.Retry -> connect()
            Action.Refresh -> send(Op.list)
            Action.Back -> {
                disconnect()
                saved.remove<String>("session")
                updates.value = UiState(paired = true, sessions = state.value.sessions, draft = state.value.draft,
                    uncertainSession = state.value.uncertainSession, draftKey = state.value.draftKey)
                connect()
            }
            is Action.Open -> if (action.session.live) {
                send(Op.watch, action.session.id, piId = action.session.piId)
            } else if (!action.session.resumeBlocked) send(Op.resume, action.session.id)
            is Action.Start -> send(Op.start, cwd = action.cwd)
            is Action.Attach -> attach(action.uri)
            Action.RemoveImage -> if (state.value.pendingPrompt == null) updates.value = state.value.copy(image = null)
            is Action.Edit -> {
                val ui = state.value
                if (ui.pendingPrompt == null && ui.current != null) {
                    updates.value = ui.copy(draft = ui.current.id to action.text,
                        uncertainSession = ui.uncertainSession.takeIf { action.text.isNotEmpty() && ui.draft?.first == ui.current.id })
                }
            }
            is Action.Answer -> {
                val ui = state.value
                if (ui.control && ui.epoch == action.epoch && ui.dialog?.id == action.id) {
                    send(if (action.text == null) Op.cancelDialog else Op.answer, text = action.text.orEmpty(), dialog = action.id)
                }
            }
            is Action.Child -> send(Op.child, text = action.task)
            is Action.Send -> send(Op.prompt, text = action.text)
            Action.Clone -> send(Op.clone)
            Action.Reload -> send(Op.reload)
            Action.Quit -> send(Op.stop)
            Action.Compact -> send(Op.compact)
            Action.Details -> {
                updates.value = state.value.copy(details = emptyList())
                send(Op.details)
            }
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
                if (ui.control && ui.epoch == action.epoch && ui.current?.busy == false && !ui.dialogOpen) {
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
