package dev.remotepi

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionTreeTest {
    private val root = Session("root", piId = "pi", cwd = "/demo", live = true, busy = false)
    private val child = root.copy(id = "child", parent = root.id, parentPiId = "pi")

    @Test fun nestingFollowsLiveIdentityOnly() {
        val leaf = child.copy(id = "leaf", parent = child.id)
        val fork = child.copy(id = "fork", live = false)
        val stale = child.copy(id = "stale", parentPiId = "old")
        val sessions = listOf(leaf, child, root, fork, stale)
        assertEquals(listOf(root, fork, stale), sessionTree(sessions, emptySet()).map { it.session })
        val tree = sessionTree(sessions, setOf(root.id, child.id))
        assertEquals(listOf(root, child, leaf, fork, stale), tree.map { it.session })
        assertEquals(listOf(0, 1, 2, 0, 0), tree.map { it.depth })
    }

    @Test fun missingParentsAndCyclesStayVisible() {
        val sessions = listOf(root.copy(parent = child.id), child, child.copy(id = "extra", parent = "missing"))
        assertEquals(sessions.toSet(), sessionTree(sessions, emptySet()).map { it.session }.toSet())
    }
}
