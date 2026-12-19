package dev.remotepi

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TranscriptProseTest {
    @get:Rule val compose = createComposeRule()
    private val session = Session("a", name = "Demo", cwd = "/work", live = true, busy = true, owner = "pc")
    private val state = UiState(paired = true, connected = true, current = session, ready = true)

    @Test fun assistantProseUsesApprovedGapForLiveAndCompletedReplies() =
        assertLiveAndCompletedProseGap(Density(1f, 1f), 12f)

    @Test fun assistantProseKeepsApprovedGapAtLargeFontScale() =
        assertLiveAndCompletedProseGap(Density(3f, 2f), 36f)

    private fun assertLiveAndCompletedProseGap(density: Density, gapPx: Float) {
        val first = "First line\nStill here"
        val rest = "\n\nNext paragraph\r\n \t\r\n\r\nLast line"
        val reply = first + rest
        val ui = mutableStateOf(state.copy(messages = listOf(Message("user", first))))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides density) { Screens(ui.value) {} }
        }
        val plain = layout(first)
        fun assertProse() {
            val prose = layout(reply)
            assertEquals(1, prose.getLineForOffset(reply.indexOf("Still here")))
            assertEquals(plain.getLineBaseline(1) - plain.getLineBaseline(0),
                prose.getLineBaseline(1) - prose.getLineBaseline(0), 0f)
            assertEquals(gapPx, prose.gap("Still here", "Next paragraph"), 0f)
            assertEquals(gapPx, prose.gap("Next paragraph", "Last line"), 0f)
        }
        compose.runOnIdle { ui.value = ui.value.applyFrame(Frame("delta", session = session, delta = first)) }
        compose.runOnIdle { ui.value = ui.value.applyFrame(Frame("delta", session = session, delta = rest)) }
        assertProse()

        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("message", session = session.copy(busy = false),
                messages = listOf(Message("assistant", reply)), resetDelta = true))
        }
        assertProse()
        assertEquals(reply, replyClip(ui.value.messages.last().text).getItemAt(0).text.toString())
    }

    @Test fun assistantProseKeepsTextBeyondSpacingBudget() {
        val reply = "A\n\n".repeat(127) + "Before\n\nStyled\n\nPlain"
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                Screens(state.copy(messages = listOf(Message("assistant", reply)))) {}
            }
        }
        val prose = layout(reply)
        assertEquals(12f, prose.gap("Before", "Styled"), 0f)
        assertTrue(prose.gap("Styled", "Plain") > 12f)
    }

    private fun layout(text: String): TextLayoutResult {
        val node = compose.onNodeWithText(text)
        assertEquals(text, node.fetchSemanticsNode().config[SemanticsProperties.Text].single().text)
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single().also { assertEquals(text, it.layoutInput.text.text) }
    }

    private fun TextLayoutResult.gap(before: String, after: String): Float {
        val text = layoutInput.text.text
        val from = getLineForOffset(text.indexOf(before))
        val to = getLineForOffset(text.indexOf(after))
        return getLineTop(to) - getLineBottom(from)
    }
}
