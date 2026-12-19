package dev.remotepi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionLifecycleTest {
    private val parent = Session("parent", piId = "pi-parent", viewId = "view-parent", cwd = "/project", live = true, busy = false)
    private val child = parent.copy(id = "child", piId = "pi-child", viewId = "view-child", parent = parent.id)
    private val image = Attachment("image/png", "fixture")
    private val active = UiState(paired = true, connected = true, current = parent, ready = true, control = true,
        epoch = 3, draft = parent.id to "Check the limits", image = image)

    @Test fun failedWatchStartAndResumeKeepTheOriginalController() {
        for (op in listOf(Op.watch, Op.start, Op.resume)) {
            val transition = SessionOpening(RequestFrame(1, 10, op, session = child.id))
            val pending = transition.begin(active)
            assertTrue(pending.opening)
            assertFalse(pending.canOpen)
            assertTrue(pending.control)
            assertEquals(parent, pending.current)
            val unrelated = Frame("snapshot", id = 9, session = child, epoch = 7, control = true)
            assertSame(pending, pending.applyStreamFrame(unrelated, transition))
            assertSame(pending, pending.applyStreamFrame(unrelated.copy(id = 0), transition))
            val reload = Frame("snapshot", session = parent, epoch = 3, control = true, ready = true, delta = "Partial")
            assertTrue(pending.applyStreamFrame(reload, transition).opening)

            val rejected = pending.applyStreamFrame(Frame("error", id = 10, error = "Unavailable"), transition)
            val late = rejected.applyStreamFrame(reload, null).applyStreamFrame(Frame("sessions", sessions = listOf(parent)), null)
            assertFalse(late.opening)
            assertTrue(late.canOpen)
            assertTrue(late.control)
            assertTrue(late.ready)
            assertEquals(parent, late.current)
            assertEquals(active.draft, late.draft)
            assertEquals(image, late.image)
            assertEquals("Unavailable", late.error)
            assertEquals("Partial", late.delta)
        }
    }

    @Test fun onlyMatchingOpenResponseSwitchesConversation() {
        for (op in listOf(Op.watch, Op.start, Op.resume)) {
            val request = RequestFrame(1, 10, op, session = if (op == Op.watch) child.id else "")
            val transition = SessionOpening(request)
            val pending = transition.begin(active)
            val response = Frame("snapshot", id = request.id, session = child, epoch = 1, control = op != Op.watch)
            val opened = pending.applyStreamFrame(response, transition)
            assertFalse(opened.opening)
            assertFalse(opened.restoring)
            assertEquals(child, opened.current)
            assertEquals(op != Op.watch, opened.control)
            assertFalse(opened.ready)
            assertNull(opened.draft)
            assertNull(opened.image)
            assertSame(opened, opened.applyStreamFrame(Frame("snapshot", session = parent, epoch = 9, control = true), null))
            assertSame(opened, opened.applyStreamFrame(response, null))
        }
    }

    @Test fun mismatchedWatchAndResumeTargetsAreNotAccepted() {
        val watch = SessionOpening(RequestFrame(1, 10, Op.watch, session = child.id, piId = child.piId))
        val resume = SessionOpening(RequestFrame(1, 11, Op.resume, session = "saved"), expectedPiId = child.piId)
        for (transition in listOf(watch, resume)) {
            assertThrows(IllegalArgumentException::class.java) {
                transition.begin(active).applyStreamFrame(
                    Frame("snapshot", id = transition.request.id, session = child.copy(piId = "wrong")), transition,
                )
            }
        }
    }

    @Test fun backAndReopenKeepUncertainTextAndImageOnlyInTheSameView() {
        val sent = active.copy(pendingPrompt = 7)
        assertFalse(sent.canOpen)
        assertFalse(active.copy(readingImage = true).canOpen)
        val sessions = sent.disconnected().leaveConversation().copy(connected = true)
        assertNull(sessions.current)
        assertFalse(sessions.control)
        val transition = SessionOpening(RequestFrame(1, 11, Op.watch, session = parent.id))
        val pending = transition.begin(sessions)
        val response = Frame("snapshot", id = 11, session = parent, ready = true, epoch = 5)
        val same = pending.applyStreamFrame(response, transition)
        assertEquals(sent.draft, same.draft)
        assertEquals(image, same.image)
        assertEquals(parent.id to parent.piId, same.uncertainSession)
        assertNull(same.pendingPrompt)
        assertSame(same, same.applyStreamFrame(Frame("ack", id = 7, receipt = "dispatched"), null))
        val changed = pending.applyStreamFrame(response.copy(session = parent.copy(viewId = "different")), transition)
        assertNull(changed.draft)
        assertNull(changed.image)
        assertNull(changed.uncertainSession)
        assertEquals("View changed on the PC.", changed.changeNotice)
    }

    @Test fun reconnectWaitsForRequestedSnapshotAndIdentifiesChangedPiOrView() {
        val transition = SessionOpening(RequestFrame(1, 13, Op.watch, session = parent.id))
        val waiting = transition.begin(active.copy(pendingPrompt = 7).disconnected().copy(connected = true), active.draftKey)
        assertTrue(waiting.restoring)
        assertFalse(waiting.canOpen)
        assertFalse(waiting.control)
        assertFalse(waiting.ready)
        val restored = Frame("snapshot", id = 13, session = parent, epoch = 5, ready = true, control = true, delta = "Fresh")
        assertSame(waiting, waiting.applyStreamFrame(restored.copy(id = 0), transition))
        assertSame(waiting, waiting.applyStreamFrame(restored.copy(type = "delta", id = 0), transition))
        for ((session, notice) in listOf(
            parent to null,
            parent.copy(piId = "new-pi", viewId = "new-view") to "Session changed on the PC.",
            parent.copy(viewId = "new-view") to "View changed on the PC.",
        )) {
            val ui = waiting.applyStreamFrame(restored.copy(session = session), transition)
            assertFalse(ui.restoring)
            assertFalse(ui.control)
            assertEquals("Fresh", ui.delta)
            assertEquals(notice, ui.changeNotice)
            assertEquals(active.draft.takeIf { notice == null }, ui.draft)
            assertEquals(image.takeIf { notice == null }, ui.image)
        }
        val missing = waiting.applyStreamFrame(Frame("error", id = 13, error = "Not found"), transition)
        assertFalse(missing.restoring)
        assertNull(missing.current)
        assertNull(missing.restoreFrom)
        assertEquals("Not found", missing.error)
        assertTrue(missing.canOpen)
    }

    @Test fun rejectedOpenKeepsTheRestoringIdentityUntilTheReadySnapshot() {
        val savedIdentity = DraftKey(parent.id, parent.piId, parent.viewId, 0)
        val transition = SessionOpening(RequestFrame(1, 13, Op.watch, session = savedIdentity.live))
        val initial = Frame("snapshot", id = 13, session = parent, epoch = 4, ready = false)
        val other = SessionOpening(RequestFrame(1, 14, Op.watch, session = child.id))
        val ready = Frame("snapshot", session = parent.copy(viewId = "while-restoring"), epoch = 5, ready = true)
        for (cached in listOf(UiState(paired = true, connected = true), active.disconnected().copy(connected = true))) {
            val waiting = transition.begin(cached, savedIdentity)
            val unready = waiting.applyStreamFrame(initial, transition)
            assertFalse(unready.restoring)
            assertFalse(unready.ready)
            assertNull(unready.changeNotice)
            assertEquals(cached.draft, unready.draft)
            assertEquals(cached.image, unready.image)

            val rejected = other.begin(unready).applyStreamFrame(Frame("error", id = 14, error = "Unavailable"), other)
            assertFalse(rejected.opening)
            assertEquals(parent, rejected.current)
            assertEquals("Unavailable", rejected.error)
            val after = rejected.applyStreamFrame(ready.copy(type = "control"), null).applyStreamFrame(ready, null)
            assertEquals("View changed on the PC.", after.changeNotice)
            assertFalse(after.control)
            assertNull(after.draft)
            assertNull(after.image)
            assertNull(after.restoreFrom)
            assertSame(after, after.applyStreamFrame(initial.copy(id = 0), null))
        }
    }

    @Test fun incompleteRestoreKeepsTheExpectedIdentityAcrossRetriesUntilReadyOrAbandoned() {
        val savedIdentity = DraftKey(parent.id, parent.piId, parent.viewId, 0)
        val watch = SessionOpening(RequestFrame(1, 13, Op.watch, session = parent.id))
        val unready = watch.begin(active.disconnected().copy(connected = true), savedIdentity)
            .applyStreamFrame(Frame("snapshot", id = 13, session = parent.copy(viewId = ""), epoch = 4), watch)
        assertNull(unready.changeNotice)
        val disconnected = unready.disconnected()
        assertEquals(savedIdentity, disconnected.restoreFrom)
        assertNull(disconnected.leaveConversation().restoreFrom)
        val ended = unready.applyStreamFrame(Frame("exit", session = parent.copy(live = false), epoch = 5), null)
        assertNull(ended.restoreFrom)
        val open = SessionOpening(RequestFrame(1, 14, Op.watch, session = child.id))
        val switched = open.begin(unready).applyStreamFrame(Frame("snapshot", id = 14, session = child, epoch = 1), open)
        assertNull(switched.restoreFrom)
        assertNull(switched.changeNotice)

        val retry = SessionOpening(RequestFrame(1, 15, Op.watch, session = parent.id))
        val waiting = retry.begin(disconnected.copy(connected = true), disconnected.restoreFrom)
        val restored = waiting.applyStreamFrame(
            Frame("snapshot", id = 15, session = parent.copy(viewId = "after-retry"), epoch = 5, ready = true), retry,
        )
        assertEquals("View changed on the PC.", restored.changeNotice)
        assertNull(restored.restoreFrom)
        assertFalse(restored.control)
    }

    @Test fun oldConversationExitDoesNotCancelTheOutstandingOpen() {
        val transition = SessionOpening(RequestFrame(1, 10, Op.watch, session = child.id))
        val pending = transition.begin(active.copy(tools = listOf(Message("tool", "Running"))))
        val ended = parent.copy(live = false)
        val control = pending.applyStreamFrame(Frame("control", session = ended, epoch = 4), transition)
        val exit = control.applyStreamFrame(Frame("exit", session = ended, epoch = 4, error = "Pi exited"), transition)
        assertTrue(exit.opening)
        assertFalse(exit.ready)
        assertTrue(exit.tools.isEmpty())
        assertEquals("Pi exited", exit.error)
        val switched = exit.applyStreamFrame(Frame("snapshot", id = 10, session = child), transition)
        assertFalse(switched.opening)
        assertEquals(child, switched.current)
        assertFalse(pending.disconnected().opening)
    }

    @Test fun returningPickerStagesOnlyInItsUnoccupiedLiveDraft() {
        val ui = active.copy(image = null)
        val key = requireNotNull(ui.draftKey)
        val offline = ui.disconnected()
        for (state in listOf(offline, offline.copy(connected = true, restoring = true), ui.copy(control = false))) {
            val reading = requireNotNull(state.beginImageRead(key))
            val staged = reading.finishImageRead(key, image)
            assertFalse(staged.control)
            assertEquals(image, staged.image)
            assertEquals(state.draft, staged.draft)
            assertNull(staged.pendingPrompt)
            assertFalse(staged.readingImage)
        }
        assertNull(ui.beginImageRead(key.copy(live = child.id)))
        assertNull(ui.beginImageRead(key.copy(pi = child.piId)))
        assertNull(ui.beginImageRead(key.copy(view = child.viewId)))
        val legacy = parent.copy(viewId = "")
        val legacyUi = ui.copy(current = legacy, epoch = 4, draftKey = legacy.draftKey(4))
        assertNull(legacyUi.beginImageRead(legacy.draftKey(3)))
        assertTrue(requireNotNull(legacyUi.beginImageRead(legacy.draftKey(4))).readingImage)
        for (blocked in listOf(
            ui.leaveConversation(), ui.copy(current = parent.copy(live = false)),
            ui.copy(opening = true), ui.copy(readingImage = true), ui.copy(pendingPrompt = 7), active,
        )) {
            assertNull(blocked.beginImageRead(key))
        }
    }

    @Test fun unresolvedPickerReadSurvivesSameViewReconnectButNotAChangedView() {
        val key = requireNotNull(active.draftKey)
        val reading = requireNotNull(active.copy(image = null).beginImageRead(key))
        val offline = reading.disconnected()
        assertTrue(offline.readingImage)
        assertSame(offline, offline.finishImageRead(child.draftKey(5), image))
        val failed = offline.finishImageRead(key, null)
        assertNull(failed.image)
        assertFalse(failed.readingImage)
        assertEquals("Select a PNG or JPEG image up to 4 MiB.", failed.error)

        val watch = SessionOpening(RequestFrame(1, 13, Op.watch, session = parent.id))
        val waiting = watch.begin(offline.copy(connected = true), key)
        assertTrue(waiting.readingImage)
        val ready = Frame("snapshot", id = 13, session = parent, epoch = 5, ready = true)
        val early = waiting.finishImageRead(key, image).applyStreamFrame(ready, watch)
        assertEquals(image, early.image)
        assertFalse(early.readingImage)
        val restored = waiting.applyStreamFrame(ready, watch)
        assertTrue(restored.readingImage)
        assertFalse(restored.canOpen)
        val staged = restored.finishImageRead(key, image)
        assertEquals(image, staged.image)
        assertFalse(staged.readingImage)
        assertFalse(staged.control)
        assertNull(staged.pendingPrompt)

        val changed = waiting.applyStreamFrame(ready.copy(session = parent.copy(viewId = "new-view")), watch)
        assertFalse(changed.readingImage)
        assertFalse(changed.control)
        assertNull(changed.image)
        assertSame(changed, changed.finishImageRead(key, image))
    }

    @Test fun imageReadRequiresBothCurrentAndStoredDraftIdentityAtStartAndFinish() {
        val ui = active.copy(image = null)
        val legacy = parent.copy(viewId = "")
        val legacyUi = ui.copy(current = legacy, draftKey = legacy.draftKey(ui.epoch))
        for ((state, session, epoch) in listOf(
            Triple(ui, parent.copy(id = child.id), ui.epoch),
            Triple(ui, parent.copy(piId = child.piId), ui.epoch),
            Triple(ui, parent.copy(viewId = child.viewId), ui.epoch),
            Triple(legacyUi, legacy, ui.epoch + 1),
        )) {
            val key = requireNotNull(state.draftKey)
            val changedKey = session.draftKey(epoch)
            val reading = requireNotNull(state.beginImageRead(key))
            assertSame(reading, reading.finishImageRead(changedKey, image))

            // Keep the read in flight to isolate each identity check from the frame's read reset.
            for (mismatch in listOf(
                reading.copy(current = session, epoch = epoch), reading.copy(draftKey = changedKey),
            )) {
                assertNull(mismatch.copy(readingImage = false).beginImageRead(key))
                assertSame(mismatch, mismatch.finishImageRead(key, image))
            }
        }
    }

    @Test fun questionAnswerAndCancellationLeaveDeadlineChecksToThePc() {
        val question = Dialog("question", "confirm", "Continue?", remote = true, deadline = 1)
        val ui = active.copy(dialog = question)
        val answer = Action.Answer("question", 3, "yes")
        // The phone clock may be ahead of this PC timestamp.
        assertTrue(ui.canAnswer(answer))
        assertTrue(ui.canAnswer(answer.copy(text = null)))
        assertFalse(ui.canAnswer(answer.copy(id = "old")))
        assertFalse(ui.canAnswer(answer.copy(epoch = 2)))
        assertFalse(ui.copy(dialog = null).canAnswer(answer))
        assertFalse(ui.copy(dialog = question.copy(remote = false)).canAnswer(answer))
        assertFalse(ui.copy(control = false).canAnswer(answer))
        assertFalse(ui.copy(restoring = true).canAnswer(answer))
        assertFalse(ui.copy(opening = true).canAnswer(answer))
    }
}
