package dev.remotepi

import android.net.Uri
import kotlinx.serialization.Serializable

@Serializable
data class Session(
    val id: String,
    val piId: String = "",
    val name: String = "",
    val cwd: String,
    val live: Boolean,
    val busy: Boolean,
    val owner: String = "",
    val parent: String = "",
    val compacting: Boolean = false,
    val viewId: String = "",
    val parentPiId: String = "",
    val resumeBlocked: Boolean = false,
) {
    internal fun draftKey(epoch: Long) = DraftKey(id, piId, viewId, if (viewId.isEmpty()) epoch else 0)
}

data class DraftKey(val live: String, val pi: String, val view: String, val legacyEpoch: Long)

@Serializable
data class ModelOptions(
    val model: String,
    val models: List<String>,
    val thinking: String,
    val levels: List<String>,
)

@Serializable
data class Command(val name: String, val source: String, val button: String = "")

@Serializable
data class Message(
    val role: String, val text: String, val entryId: String = "", val inactive: Boolean = false,
    val callId: String = "", val tool: String = "", val target: String = "",
)

@Serializable
data class Attachment(val mimeType: String, val data: String)

data class UiState(
    val paired: Boolean = false,
    val connected: Boolean = false,
    val pairing: Boolean = false,
    val verifyAccess: Boolean = false,
    val error: String? = null,
    val sessions: List<Session> = emptyList(),
    val options: ModelOptions? = null,
    val commands: List<Command> = emptyList(),
    val related: List<Session> = emptyList(),
    val current: Session? = null,
    val control: Boolean = false,
    val messages: List<Message> = emptyList(),
    val details: List<Message> = emptyList(),
    val panels: List<Message> = emptyList(),
    val tools: List<Message> = emptyList(),
    val delta: String = "",
    val ready: Boolean = false,
    val epoch: Long = 0,
    val dialog: Dialog? = null,
    val forkPoints: List<Message>? = null,
    val pendingPrompt: Long? = null,
    val uncertainSession: Pair<String, String>? = null,
    val image: Attachment? = null,
    val readingImage: Boolean = false,
    val draft: Pair<String, String>? = null,
    val draftKey: DraftKey? = current?.draftKey(epoch),
) {
    val dialogOpen get() = dialog != null
}

internal fun pairingResult(status: Int?, hasRecord: Boolean): UiState = when {
    status == 204 -> UiState(verifyAccess = true)
    status == 403 -> UiState(error = "PC refused pairing. Run remote-pi pair and scan a new code.")
    hasRecord -> UiState(verifyAccess = true, error = "No confirmation from the PC. Check Tailscale access to TCP port 8443. Select Reconnect to check this key.")
    else -> UiState(error = "Pairing failed. Run remote-pi pair and scan a new code.")
}

internal fun UiState.disconnected() = copy(
    connected = false, control = false, ready = false, pendingPrompt = null, forkPoints = null,
    uncertainSession = if (pendingPrompt != null && current != null) current.id to current.piId else uncertainSession,
)

sealed interface Action {
    data class Answer(val id: String, val epoch: Long, val text: String?) : Action
    data class Pair(val invitation: String) : Action
    data class Open(val session: Session) : Action
    data class Start(val cwd: String) : Action
    data class Attach(val uri: Uri) : Action
    data object RemoveImage : Action
    data class Edit(val text: String) : Action
    data class Child(val task: String) : Action
    data class Send(val text: String) : Action
    data object Clone : Action
    data object Reload : Action
    data object Quit : Action
    data object Compact : Action
    data object Details : Action
    data object ForkPoints : Action
    data object DismissFork : Action
    data class Navigate(val entryId: String) : Action
    data class Fork(val entryId: String) : Action
    data class Press(val command: String, val epoch: Long) : Action
    data class Model(val name: String) : Action
    data class Thinking(val level: String) : Action
    data class Rename(val name: String) : Action
    data class Steer(val text: String) : Action
    data class Queue(val text: String) : Action
    data object Forget : Action
    data object Retry : Action
    data object Refresh : Action
    data object Back : Action
    data object Take : Action
    data object Release : Action
    data object Abort : Action
}
