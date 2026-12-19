package dev.remotepi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptTest {
    @Test fun hasLiveReplyRequiresCurrentRunningSession() {
        val running = Session("live", cwd = "/work", live = true, busy = true)
        val connected = UiState(connected = true, ready = true, current = running, delta = "Received text")
        assertTrue(connected.hasLiveReply(running))
        assertFalse(connected.copy(restoring = true).hasLiveReply(running))
        assertFalse(connected.copy(connected = false).hasLiveReply(running))
        assertFalse(connected.copy(ready = false).hasLiveReply(running))
        assertFalse(connected.hasLiveReply(running.copy(live = false)))
        assertFalse(connected.hasLiveReply(running.copy(busy = false)))
        assertFalse(connected.hasLiveReply(running.copy(compacting = true)))
    }

    @Test fun appendedReplyStartIgnoresRestoredUnchangedReplacedAndSettledText() {
        assertEquals(0, appendedReplyStart("", "Real first chunk", wasCurrent = true, live = true))
        assertEquals(6, appendedReplyStart("First ", "First next", wasCurrent = true, live = true))
        assertNull(appendedReplyStart("First", "First", wasCurrent = true, live = true))
        assertNull(appendedReplyStart("First", "Other", wasCurrent = true, live = true))
        assertNull(appendedReplyStart("First", "First restored", wasCurrent = false, live = true))
        assertNull(appendedReplyStart("First", "First done", wasCurrent = true, live = false))
    }

    @Test fun transcriptGroupsOnlyCombinesConsecutiveSuccessfulCalls() {
        val reads = listOf(Message("toolResult", "", tool = "read", target = "State.kt", callId = "one"),
            Message("toolResult", "read\nSecond read", target = "State.kt", callId = "two"))
        val messages = reads + Message("toolError", "Failed read", tool = "read") + reads +
            Message("toolResult", "", tool = "bash") + Message("assistant", "Finished") + reads
        assertEquals(listOf(0..1, 2..2, 3..4, 5..5, 6..6, 7..8), transcriptGroups(messages))
    }

    @Test fun toolOutputSeparatesExactEnvelopesAndKeepsClaimsInert() {
        val text = "All tests passed\u001b[31m\u202e\n--- a/file\n+++ b/file\n+literal"
        val message = Message("toolError", "edit\n$text", tool = "edit", target = "file\u202e\n")
        assertEquals("Edit file · file\\u202e\\u000a", toolTitle(message))
        assertEquals("All tests passed\\u001b[31m\\u202e\n--- a/file\n+++ b/file\n+literal", toolOutputPages(message).single())
        assertEquals("Error with no header", toolOutputPages(Message("toolError", "Error with no header", tool = "edit")).single())
        assertTrue(toolOutput(Message("toolResult", "read", tool = "read")).isEmpty)
    }

    @Test fun toolOutputRecognizesLegacyNamesWithoutConsumingUnknownFirstLines() {
        for ((name, title) in listOf("read" to "Read file", "bash" to "Run command")) {
            val message = Message("toolResult", "$name\n  body\t\n")
            assertEquals(title, toolTitle(message))
            assertEquals("  body\t\n", toolOutputPages(message).single())
            assertTrue(toolOutput(message.copy(text = name)).isEmpty)
        }
        for (text in listOf("read more\n  body\n", "Bash\n  body\n", "exit 0\n  body\n", "unlisted\n  body\n")) {
            val message = Message("toolResult", text)
            assertEquals("Tool output", toolTitle(message))
            assertEquals(text, toolOutputPages(message).single())
        }
        assertEquals("read\n  body", toolOutputPages(Message("toolResult", "read\n  body", tool = "bash")).single())
    }

    @Test fun toolOutputPagesPreserveBothEndsOfLongResults() {
        val body = "  first\n" + "\t${"log data ".repeat(6)}\n".repeat(161) + "last  "
        assertTrue(body.length > 8192)
        assertTrue(body.lineSequence().count() > 160)
        val pages = toolOutputPages(Message("toolResult", "bash\n$body", tool = "bash"))
        assertTrue(pages.first().startsWith("  first\n"))
        assertTrue(pages.last().endsWith("last  "))
        assertEquals(body, pages.joinToString(""))
        assertTrue(pages.all { it.length <= 1024 && it.lineSequence().count() <= 40 })

        val manyShortLines = "\n".repeat(161)
        val shortLinePages = toolOutputPages(Message("toolResult", manyShortLines))
        assertEquals(manyShortLines, shortLinePages.joinToString(""))
        assertTrue(shortLinePages.all { it.lineSequence().count() <= 40 })
    }

    @Test fun toolOutputPagesBoundSingleLineAfterEscapingWithoutSplittingSurrogates() {
        val prefix = "a".repeat(1023)
        val glyph = "\uD83D\uDE00"
        val body = "$prefix$glyph" + "\u001b".repeat(10_000) + "\u202e  last"
        val pages = toolOutputPages(Message("toolResult", body))
        assertEquals(prefix, pages.first())
        assertTrue(pages[1].startsWith(glyph))
        assertTrue(pages.all { it.length <= 1024 && !it.first().isLowSurrogate() && !it.last().isHighSurrogate() })
        assertEquals("$prefix$glyph" + "\\u001b".repeat(10_000) + "\\u202e  last", pages.joinToString(""))
    }

    private fun toolOutputPages(message: Message): List<String> =
        toolOutput(message).let { output -> output.pages().map(output::pageText) }

    @Test fun questionAnswerErrorChecksTextAgainstRequestBounds() {
        assertNull(questionAnswerError("input", ""))
        assertEquals("Enter one line.", questionAnswerError("input", "first\r\nsecond"))
        assertNull(questionAnswerError("editor", "first\nsecond"))
        assertEquals("Remove the null character.", questionAnswerError("editor", "\u0000"))
        assertNull(questionAnswerError("editor", "é".repeat(32_768)))
        assertEquals("Answer is too long.", questionAnswerError("editor", "é".repeat(32_769)))
    }
}
