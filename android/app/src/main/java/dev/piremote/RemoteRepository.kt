package dev.piremote

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.security.cert.CertificateException
import javax.net.ssl.SSLPeerUnverifiedException

private fun Throwable.certificateFailure() =
    generateSequence(this) { it.cause }.any { it is CertificateException || it is SSLPeerUnverifiedException }

data class RemoteState(
    val host: String = "",
    val ip: String = "",
    val phase: String = "unpaired",
    val error: String = "",
    val snapshot: JSONObject? = null,
    val busy: Boolean = false,
    val discoveryError: String = ""
)

internal const val CONNECTION_LOST = "Connection lost. Check Tailscale and that the PC is online."
internal data class Draft(val text: String = "", val images: List<String> = emptyList())

class RemoteRepository(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = PairingStore(context.applicationContext)
    private val mutableState = MutableStateFlow(RemoteState(busy = true))
    val state: StateFlow<RemoteState> = mutableState.asStateFlow()
    lateinit var onRecovered: (action: String, body: JSONObject, result: JSONObject) -> Unit

    private var companion: CompanionConnection? = null
    private var visible = false
    private var closed = false
    private var selected: String? = null

    private var pairJob: Job? = null
    private var socket: WebSocket? = null
    private var opened = false
    private var revision: Long? = null
    private var reconnect: Job? = null
    private var failures = 0
    private var syncDeadline: Job? = null
    private var ackRecovery: Job? = null
    private var draftWrite: Job? = null
    private val drafts = mutableStateMapOf<String, Draft>()

    private class Pending(
        var command: PendingCommand,
        val done: ((JSONObject) -> Unit)? = null,
        val permission: String? = null
    )

    private val pending = linkedMapOf<String, Pending>()
    // A prompt may need approval. Keep its chat reachable from the workspace.
    private val busy get() = pending.isNotEmpty() &&
        (selected != null || pending.values.any { it.done != null && it.command.action != "prompt" })
    private val queries = mutableMapOf<String, (JSONObject) -> Unit>()
    private val recording = mutableSetOf<String>()

    init {
        scope.launch {
            val saved = try {
                withContext(disk) {
                    store.load()?.let { data ->
                        val pc = CompanionConnection.restore(data)
                        val entries = data.getJSONArray("pending")
                        val drafts = data.optJSONObject("drafts") ?: JSONObject()
                        val restored = drafts.keys().asSequence().associateWith { id ->
                            val draft = drafts.getJSONObject(id)
                            Draft(draft.getString("text"), chatImages(draft))
                        }
                        Triple(pc, List(entries.length()) { PendingCommand.restore(entries.get(it)) }, restored)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableState.value = RemoteState(error = "Could not read this pairing. Get a new QR from the PC.")
                null
            }
            if (saved != null) {
                val (pc, commands, restored) = saved
                companion = pc
                drafts.putAll(restored)
                if (!pc.revoked) commands.forEach { pending[it.id] = Pending(it) }
                mutableState.value = RemoteState(
                    host = pc.host, ip = pc.ip, phase = if (pc.revoked) "revoked" else "offline",
                    error = if (pc.revoked) REVOKED else "", busy = busy
                )
            } else {
                mutableState.value = state.value.copy(busy = false)
            }
            connect()
        }
    }

    fun visible(value: Boolean) {
        if (closed || visible == value) return
        visible = value
        if (value) {
            failures = 0
            connect()
        } else {
            if (draftWrite != null) companion?.let(::persist)
            disconnect()
            if (companion?.revoked == false) mutableState.value = state.value.copy(phase = "offline")
        }
    }

    fun pair(raw: String) {
        if (closed || state.value.phase != "unpaired" || state.value.busy) return
        mutableState.value = RemoteState(phase = "pairing", busy = true)
        pairJob = scope.launch {
            try {
                val pc = CompanionConnection.pair(raw)
                try {
                    save(pc, emptyList())
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    throw CompanionProtocolError("Could not save the pairing. Revoke it on the PC and try again.")
                }
                companion = pc
                failures = 0
                mutableState.value = RemoteState(host = pc.host, ip = pc.ip, phase = "offline")
                connect()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = when (e) {
                    is CompanionHttpError -> if (e.status == 403 || e.status == 409)
                        "This QR has expired, was already used, or the PC is already paired." else e.message.orEmpty()
                    is CompanionProtocolError -> e.message.orEmpty()
                    else -> if (e.certificateFailure()) "Could not verify the PC certificate." else ""
                }
                mutableState.value = RemoteState(error = error.ifBlank {
                    "Pairing failed. Check Tailscale and that the PC is online."
                })
            }
        }
    }

    fun forget() {
        if (closed || (state.value.phase == "unpaired" && state.value.busy)) return
        pairJob?.cancel()
        pairJob = null
        disconnect()
        companion = null
        selected = null
        recording.clear()
        pending.clear()
        draftWrite?.cancel()
        draftWrite = null
        drafts.clear()
        mutableState.value = RemoteState(busy = true)
        scope.launch {
            val error = try {
                withContext(disk + NonCancellable) { store.clear() }
                ""
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "Could not erase the local pairing. Revoke it on the PC."
            }
            mutableState.value = RemoteState(error = error)
        }
    }

    fun retry() {
        if (closed || !visible || companion?.revoked != false) return
        if (state.value.phase == "online" && opened) {
            sync()
        } else {
            failures = 0
            disconnect()
            connect()
        }
    }

    fun select(id: String?) {
        if (closed || selected == id) return
        selected = id
        val snapshot = state.value.snapshot
        if (companion != null) {
            val cleared = if (snapshot?.optJSONObject("chat") == null) snapshot
                else snapshot.copyFields().put("chat", JSONObject.NULL)
            mutableState.value = state.value.copy(snapshot = cleared, busy = busy)
        }
        sync()
    }

    fun clearError() {
        if (!closed) mutableState.value = state.value.copy(error = "")
    }

    fun close() {
        if (closed) return
        if (draftWrite != null) companion?.let(::persist)
        closed = true
        disconnect()
        pending.clear()
        companion = null
        scope.cancel()
    }

    internal fun draftFor(id: String) = drafts[id] ?: Draft()

    internal fun editFor(id: String, text: String, images: List<String>, replacedFrom: Int = Int.MAX_VALUE) {
        val pc = companion ?: return
        if (text.isEmpty() && images.isEmpty()) drafts.remove(id) else drafts[id] = Draft(text, images)
        // A replacement that later matches the submitted prefix is still a new draft.
        for (entry in pending.values) {
            if (entry.command.action != "prompt") continue
            val body = entry.command.body()
            if (body.getString("id") != id) continue
            val submitted = body.getString("text")
            if (replacedFrom < submitted.length || !text.startsWith(submitted)) body.put("text", "")
            body.put("images", JSONArray(chatImages(body).filter { it in images }))
            entry.command = PendingCommand.record(entry.command.id, "prompt", body)
        }
        draftWrite?.cancel()
        draftWrite = scope.launch {
            delay(200)
            persist(pc)
        }
    }

    fun command(action: String, body: JSONObject, done: (JSONObject) -> Unit) {
        if (closed) return
        val ws = socket
        val pc = companion
        if (ws == null || pc == null || state.value.phase != "online") {
            mutableState.value = state.value.copy(error = "Connect to the PC first.")
            return
        }
        if (!ACTION.matches(action)) {
            mutableState.value = state.value.copy(error = "Invalid action.")
            return
        }
        val id = UUID.randomUUID().toString()
        // Keep the original draft prefix for recovery, including whitespace around a slash command.
        val wireBody = if (action == "prompt") body.copyFields().put("text", body.getString("text").trim()) else body
        val message = JSONObject().put("type", "command").put("requestId", id)
            .put("action", action).put("body", wireBody).toString()
        if (message.encodeToByteArray().size > MAX_COMMAND_BYTES ||
            (action == "prompt" && body.getString("text").length > MAX_COMMAND_BYTES)) {
            val error = if (action == "prompt") "This message exceeds the 128 KiB limit. Your draft was kept."
                else "This action exceeds the 128 KiB limit and was not sent."
            mutableState.value = state.value.copy(error = error)
            return
        }
        if (action in READ_ACTIONS) {
            queries[id] = done
            if (!ws.send(message)) disconnected(ws, CONNECTION_LOST)
            return
        }
        if (pending.isNotEmpty() && action != "cancelCompact" && action != "permission") {
            mutableState.value = state.value.copy(error = "Wait for the current action to finish.")
            return
        }
        val permission = if (action == "permission") body.optString("request") else null
        if (permission != null && pending.values.any { it.permission == permission }) return
        recording.add(id)
        pending[id] = Pending(PendingCommand.record(id, action, body), done, permission)
        mutableState.value = state.value.copy(busy = true, error = "")
        val commands = pending.values.map { it.command }
        scope.launch {
            try {
                // A recovered ID is only reconciled, never sent again.
                save(pc, commands)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (companion === pc) {
                    recording.remove(id)
                    finishPending(id)
                    mutableState.value = state.value.copy(error = "Could not record the action; it was not sent.")
                }
                return@launch
            }
            if (companion !== pc) return@launch
            recording.remove(id)
            if (socket !== ws || !ws.send(message)) {
                finishPending(id)
                disconnected(ws, CONNECTION_LOST)
                mutableState.value = state.value.copy(error = "Connection lost before the action was sent.")
            } else {
                recoverAcks()
            }
        }
    }

    suspend fun upload(bytes: ByteArray, mime: String) = transfer { upload(bytes, mime) }
    suspend fun download(id: String) = transfer { download(id) }

    private suspend fun <T> transfer(request: suspend CompanionConnection.() -> T): T {
        val pc = companion?.takeUnless { it.revoked } ?: throw IOException("Connect to the PC first.")
        val result = try {
            pc.request()
        } catch (e: CompanionHttpError) {
            if (e.status == 403 && companion === pc) {
                revoke()
                throw IOException(REVOKED)
            }
            throw e
        }
        if (companion !== pc) throw IOException("The pairing changed during the transfer.")
        return result
    }

    private fun connect() {
        val pc = companion ?: return
        if (!visible || closed || pc.revoked || socket != null) return
        mutableState.value = state.value.copy(phase = "connecting")
        socket = pc.connect(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                scope.launch {
                    if (socket !== webSocket) return@launch
                    opened = true
                    sync()
                    recoverAcks()
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch {
                    if (socket === webSocket) receive(webSocket, text)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                scope.launch {
                    if (socket !== webSocket) return@launch
                    if (code == 4003) revoke() else disconnected(webSocket, CONNECTION_LOST)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                scope.launch {
                    if (socket !== webSocket) return@launch
                    if (response?.code == 403) revoke()
                    else disconnected(webSocket, if (t.certificateFailure())
                        "Could not verify the PC certificate. Check your pairing." else CONNECTION_LOST)
                }
            }
        })
    }

    private fun sync() {
        val ws = socket ?: return
        if (!opened) return
        val message = JSONObject().put("type", "sync").put("selected", selected ?: JSONObject.NULL)
            .put("pending", JSONArray(pending.keys.filterNot(recording::contains).take(MAX_SYNC_PENDING)))
        if (!ws.send(message.toString())) {
            disconnected(ws, CONNECTION_LOST)
            return
        }
        syncDeadline?.cancel()
        syncDeadline = scope.launch {
            delay(10_000)
            disconnected(ws, CONNECTION_LOST)
        }
    }

    private fun recoverAcks() {
        if (!opened || pending.isEmpty() || ackRecovery?.isActive == true) return
        ackRecovery = scope.launch {
            var wait = 4_000L
            while (pending.isNotEmpty()) {
                delay(wait)
                if (syncDeadline == null && pending.keys.any { it !in recording }) sync()
                wait = (wait * 2).coerceAtMost(30_000L)
            }
        }
    }

    private fun receive(ws: WebSocket, text: String) {
        val completion = try {
            val message = JSONObject(text)
            when (message.getString("type")) {
                "state" -> {
                    val next = message.revision()
                    if (revision == null || next > checkNotNull(revision)) {
                        require(message.get("demo") == companion?.demo)
                        message.getJSONArray("sessions")
                        val chat = if (message.get("chat") === JSONObject.NULL) null else message.getJSONObject("chat")
                        if (chat != null && chat.getString("id") != selected) message.put("chat", JSONObject.NULL)
                        revision = next
                        syncDeadline?.cancel()
                        syncDeadline = null
                        failures = 0
                        val current = state.value
                        mutableState.value = current.copy(
                            host = message.getString("host"), phase = "online", snapshot = message,
                            error = if (current.phase == "online") current.error else "",
                            discoveryError = (message.opt("discoveryError") as? String).orEmpty()
                        )
                    }
                    null
                }
                "patch" -> {
                    receivePatch(message)
                    null
                }
                "ack" -> acknowledge(message)
                else -> null
            }
        } catch (_: Exception) {
            disconnected(ws, "The PC sent an invalid update. Reconnecting…")
            return
        }
        completion?.invoke()
    }

    private fun receivePatch(patch: JSONObject) {
        if (syncDeadline != null) return
        val next = patch.revision()
        val current = revision
        if (current != null && next <= current) return
        if (current == null || next != current + 1) {
            sync()
            return
        }
        val snapshot = checkNotNull(state.value.snapshot)
        val id = patch.getString("id")
        val chat = if (id == selected) snapshot.optJSONObject("chat") else null
        if (id == selected && chat?.optString("id") != id) {
            sync()
            return
        }
        val updated = snapshot.copyFields().put("revision", next)
        if (patch.has("sessions")) updated.put("sessions", patch.getJSONArray("sessions"))
        if (chat != null) {
            val merged = chat.copyFields()
            val fields = patch.getJSONObject("fields")
            fields.keys().forEach { merged.put(it, fields.get(it)) }
            if (patch.has("append")) {
                val messages = merged.getJSONArray("messages")
                val append = patch.getJSONArray("append")
                merged.put("messages", JSONArray().apply {
                    for (i in 0 until messages.length()) put(messages.get(i))
                    for (i in 0 until append.length()) put(append.get(i))
                })
            }
            if (patch.has("delta")) {
                val partial = (merged.opt("partial") as? String).orEmpty()
                merged.put("partial", partial + (patch.get("delta") as String))
            }
            updated.put("chat", merged)
        }
        revision = next
        mutableState.value = state.value.copy(snapshot = updated)
    }

    private fun acknowledge(message: JSONObject): (() -> Unit)? {
        val id = message.getString("requestId")
        if (id in recording || (id !in pending && id !in queries)) return null
        val status = message.getString("status")
        if (status == "pending") return null
        val error = when (status) {
            "ok" -> ""
            "error" -> (message.opt("error") as? String).orEmpty().ifBlank { "The PC rejected the action." }
            "unknown" -> "Action outcome unknown. Check the workspace or chat before trying again."
            else -> error("Invalid acknowledgment")
        }
        val result = if (status == "ok" && message.has("result")) message.getJSONObject("result") else JSONObject()
        val entry = pending[id]
        if (status == "ok" && entry != null) {
            val action = entry.command.action
            return {
                // Apply draft changes before retiring the request in the same encrypted snapshot.
                if (action == "prompt") {
                    val body = entry.command.body()
                    val session = body.getString("id")
                    val (text, images) = draftFor(session)
                    editFor(session, text.removePrefix(body.getString("text")), images - chatImages(body).toSet())
                }
                if (entry.done != null) entry.done(result)
                else if (action != null) onRecovered(action, entry.command.body(), result)
                finishPending(id)
            }
        }
        if (entry != null) finishPending(id)
        val callback = queries.remove(id)
        if (error.isNotEmpty()) mutableState.value = state.value.copy(error = error)
        return if (status == "ok" && callback != null) ({ callback(result) }) else null
    }

    private fun finishPending(id: String) {
        if (pending.remove(id) == null) return
        companion?.let { persist(it) }
        if (pending.isEmpty()) ackRecovery?.cancel()
        mutableState.value = state.value.copy(busy = busy)
    }

    private fun revoke() {
        val pc = companion?.takeUnless { it.revoked } ?: return
        disconnect()
        val error = if (pending.isEmpty()) REVOKED else "$REVOKED Pending actions could not be confirmed."
        val info = pc.withoutCredential()
        companion = info
        pending.clear()
        recording.clear()
        mutableState.value = RemoteState(host = info.host, ip = info.ip, phase = "revoked", error = error)
        persist(info)
    }

    private fun disconnected(ws: WebSocket, error: String) {
        if (socket !== ws) return
        disconnect()
        mutableState.value = state.value.copy(phase = "offline", error = error)
        val wait = (1_000L shl failures.coerceAtMost(5)).coerceAtMost(30_000L)
        failures = (failures + 1).coerceAtMost(5)
        reconnect = scope.launch {
            delay(wait)
            reconnect = null
            connect()
        }
    }

    private fun disconnect() {
        reconnect?.cancel()
        reconnect = null
        syncDeadline?.cancel()
        syncDeadline = null
        ackRecovery?.cancel()
        ackRecovery = null
        revision = null
        opened = false
        queries.clear()
        val ws = socket
        socket = null
        ws?.cancel()
    }

    private suspend fun save(pc: CompanionConnection, commands: List<PendingCommand>) {
        draftWrite?.cancel()
        draftWrite = null
        val snapshot = drafts.toMap()
        withContext(disk + NonCancellable) { store.save(pc, commands, snapshot) }
    }

    private fun persist(pc: CompanionConnection) {
        val commands = pending.values.map { it.command }
        scope.launch {
            try {
                save(pc, commands)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (companion === pc && state.value.error.isEmpty()) {
                    mutableState.value = state.value.copy(error = "Could not update local recovery data.")
                }
            }
        }
    }

    private companion object {
        val disk = Dispatchers.IO.limitedParallelism(1)
        val ACTION = Regex("[A-Za-z]+")
        val READ_ACTIONS = setOf("changes", "tree", "resources", "paths", "usage", "models")
        const val MAX_COMMAND_BYTES = 128 * 1024
        const val MAX_SYNC_PENDING = 128
        const val REVOKED = "Pairing revoked. Get a new QR from the PC."
    }
}

private fun JSONObject.revision(): Long = when (val value = get("revision")) {
    is Int -> value.toLong()
    is Long -> value
    else -> error("Invalid revision")
}.also { require(it >= 0) }

private fun JSONObject.copyFields() = JSONObject().also { copy ->
    keys().forEach { copy.put(it, get(it)) }
}
