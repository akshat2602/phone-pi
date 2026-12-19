package dev.remotepi

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal class Pc private constructor(val address: String, val certificate: String) {
    fun encode() = "rp1|$address|$certificate"

    companion object {
        private val base64Url = Regex("[A-Za-z0-9_-]+")

        fun parse(value: String): Pc {
            require(value.length <= 4096)
            val fields = value.split('|')
            require(fields.size == 3 && fields[0] == "rp1")
            val address = fields[1]
            val octets = address.substringBefore(':').split('.').map { it.toInt() }
            require(octets.size == 4 && octets[0] == 100 && octets[1] in 64..127)
            require(octets.all { it in 0..255 })
            val port = address.substringAfter(':').toInt()
            require(port in 1..65535 && address == "${octets.joinToString(".")}:$port")
            require(fields[2].matches(base64Url))
            return Pc(address, fields[2])
        }

        fun invitation(value: String): Pair<Pc, String> {
            require(value.length <= 4200)
            val token = value.substringAfterLast('|')
            require(token.length in 26..64 && token.matches(base64Url))
            return parse(value.substringBeforeLast('|')) to token
        }
    }
}

internal val protocol = Json { ignoreUnknownKeys = true }

@Serializable
internal enum class Op { list, watch, start, resume, take, release, clone, reload, stop, compact, details, button, model, thinking, rename, forkPoints, fork, navigate, child, prompt, steer, queue, abort, answer, cancelDialog }

@Serializable
internal data class RequestFrame(
    val version: Int,
    val id: Long,
    val op: Op,
    val session: String = "",
    val epoch: Long = 0,
    val text: String = "",
    val cwd: String = "",
    val image: Attachment? = null,
    val dialog: String = "",
    val piId: String = "",
)

@Serializable
internal data class Frame(
    val type: String,
    val id: Long = 0,
    val error: String = "",
    val receipt: String = "",
    val resetDelta: Boolean = false,
    val sessions: List<Session> = emptyList(),
    val session: Session? = null,
    val epoch: Long = 0,
    val control: Boolean = false,
    val ready: Boolean = false,
    val messages: List<Message> = emptyList(),
    val options: ModelOptions? = null,
    val commands: List<Command> = emptyList(),
    val panels: List<Message> = emptyList(),
    val tools: List<Message> = emptyList(),
    val delta: String = "",
    val dialog: Dialog? = null,
)

@Serializable
data class Dialog(
    val id: String, val kind: String, val title: String,
    val remote: Boolean = false, val message: String = "",
    val choices: List<String> = emptyList(), val deadline: Long = 0,
)

private fun UiState.enter(session: Session, epoch: Long): UiState {
    val key = session.draftKey(epoch)
    if (key == draftKey) return this
    return copy(
        draftKey = key, draft = null, uncertainSession = null,
        image = null, readingImage = false, pendingPrompt = null,
    )
}

internal data class SessionOpening(val request: RequestFrame, val expectedPiId: String = request.piId) {
    fun begin(ui: UiState, restoreFrom: DraftKey? = null) = ui.copy(
        opening = restoreFrom == null, restoring = restoreFrom != null, error = null,
        restoreFrom = restoreFrom ?: ui.restoreFrom,
    )

    fun matches(session: Session, current: Session?): Boolean = session.live && session.id.isNotEmpty() && when (request.op) {
        Op.watch -> session.id == request.session && (request.piId.isEmpty() || session.piId == request.piId)
        Op.resume -> session.id != current?.id && (expectedPiId.isEmpty() || session.piId == expectedPiId)
        Op.start -> session.id != current?.id
        else -> false
    }
}

private fun DraftKey.changeNotice(session: Session) = when {
    pi.isNotEmpty() && session.piId.isNotEmpty() && pi != session.piId -> "Session changed on the PC."
    view.isNotEmpty() && session.viewId.isNotEmpty() && view != session.viewId -> "View changed on the PC."
    else -> null
}

internal fun UiState.applyStreamFrame(frame: Frame, transition: SessionOpening?): UiState {
    if (transition != null && (opening || restoring) && frame.id == transition.request.id) {
        if (frame.type == "error") {
            val retained = if (restoring) leaveConversation() else this
            return retained.copy(opening = false, restoring = false, error = frame.error)
        }
        if (frame.type == "snapshot") {
            val session = requireNotNull(frame.session)
            require(transition.matches(session, current))
            val expected = restoreFrom?.takeIf { it.live == session.id }
            val noticeFrom = expected ?: draftKey?.takeIf { current == null && it.live == session.id }
            val snapshot = if (transition.request.op == Op.watch) frame.copy(control = false) else frame
            val notice = noticeFrom?.changeNotice(session) ?: changeNotice.takeIf { restoring }
            return applyFrame(snapshot).copy(
                opening = false, restoring = false, changeNotice = notice, restoreFrom = expected.takeUnless { frame.ready },
            )
        }
    }
    if (frame.type == "sessions") return applyFrame(frame)
    if (restoring) return this
    val session = frame.session
    if (session != null) {
        val active = current ?: return this
        if (active.id != session.id || frame.epoch < epoch || (!active.live && frame.type != "exit")) return this
    }
    // An unsolicited snapshot can refresh only the subscribed conversation, never finish an open.
    if (frame.type == "snapshot") {
        if (frame.id != 0L || session == null) return this
        val notice = restoreFrom?.changeNotice(session) ?: changeNotice
        return applyFrame(frame).copy(error = error, changeNotice = notice, restoreFrom = restoreFrom.takeUnless { frame.ready })
    }
    return applyFrame(frame)
}

// Pi's say extension returns the reply as a tool result. Never display its input.
private fun Message.chatMessage(): Message? {
    if (role != "toolResult" || tool != "say") return this
    val reply = if (text == "say") "" else text.removePrefix("say\n")
    return if (reply.isBlank()) null else Message("assistant", reply)
}

internal fun UiState.applyFrame(frame: Frame): UiState {
    when (frame.type) {
        "sessions" -> return copy(sessions = frame.sessions)
        "error" -> return if (frame.id == pendingPrompt) {
            copy(error = frame.error, pendingPrompt = null,
                uncertainSession = if (frame.receipt == "unknown" && current != null) current.id to current.piId else uncertainSession)
        } else if (frame.id == 0L || frame.receipt.isEmpty()) copy(error = frame.error) else this
        "snapshot" -> return enter(requireNotNull(frame.session), frame.epoch).copy(
            details = emptyList(), panels = frame.panels, options = frame.options, commands = frame.commands, related = frame.sessions,
            current = frame.session, messages = frame.messages.mapNotNull(Message::chatMessage),
            tools = frame.tools.filterNot { it.tool == "say" }, delta = frame.delta,
            epoch = frame.epoch, control = frame.control, ready = frame.ready,
            error = null, dialog = frame.dialog, forkPoints = null,
        )
        "ack" -> return if (frame.id == pendingPrompt) {
            copy(error = null, draft = null, image = null, pendingPrompt = null, uncertainSession = null)
        } else this
    }
    val session = frame.session ?: return this
    val active = current ?: return this
    if (active.id != session.id || frame.epoch < epoch) return this
    val changedView = active.piId != session.piId || active.viewId != session.viewId
    val next = enter(session, frame.epoch).copy(
        current = session, epoch = frame.epoch, control = frame.control, ready = ready && !changedView,
        forkPoints = forkPoints?.takeIf { frame.control && frame.epoch == epoch && !session.busy && !changedView },
    )
    return when (frame.type) {
        "forkPoints" -> if (frame.control && !session.busy) next.copy(forkPoints = frame.messages) else next
        "options" -> next.copy(options = frame.options)
        "related" -> next.copy(related = frame.sessions)
        "details" -> next.copy(details = frame.messages)
        "panels" -> next.copy(panels = frame.panels)
        "tools" -> next.copy(tools = frame.tools.filterNot { it.tool == "say" })
        "idle" -> next.copy(tools = emptyList())
        "delta" -> next.copy(delta = delta + frame.delta)
        "message" -> {
            val legacyEmpty = session.viewId.isEmpty() && frame.messages.isEmpty()
            val reset = legacyEmpty || frame.resetDelta || frame.messages.any { it.role == "assistant" }
            next.copy(messages = messages + frame.messages.mapNotNull(Message::chatMessage), delta = if (reset) "" else delta)
        }
        "dialog" -> next.copy(dialog = frame.dialog, forkPoints = null)
        "dismiss" -> next.copy(dialog = null)
        "exit" -> next.disconnected().copy(connected = connected, opening = opening, panels = emptyList(),
            tools = emptyList(), readingImage = false, dialog = null, restoreFrom = null, error = frame.error.ifBlank { null })
        "control" -> next.copy(error = null)
        else -> next
    }
}
