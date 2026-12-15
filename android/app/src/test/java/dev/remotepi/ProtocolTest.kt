package dev.remotepi

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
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
