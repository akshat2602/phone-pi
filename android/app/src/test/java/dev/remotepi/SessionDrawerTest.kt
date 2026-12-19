package dev.remotepi

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionDrawerTest {
    private val parent = Session(id = "parent", cwd = "/projects/demo", live = true, busy = false)
    private val child = parent.copy(id = "child", parent = parent.id)
    private val saved = parent.copy(id = "saved", live = false, resumeBlocked = true)

    @Test fun currentSnapshotReplacesRegistryRowAndRelatedChildRemainsDiscoverable() {
        val current = parent.copy(name = "Renamed", busy = true)
        val state = UiState(sessions = listOf(parent, saved), related = listOf(child), current = current)

        assertEquals(listOf(current, saved, child), state.drawerSessions())
    }

    @Test fun currentBeforeRegistryRefreshCanBeDismissedFromDrawer() {
        val state = UiState(sessions = listOf(saved), current = parent)

        assertEquals(listOf(parent, saved), state.drawerSessions())
    }

    @Test fun endedCurrentIsNotOfferedAsSavedHistory() {
        val ended = parent.copy(live = false)
        val state = UiState(sessions = listOf(parent, saved), current = ended)

        assertEquals(listOf(saved), state.drawerSessions())
    }
}
