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
    if (current?.id != session.id || frame.epoch < epoch) return this
    val next = enter(session, frame.epoch).copy(
        current = session, epoch = frame.epoch, control = frame.control,
        forkPoints = forkPoints?.takeIf { frame.control && frame.epoch == epoch && !session.busy },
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
        "exit" -> next.disconnected().copy(connected = connected, panels = emptyList(), tools = emptyList(),
            error = frame.error.ifBlank { null })
        "control" -> next.copy(error = null)
        else -> next
    }
}
