package dev.remotepi

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test fun sayRepliesMatchChatOnLiveUpdatesAndReconnect() {
        val session = Session("a", cwd = "/p", live = true, busy = true)
        val tools = listOf(Message("tool", "say", tool = "say"), Message("tool", "read", tool = "read"))
        val result = Message("toolResult", "say\nAnswer\nSecond line", tool = "say")
        val error = Message("toolError", "say\nRejected", tool = "say")
        val other = Message("toolResult", "say\nNot a reply", tool = "bash")
        val messages = listOf(result, result.copy(text = "say"), error, other)
        val snapshot = UiState().applyFrame(Frame("snapshot", session = session, messages = messages, tools = tools))
        val live = UiState().applyFrame(Frame("snapshot", session = session))
            .applyFrame(Frame("tools", session = session, tools = tools))
            .applyFrame(Frame("message", session = session, messages = messages))
        assertEquals(listOf(Message("assistant", "Answer\nSecond line"), error, other), live.messages)
        assertEquals(listOf(tools.last()), live.tools)
        assertEquals(snapshot.messages, live.messages)
        assertEquals(snapshot.tools, live.tools)
    }

    @Test fun reconnectRestoresActiveToolsAndRetainsFinalErrors() {
        val live = Session("a", cwd = "/p", live = true, busy = true)
        val active = listOf(Message("tool", "read"), Message("tool", "bash\npartial"))
        val restored = UiState().applyFrame(Frame("snapshot", session = live, tools = active))
        assertEquals(active, restored.tools)
        val updated = restored.applyFrame(Frame("tools", session = live, tools = active.takeLast(1)))
        assertEquals(active.takeLast(1), updated.tools)
        val failure = Message("toolError", "read\nMissing file")
        val idle = updated.applyFrame(Frame("message", session = live, messages = listOf(failure)))
            .applyFrame(Frame("idle", session = live.copy(busy = false)))
        assertTrue(idle.tools.isEmpty())
        assertEquals(listOf(failure), idle.messages)
    }

    @Test fun imageStaysWithItsOriginalPiSessionUntilAcknowledged() {
        val png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        val image = readImage(java.util.Base64.getDecoder().decode(png).inputStream())
        assertEquals(Attachment("image/png", png), image)
        val request = protocol.encodeToString(RequestFrame(1, 8, Op.prompt, text = "describe", image = image))
        assertTrue(request.contains(""""image":{"mimeType":"image/png","data":"$png"}"""))
        val session = Session("a", piId = "original", cwd = "/p", live = true, busy = false)
        val ui = UiState(current = session, image = image, pendingPrompt = 8)
        assertEquals(image, ui.applyFrame(Frame("error", id = 8)).image)
        assertEquals(image, ui.applyFrame(Frame("ack", id = 7)).image)
        assertEquals(null, ui.applyFrame(Frame("ack", id = 8)).image)
        assertEquals(null, ui.applyFrame(Frame("control", session = session.copy(piId = "fork"))).image)
        assertEquals(null, ui.applyFrame(Frame("snapshot", session = session.copy(id = "other"))).image)
        assertThrows(IllegalArgumentException::class.java) { readImage("text".byteInputStream()) }
        val oversized = byteArrayOf(-1, -40, -1) + ByteArray(4 * 1024 * 1024)
        assertThrows(IllegalArgumentException::class.java) { readImage(oversized.inputStream()) }
    }

    @Test fun reconnectRetainsOnlyTheSameView() {
        val live = Session("a", piId = "pi", cwd = "/p", live = true, busy = false, viewId = "base")
        val sent = UiState(current = live, control = true, epoch = 2, pendingPrompt = 7,
            draft = live.id to "text", image = Attachment("image/png", "fixture"))
        val lost = sent.disconnected().disconnected()
        val snapshot = Frame("snapshot", session = live.copy(name = "renamed"), epoch = 4, ready = true)
        val restored = lost.applyFrame(snapshot)
        assertFalse(restored.control)
        assertEquals(null, restored.pendingPrompt)
        assertEquals(sent.draft, restored.draft)
        assertEquals(sent.image, restored.image)
        assertEquals(live.id to live.piId, restored.uncertainSession)
        assertEquals(restored, restored.applyFrame(Frame("ack", id = 7, receipt = "dispatched")))
        for (target in listOf(live.copy(id = "other"), live.copy(piId = "fork"), live.copy(viewId = "tree"))) {
            for (kind in listOf("control", "snapshot")) {
                val pending = restored.copy(readingImage = true, pendingPrompt = 8)
                val changed = pending.applyFrame(snapshot.copy(type = kind, session = target, epoch = 5))
                if (kind == "control" && target.id != live.id) {
                    assertEquals(pending, changed)
                    continue
                }
                assertEquals(null, changed.draft)
                assertEquals(null, changed.image)
                assertFalse(changed.readingImage)
                assertEquals(null, changed.uncertainSession)
                assertEquals(null, changed.pendingPrompt)
                val edited = changed.copy(draft = target.id to "new")
                assertEquals(edited, edited.applyFrame(Frame("ack", id = 8)))
                assertEquals(edited, edited.applyFrame(Frame("error", id = 8, receipt = "rejected")))
            }
        }
        val legacy = live.copy(viewId = "")
        val old = UiState(current = legacy, epoch = 1, draft = sent.draft)
        assertEquals(null, old.applyFrame(snapshot.copy(session = legacy)).draft)
    }

    @Test fun bridgeFailureDoesNotClearInput() {
        val live = Session("a", piId = "pi", cwd = "/p", live = true, busy = false, viewId = "base")
        val sent = UiState(current = live, pendingPrompt = 7, draft = live.id to "text",
            image = Attachment("image/png", "fixture"))
        val rejected = sent.applyFrame(Frame("error", id = 7, error = "busy", receipt = "rejected"))
        assertEquals(sent.copy(pendingPrompt = null, error = "busy"), rejected)
        assertEquals(rejected, rejected.applyFrame(Frame("ack", id = 7)))
        val unknown = sent.applyFrame(Frame("error", id = 7, receipt = "unknown"))
        assertEquals(sent.draft, unknown.draft)
        assertEquals(sent.image, unknown.image)
        assertEquals(live.id to live.piId, unknown.uncertainSession)
        assertEquals(null, unknown.pendingPrompt)
        val accepted = sent.applyFrame(Frame("ack", id = 7, receipt = "dispatched"))
        assertEquals(null, accepted.draft)
        assertEquals(null, accepted.image)
    }

    @Test fun reloadSameBranchKeepsLocalInput() {
        val live = Session("a", piId = "pi", cwd = "/p", live = true, busy = false, viewId = "base")
        val before = UiState(current = live, epoch = 2, ready = true, control = true,
            draft = live.id to "text", image = Attachment("image/png", "fixture"),
            uncertainSession = live.id to live.piId)
        val reload = Frame("snapshot", session = live, epoch = 3, ready = true, control = true)
        val after = before.applyFrame(reload.copy(type = "control")).applyFrame(reload)
        assertEquals(before.copy(epoch = 3), after)
    }

    @Test fun legacyEmptyAssistantClearsPartialReply() {
        val empty = protocol.decodeFromString<Frame>(
            """{"type":"message","session":{"id":"a","cwd":"/p","live":true,"busy":true}}"""
        )
        val live = requireNotNull(empty.session)
        val idle = live.copy(busy = false)
        val stream = UiState().applyFrame(Frame("snapshot", session = live))
            .applyFrame(Frame("delta", session = live, delta = "partial"))
            .applyFrame(empty)
            .applyFrame(Frame("idle", session = idle))
        assertEquals(UiState().applyFrame(Frame("snapshot", session = idle)), stream)
    }

    @Test fun interleavedStreamMatchesSnapshot() {
        val live = Session("a", cwd = "/p", live = true, busy = true, viewId = "base")
        val snapshot = Frame("snapshot", session = live, delta = "partial")
        val tool = Message("toolResult", "result")
        val stream = UiState().applyFrame(snapshot)
            .applyFrame(Frame("message", session = live, messages = listOf(tool)))
            .applyFrame(Frame("message", session = live))
        val history = snapshot.copy(messages = listOf(tool))
        assertEquals(UiState().applyFrame(history), stream)
        val end = protocol.decodeFromString<Frame>(
            """{"type":"message","session":{"id":"a","cwd":"/p","live":true,"busy":true,"viewId":"base"},"resetDelta":true}"""
        )
        assertEquals(UiState().applyFrame(history.copy(delta = "")), stream.applyFrame(end))
    }

    @Test fun invitationRejectsOtherDestinationsAndDropsToken() {
        val secret = "a".repeat(26)
        val (pc, token) = Pc.invitation("rp1|100.64.0.1:8443|Y2VydA|$secret")
        assertEquals(secret, token)
        assertEquals("rp1|100.64.0.1:8443|Y2VydA", pc.encode())
        for (host in listOf("example.org", "100.128.0.1", "100.64.0.1@evil", "100.64.0.01", "127.0.0.1")) {
            assertThrows(IllegalArgumentException::class.java) {
                Pc.invitation("rp1|$host:8443|Y2VydA|$secret")
            }
        }
    }

    @Test fun onlyMatchingAcknowledgmentClearsDraft() {
        val session = Session("a", cwd = "/p", live = true, busy = false)
        val sent = UiState(current = session, draft = session.id to "Hello", pendingPrompt = 7)
        val blocked = sent.applyFrame(Frame("dialog", session = session, dialog = Dialog("id", "confirm", "Confirm")))
            .applyFrame(Frame("error", id = 7, error = "blocked"))
        assertTrue(blocked.dialogOpen)
        assertEquals(sent.draft, blocked.draft)
        assertEquals(null, blocked.pendingPrompt)
        assertFalse(blocked.applyFrame(Frame("dismiss", session = session)).dialogOpen)
        assertEquals(sent, sent.applyFrame(Frame("ack", id = 6)))
        assertEquals(null, sent.applyFrame(Frame("ack", id = 7)).draft)
    }

    @Test fun controlIsBoundToOneSessionAndEpoch() {
        val session = Session("active", cwd = "/project", live = true, busy = true)
        val started = UiState().applyFrame(Frame("snapshot", session = session, epoch = 4, control = true, ready = true))
        val watched = started.applyFrame(Frame("control", session = session, epoch = 5))
        assertFalse(watched.control)
        assertEquals(watched, watched.applyFrame(Frame("control", session = session, epoch = 4, control = true)))
        assertEquals(watched, watched.applyFrame(Frame("control", session = session.copy(id = "other"), epoch = 6, control = true)))
        val request = protocol.encodeToString(RequestFrame(1, 7, Op.take, session.id, watched.epoch))
        assertEquals("""{"version":1,"id":7,"op":"take","session":"active","epoch":5}""", request)
    }

    @Test fun reconnectRestoresPartialReplyWithoutDuplicatingIt() {
        val first = protocol.decodeFromString<Frame>(
            """{"type":"snapshot","session":{"id":"one","cwd":"/p","live":true,"busy":true,"updated":15},"delta":"first","control":false,"epoch":3,"ready":true}"""
        )
        val previous = UiState(control = true, messages = listOf(Message("assistant", "old")))
        val restored = previous.applyFrame(first)
        assertTrue(restored.ready)
        assertFalse(restored.control)
        val partial = restored.applyFrame(first.copy(type = "delta", delta = " part"))
        assertEquals("first part", partial.delta)
        val message = Message("assistant", "first part")
        val complete = partial.applyFrame(first.copy(type = "message", messages = listOf(message)))
        assertEquals(listOf(message), complete.messages)
        assertEquals("", complete.delta)
    }
}
