package dev.remotepi

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreensNavigationTest {
    private val parent = Session("parent", piId = "pi-parent", cwd = "/work", live = true, busy = false)
    private val child = Session("child", piId = "pi-child", cwd = "/work", live = true, busy = false,
        parent = parent.id, parentPiId = parent.piId)
    private val parentEntry = SessionIdentity(parent.id, parent.piId)
    private val state = UiState(paired = true, connected = true, current = child, related = listOf(parent))

    @Test fun conversationBackUsesParentOnlyWhenEnteredThroughIt() {
        assertEquals(Action.Open(parent), state.conversationBack(parentEntry))
        assertEquals(Action.Back, state.conversationBack(null))
        assertEquals(Action.Back, state.conversationBack(SessionIdentity("other", "pi-other")))
    }

    @Test fun conversationBackRejectsStaleOrUnavailableParent() {
        val changedParent = parent.copy(piId = "replaced")
        val cases = listOf(
            state.copy(related = listOf(changedParent)),
            state.copy(current = child.copy(parentPiId = changedParent.piId), related = listOf(changedParent)),
            state.copy(related = listOf(parent.copy(live = false))),
            state.copy(current = child.copy(live = false)),
            state.copy(connected = false),
            state.copy(restoring = true),
            state.copy(opening = true),
            state.copy(pendingPrompt = 1),
            state.copy(readingImage = true),
        )
        cases.forEach { assertEquals(Action.Back, it.conversationBack(parentEntry)) }
    }
}
