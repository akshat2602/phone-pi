package dev.remotepi

import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

internal fun withinToolResult(title: SemanticsNodeInteraction): SemanticsMatcher {
    // The per-result column has no semantics node, so scope to its layout instead.
    val column = checkNotNull(title.fetchSemanticsNode().layoutInfo.parentInfo)
    return SemanticsMatcher("within the tool result") { node ->
        generateSequence(node.layoutInfo.parentInfo) { it.parentInfo }.any { it === column }
    }
}

class ScreensTest {
    @get:Rule val compose = createComposeRule()
    private val session = Session("a", name = "Demo", cwd = "/work", live = true, busy = false, owner = "pc")

    private fun label(name: String) = hasText(name) or hasContentDescription(name)
    private fun control(name: String) = compose.onNode(label(name) and hasClickAction())
    private fun disclosure(title: String, button: String) = compose.onNode(
        hasText(button) and hasClickAction() and withinToolResult(compose.onNodeWithText(title)),
    )
    private fun field(name: String) = compose.onNode(label(name) and hasSetTextAction())
    private fun status(name: String) = compose.onNode(
        label(name) or SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, name),
    )

    private fun unavailable(name: String) {
        compose.onAllNodes(label(name) and hasClickAction() and isEnabled()).assertCountEquals(0)
    }

    private fun back() = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    @Test fun transcriptUsesDistinctAppAndCodeFonts() {
        val state = UiState(paired = true, connected = true, current = session, ready = true,
            messages = listOf(Message("assistant", "Check labels"), Message("toolResult", "sample code")))
        compose.setContent { Screens(state) {} }
        fun style(text: String) = mutableListOf<TextLayoutResult>().also { results ->
            compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        }.single().layoutInput.style
        val reply = style("Check labels")
        compose.onNodeWithText("sample code").assertDoesNotExist()
        disclosure("Tool output", "Show available output").performScrollTo().performClick()
        val output = style("sample code")
        assertEquals(15.sp, reply.fontSize)
        assertEquals(1.28.em, reply.lineHeight)
        assertEquals(13.sp, output.fontSize)
        assertEquals(OpenCodeFonts.monospace, output.fontFamily)
        assertEquals(OpenCodeFonts.system, reply.fontFamily)
    }

    @Test fun interruptedSendKeepsTheDraftWithItsSession() {
        val view = session.copy(piId = "original", viewId = "branch-one")
        val lost = UiState(paired = true, connected = true, current = view, control = true, sessions = listOf(view),
            draft = view.id to "Check Firefox", image = sampleImage, pendingPrompt = 8).disconnected().disconnected()
        val ui = mutableStateOf(lost)
        val actions = mutableListOf<Action>()
        compose.setContent {
            Screens(ui.value) { action ->
                actions.add(action)
                if (action == Action.Back) ui.value = ui.value.leaveConversation()
            }
        }
        fun retained() {
            compose.onNodeWithText("Check Firefox").assertIsDisplayed()
            control("Remove image · image/png").assertExists()
            unavailable("Send")
        }
        compose.onNodeWithText("Delivery not confirmed").assertIsDisplayed()
        retained()
        control("Reconnect").performClick()
        val restore = SessionOpening(RequestFrame(1, 9, Op.watch, session = view.id))
        compose.runOnIdle { ui.value = restore.begin(ui.value.copy(connected = true), restoreFrom = lost.draftKey) }
        unavailable("Send")
        compose.runOnIdle {
            ui.value = ui.value.applyStreamFrame(Frame("snapshot", id = 9, session = view, ready = true), restore)
        }
        compose.onNodeWithText("Delivery unknown", substring = true).assertIsDisplayed()
        retained()

        back()
        control("Demo").performClick()
        val reopen = SessionOpening(RequestFrame(1, 10, Op.watch, session = view.id, piId = view.piId))
        compose.runOnIdle {
            ui.value = reopen.begin(ui.value).applyStreamFrame(Frame("snapshot", id = 10, session = view, ready = true), reopen)
        }
        compose.onNodeWithText("Delivery unknown", substring = true).assertIsDisplayed()
        retained()

        compose.runOnIdle {
            ui.value = restore.begin(ui.value.disconnected().copy(connected = true), restoreFrom = lost.draftKey).applyStreamFrame(
                Frame("snapshot", id = 9, session = view.copy(viewId = "branch-two"), ready = true), restore,
            )
        }
        compose.onNodeWithText("View changed on the PC.").assertIsDisplayed()
        compose.onNodeWithText("Delivery unknown", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Check Firefox").assertDoesNotExist()
        control("Remove image · image/png").assertDoesNotExist()
        unavailable("Send")
        compose.runOnIdle { assertEquals(listOf(Action.Retry, Action.Back, Action.Open(view)), actions) }
    }

    @Test fun offlineSessionCannotTakeControl() {
        val actions = mutableListOf<Action>()
        compose.setContent { Screens(UiState(paired = true, current = session, control = true)) { actions.add(it) } }
        unavailable("Take control")
        field("Message").assertDoesNotExist()
        control("Reconnect").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Retry), actions) }
    }

    @Test fun rejectedAutomaticWatchAfterOfflineExitReturnsToSessions() {
        val live = session.copy(piId = "demo-pi", viewId = "main", busy = true, owner = "phone")
        val cached = "Cached partial reply"
        val active = UiState(paired = true, connected = true, current = live, ready = true, control = true,
            sessions = listOf(live), delta = cached, draft = live.id to "Unconfirmed follow-up", pendingPrompt = 8)
        val ui = mutableStateOf(active)
        val actions = mutableListOf<Action>()
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        status("Live reply").assertIsDisplayed()
        control("Stop reply").assertIsDisplayed()
        fun noLiveActions() {
            status("Live reply").assertDoesNotExist()
            unavailable("Stop reply")
            unavailable("Take control")
            unavailable("Send")
        }

        compose.runOnIdle { ui.value = ui.value.disconnected() }
        compose.onNodeWithText(cached).assertIsDisplayed()
        status("Partial reply").assertIsDisplayed()
        noLiveActions()

        // As on reconnect, watch the selected live ID rather than opening saved history.
        val watch = SessionOpening(RequestFrame(1, 9, Op.watch, session = live.id))
        compose.runOnIdle { ui.value = watch.begin(ui.value.copy(connected = true), active.draftKey) }
        status("Partial reply").assertIsDisplayed()
        noLiveActions()
        val failure = "live session not found"
        compose.runOnIdle {
            ui.value = ui.value.applyStreamFrame(Frame("error", id = 9, error = failure), watch)
        }
        compose.onNodeWithText(failure).assertIsDisplayed()

        val saved = live.copy(id = "saved-demo", live = false, busy = false, owner = "")
        compose.runOnIdle {
            ui.value = ui.value.applyStreamFrame(Frame("sessions", id = 10, sessions = listOf(saved)), null)
        }
        compose.onNodeWithText("Saved").assertIsDisplayed()
        control("Demo").assertIsDisplayed().assertIsEnabled()
        compose.runOnIdle {
            val rejected = ui.value
            val late = Frame("snapshot", id = 9, session = live, ready = true, delta = "Late partial reply")
            val next = rejected.applyStreamFrame(late, null)
            assertTrue(rejected === next)
            ui.value = next
            assertNull(next.current)
            assertNull(next.restoreFrom)
            assertFalse(next.control)
        }
        compose.onNodeWithText(cached).assertDoesNotExist()
        compose.onNodeWithText("Late partial reply").assertDoesNotExist()
        noLiveActions()
        compose.runOnIdle { assertEquals(emptyList<Action>(), actions) }
    }

    @Test fun inspectToolOutputAndKeepErrorsVisible() {
        val readTitle = "Read file · axis.kt"
        val errorTitle = "Run command"
        val readBody = "status\n".repeat(9) + "latest line"
        val secret = "tool-test-secret-marker"
        val errorBody = "Check failed\nAll tests passed\nOverwrite report?\n$secret"
        compose.setContent {
            Screens(UiState(paired = true, connected = true, current = session, ready = true, messages = listOf(
                Message("toolResult", "read\n$readBody", tool = "read", target = "axis.kt"),
                Message("toolError", "bash\n$errorBody", tool = "bash"),
            ))) {}
        }
        val failed = compose.onNodeWithText("Failed")
        val hiddenRead = compose.onNodeWithText("latest line", substring = true)
        val hiddenError = compose.onNodeWithText(secret, substring = true)
        compose.onNodeWithText(readTitle).assertIsDisplayed()
        failed.assertIsDisplayed()
        hiddenRead.assertDoesNotExist()
        hiddenError.assertDoesNotExist()

        disclosure(errorTitle, "Show available output").performScrollTo().performClick()
        compose.onNodeWithText(errorBody).performScrollTo().assertIsDisplayed().assert(!hasClickAction())
        failed.assertIsDisplayed()
        hiddenRead.assertDoesNotExist()
        disclosure(errorTitle, "Show less").performScrollTo().performClick()
        hiddenError.assertDoesNotExist()
        disclosure(errorTitle, "Show available output").assertExists()

        disclosure(readTitle, "Show available output").performScrollTo().performClick()
        compose.onNodeWithText(readBody).performScrollTo().assertIsDisplayed().assert(!hasClickAction())
        hiddenError.assertDoesNotExist()
        disclosure(readTitle, "Show less").performScrollTo().performClick()
        hiddenRead.assertDoesNotExist()
        disclosure(readTitle, "Show available output").assertExists()
    }

    @Test fun completedSayResultRendersAsReply() {
        val busy = session.copy(busy = true)
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = busy, ready = true))
        val publicReply = "Checking sign-in."
        val input = "Private say argument"
        val active = Message("tool", "say\n$input", tool = "say", callId = "say-one")
        val reply = "The sign-in test passed."
        val say = active.copy(role = "toolResult", text = "say\n$reply")
        val failure = "Could not deliver the reply."
        val failed = Message("toolError", "say\n$failure", tool = "say", callId = "say-two")
        compose.setContent { Screens(ui.value) {} }
        fun receive(frame: Frame) = compose.runOnIdle { ui.value = ui.value.applyStreamFrame(frame, null) }
        fun hidden(text: String) {
            compose.onNodeWithText(publicReply).assertIsDisplayed()
            compose.onNodeWithText(text, substring = true).assertDoesNotExist()
            status("Run say").assertDoesNotExist()
        }

        receive(Frame("snapshot", session = busy, ready = true,
            messages = listOf(Message("assistant", publicReply)), tools = listOf(active)))
        hidden(input)
        val update = "Private say update"
        receive(Frame("tools", session = busy, tools = listOf(active.copy(text = "say\n$update"))))
        hidden(update)

        receive(Frame("message", session = busy, messages = listOf(say)))
        compose.onNodeWithText(reply).assertIsDisplayed()
        status("Run say").assertDoesNotExist()
        receive(Frame("message", session = busy, messages = listOf(failed)))
        compose.onNodeWithText("Run say").assertIsDisplayed()
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.onNodeWithText(failure).assertDoesNotExist()
        disclosure("Run say", "Show available output").performScrollTo().performClick()
        compose.onNodeWithText(failure).performScrollTo().assertIsDisplayed().assert(!hasClickAction())
    }

    @Test fun pairingNeedsConfirmedAccess() {
        val ui = mutableStateOf(UiState(pairing = true))
        val actions = mutableListOf<Action>()
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        compose.onNodeWithText("Contacting the PC…").assertIsDisplayed()
        compose.onNodeWithText("fingerprint", substring = true).assertDoesNotExist()
        compose.runOnIdle { ui.value = pairingResult(null, true) }
        compose.onNodeWithText("Sessions").assertDoesNotExist()
        compose.onNodeWithText("TCP port 8443", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Reconnect").performClick()
        compose.onNodeWithText("Forget PC").performClick()
        compose.onNode(hasText("Forget PC") and hasAnyAncestor(isDialog())).performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.Retry, Action.Forget), actions)
            ui.value = pairingResult(403, false)
        }
        compose.onNodeWithText("PC refused pairing.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Scan QR code").assertIsDisplayed()
        compose.runOnIdle { ui.value = pairingResult(204, true) }
        compose.onNodeWithText("Checking access…").assertIsDisplayed()
        compose.onNodeWithText("Sessions").assertDoesNotExist()
    }

    @Test fun pairWithCamera() {
        compose.setContent { Screens(UiState()) {} }
        compose.onNodeWithText("Scan QR code").assertHasClickAction().assertIsDisplayed()
        compose.onNodeWithText("Private invitation").assertDoesNotExist()
    }

    @Test fun scanRemainsReachableAtLargeText() {
        compose.setContent {
            Box(Modifier.size(320.dp, 640.dp)) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    RemoteTheme(dark = false) {
                        PairingScreen(UiState(), onForget = {}) {}
                    }
                }
            }
        }

        compose.onNodeWithText("remote-pi pair").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Scan QR code").performScrollTo().assertIsDisplayed()
            .assertHasClickAction().assertIsEnabled().assertHeightIsAtLeast(48.dp)
    }

    @Test fun largeTextKeepsTheBusyControlsUsable() {
        val actions = mutableListOf<Action>()
        val state = UiState(
            paired = true, connected = true, ready = true, control = true, draft = session.id to "Next",
            current = session.copy(busy = true, owner = "phone"), delta = "Partial text",
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                Screens(state) { actions.add(it) }
            }
        }
        compose.onNodeWithText("Partial text").assertIsDisplayed()
        status("Live reply").assertIsDisplayed()
        unavailable("Release")
        control("Stop reply").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Abort), actions) }
        control("Intervene").assertIsDisplayed().assertIsEnabled().performClick()
        control("Steer now").assertIsDisplayed().assertIsEnabled()
        control("Queue next").assertIsDisplayed().assertIsEnabled()
        back()
        control("More options").performClick()
        control("Release").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Abort, Action.Release), actions) }
    }

    @Test fun longTranscriptKeepsAccessibleControlsAndScrollPosition() {
        val messages = List(2000) { Message("assistant", "Reply $it") }
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session, ready = true, messages = messages,
        ))
        compose.setContent { Screens(ui.value) {} }
        compose.onNodeWithText("Reply 1999").assertIsDisplayed()
        control("Sessions").assertIsDisplayed()
        compose.onNode(hasText("Demo") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading), useUnmergedTree = true)
            .assertExists()
        status("Watching · PC has control")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        val history = compose.onNode(hasScrollToIndexAction())
        history.performScrollToIndex(messages.size)
        val first = compose.onNodeWithText("Reply 0").assertIsDisplayed()
        val readingY = first.fetchSemanticsNode().positionInRoot.y
        val busy = session.copy(busy = true)
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("delta", session = busy, delta = "New partial"))
        }
        first.assertIsDisplayed()
        assertEquals(readingY, first.fetchSemanticsNode().positionInRoot.y, 1f)
        compose.onNodeWithText("New partial").assertDoesNotExist()
        control("Take control").assertIsDisplayed()
        control("Jump to latest").assertIsDisplayed().performClick()
        compose.onNodeWithText("New partial").assertIsDisplayed()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("delta", session = busy, delta = " continues"))
        }
        compose.onNodeWithText("New partial continues").assertIsDisplayed()
        unavailable("Jump to latest")
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("message", session = busy,
                messages = listOf(Message("assistant", "Latest")), resetDelta = true))
        }
        compose.onNodeWithText("Latest").assertIsDisplayed()
        compose.onNodeWithText("New partial continues").assertDoesNotExist()
    }

    @Test fun replyStatusUsesFreshFramesAndSurvivesReleaseDisconnectAndExit() {
        val active = session.copy(busy = true, owner = "phone", viewId = "main")
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = active, ready = true, control = true))
        val actions = mutableListOf<Action>()
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        fun frame(frame: Frame) = compose.runOnIdle { ui.value = ui.value.applyFrame(frame) }
        fun partial(text: String, live: Boolean) {
            compose.onNodeWithText(text).assertIsDisplayed()
            status(if (live) "Live reply" else "Partial reply").assertIsDisplayed()
            status(if (live) "Partial reply" else "Live reply").assertDoesNotExist()
        }
        compose.onNodeWithText("Preparing a reply…").assertIsDisplayed()
        frame(Frame("delta", session = active, control = true, delta = "Real text"))
        partial("Real text", live = true)

        control("More options").performClick()
        control("Release").performClick()
        val released = active.copy(owner = "")
        frame(Frame("control", session = released, epoch = 1))
        partial("Real text", live = true)
        status("Watching · No controller").assertIsDisplayed()
        unavailable("Stop reply")
        unavailable("Send")
        control("Take control").assertIsDisplayed()

        compose.runOnIdle { ui.value = ui.value.disconnected() }
        partial("Real text", live = false)
        control("Reconnect").performClick()
        val restore = SessionOpening(RequestFrame(1, 8, Op.watch, session = active.id))
        compose.runOnIdle { ui.value = restore.begin(ui.value.copy(connected = true), restoreFrom = active.draftKey(1)) }
        partial("Real text", live = false)
        unavailable("Take control")
        compose.runOnIdle {
            ui.value = ui.value.applyStreamFrame(Frame("snapshot", id = 8, session = released,
                ready = true, epoch = 1, delta = "Real text plus more"), restore)
        }
        partial("Real text plus more", live = true)
        field("Message").assertDoesNotExist()
        frame(Frame("message", session = released, epoch = 1, resetDelta = true,
            messages = listOf(Message("assistant", "Real text plus more, complete."))))
        compose.onNodeWithText("Real text plus more, complete.").assertIsDisplayed()
        compose.onNodeWithText("Real text plus more").assertDoesNotExist()
        status("Live reply").assertDoesNotExist()
        status("Partial reply").assertDoesNotExist()
        frame(Frame("idle", session = released.copy(busy = false), epoch = 1))
        frame(Frame("busy", session = released, epoch = 1))
        frame(Frame("delta", session = released, epoch = 1, delta = "New reply before exit"))
        partial("New reply before exit", live = true)
        frame(Frame("exit", session = released.copy(live = false), epoch = 1, error = "Pi stopped"))
        partial("New reply before exit", live = false)
        compose.onNodeWithText("Session ended").assertIsDisplayed()
        compose.onNodeWithText("Pi stopped", substring = true).assertIsDisplayed()
        unavailable("Take control")
        unavailable("Stop reply")
        compose.runOnIdle { assertEquals(listOf(Action.Release, Action.Retry), actions) }
    }

    @Test fun idleWithoutAssistantResetShowsRetainedPartialAsNonLive() {
        val busy = session.copy(busy = true)
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = busy, ready = true,
            delta = "Retained text"))
        compose.setContent { Screens(ui.value) {} }
        status("Live reply").assertIsDisplayed()
        compose.runOnIdle { ui.value = ui.value.applyFrame(Frame("idle", session = session)) }
        compose.onNodeWithText("Retained text").assertIsDisplayed()
        status("Partial reply").assertIsDisplayed()
        status("Live reply").assertDoesNotExist()
    }

    @Test fun expandTreeAndCompleteProjectPath() {
        val child = session.copy(id = "b", name = "Notes", cwd = "/work/Docs", parent = session.id)
        val actions = mutableListOf<Action>()
        compose.setContent {
            Screens(UiState(paired = true, connected = true, sessions = listOf(session, child))) { actions.add(it) }
        }
        unavailable("Notes")
        control("Expand subtasks for Demo").performClick()
        control("Notes").assertIsDisplayed()
        control("Collapse subtasks for Demo").performClick()
        unavailable("Notes")
        control("New Session").performClick()
        control(session.cwd).assertIsDisplayed()
        field("Message").assertDoesNotExist()
        unavailable("Send")
        unavailable("Commands")
        unavailable("Attach image")
        control("All Projects").performClick()
        control("Enter full PC path").performClick()
        field("Project path").performTextReplacement("docs")
        control("Use project path").assertIsNotEnabled()
        control("Close").performClick()
        control("All Projects").performClick()
        field("Search projects").performTextInput("docs")
        control(child.cwd).performClick()
        control("Start session").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Start(child.cwd)), actions) }
    }

    @Test fun searchKeepsParentAndProjectActions() {
        val child = session.copy(id = "b", name = "Notes", cwd = "/work/Docs", parent = session.id)
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(paired = true, connected = true, sessions = listOf(session, child)))
        compose.setContent {
            Screens(ui.value) { action ->
                actions.add(action)
                if (action == Action.Open(session)) {
                    ui.value = ui.value.applyFrame(Frame("snapshot", session = session, ready = true, sessions = listOf(child)))
                }
            }
        }
        control("Search sessions").performClick()
        val search = field("Search sessions")
        search.performTextInput("other")
        compose.onNodeWithText("No matching sessions", substring = true).assertExists()
        search.performTextReplacement("NOTES")
        unavailable("Demo")
        control("Parent: Demo").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Open(session)), actions) }
        control("Sessions").performClick()
        control("Search sessions").performClick()
        search.performTextReplacement("/docs")
        control("New session here").performClick()
        control("Start session").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Open(session), Action.Refresh, Action.Start(child.cwd)), actions) }
    }

    @Test fun viewOnlyUntilExplicitTakeover() {
        val actions = mutableListOf<Action>()
        compose.setContent {
            Screens(UiState(paired = true, connected = true, current = session, ready = true)) { actions.add(it) }
        }
        unavailable("Send")
        field("Message").assertDoesNotExist()
        control("Take control").performClick()
        unavailable("Send")
        field("Message").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(Action.Take), actions) }
    }

    @Test fun startSubtaskAndFollowLiveLinks() {
        val actions = mutableListOf<Action>()
        val child = session.copy(id = "child", name = "Research", parent = session.id)
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session, control = true, ready = true,
            draft = session.id to "Review the changes",
        ))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        control("Start subtask").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("related", session = session, control = true, sessions = listOf(child)))
        }
        control("Subtask: Research").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("snapshot", session = child, ready = true, sessions = listOf(session)))
        }
        unavailable("Start subtask")
        control("Take control").assertIsDisplayed()
        back()
        compose.runOnIdle {
            assertEquals(listOf(Action.Child("Review the changes"), Action.Open(child), Action.Open(session)), actions)
        }
    }

    @Test fun childOpenedThroughLinkReturnsToParentAfterRecreation() {
        childBackAfterRecreation { parent -> Action.Open(parent) }
    }

    @Test fun childDoesNotReturnToAnUnavailableParentAfterRecreation() {
        childBackAfterRecreation(update = { it.copy(sessions = emptyList()) }) { Action.Back }
    }

    @Test fun childDoesNotReturnToAReplacementParentAfterRecreation() {
        childBackAfterRecreation(update = ::snapshotWithReplacementParent) { Action.Back }
    }

    @Test fun aNewPiConversationAtTheChildLiveIdDoesNotInheritTheReturnPath() {
        childBackAfterRecreation(update = { snapshot ->
            snapshot.copy(session = checkNotNull(snapshot.session).copy(piId = "replacement-child-pi"))
        }) { Action.Back }
    }

    @Test fun directChildEntryDoesNotAcquireAParentBackPathAfterRecreation() {
        childBackAfterRecreation(throughLink = false) { Action.Back }
    }

    @Test fun childOpenedThroughLinkReturnsToParentAfterDelayedRestoredWatch() {
        childBackAfterRecreation(delayedWatch = true) { parent -> Action.Open(parent) }
    }

    @Test fun delayedRestoredWatchCanRetryAfterDisconnectBeforeSnapshot() {
        childBackAfterRecreation(delayedWatch = true, disconnectBeforeSnapshot = true) { parent -> Action.Open(parent) }
    }

    @Test fun delayedRestoredWatchKeepsLinkedPathWhenChildGetsItsFirstPiId() {
        childBackAfterRecreation(delayedWatch = true, initiallyReady = false, update = { snapshot ->
            snapshot.copy(ready = true, session = checkNotNull(snapshot.session).copy(piId = "child-pi"))
        }) { parent -> Action.Open(parent) }
    }

    @Test fun delayedRestoredWatchKeepsLinkedPathWhenModelSavedFirstPiIdBeforeCompose() {
        childBackAfterRecreation(delayedWatch = true, initiallyReady = false, modelSavedPiId = "child-pi", update = { snapshot ->
            snapshot.copy(ready = true, session = checkNotNull(snapshot.session).copy(piId = "child-pi"))
        }) { parent -> Action.Open(parent) }
    }

    @Test fun delayedRestoredWatchRejectsReplacementOfFirstPiIdSavedByModel() {
        childBackAfterRecreation(delayedWatch = true, initiallyReady = false, modelSavedPiId = "child-pi", update = { snapshot ->
            snapshot.copy(ready = true, session = checkNotNull(snapshot.session).copy(piId = "replacement-child-pi"))
        }) { Action.Back }
    }

    @Test fun delayedRestoredWatchDoesNotReturnToAnUnavailableParent() {
        childBackAfterRecreation(delayedWatch = true, update = { it.copy(sessions = emptyList()) }) { Action.Back }
    }

    @Test fun delayedRestoredWatchDoesNotReturnToAReplacementParent() {
        childBackAfterRecreation(delayedWatch = true, update = ::snapshotWithReplacementParent) { Action.Back }
    }

    @Test fun delayedRestoredWatchDoesNotReturnToAParentWithAStaleRelationship() {
        childBackAfterRecreation(delayedWatch = true, update = { snapshot ->
            snapshot.copy(session = checkNotNull(snapshot.session).copy(parentPiId = "stale-parent-pi"))
        }) { Action.Back }
    }

    private fun snapshotWithReplacementParent(snapshot: Frame): Frame {
        val parent = snapshot.sessions.single().copy(piId = "replacement-pi")
        // Keep the live relationship valid so only the saved parent identity fails.
        val child = checkNotNull(snapshot.session).copy(parentPiId = parent.piId)
        return snapshot.copy(sessions = listOf(parent), session = child)
    }

    @Test fun aDifferentChildDoesNotInheritTheRestoredReturnPath() {
        childBackAfterRecreation(update = { snapshot ->
            snapshot.copy(session = checkNotNull(snapshot.session).copy(id = "different-child"))
        }) { Action.Back }
    }

    @Test fun delayedRestoredWatchDoesNotInheritTheReturnPathForANewChildPiId() {
        childBackAfterRecreation(delayedWatch = true, update = { snapshot ->
            snapshot.copy(session = checkNotNull(snapshot.session).copy(piId = "replacement-child-pi"))
        }) { Action.Back }
    }

    @Test fun directChildEntryDoesNotAcquireAParentBackPathAfterDelayedRestoredWatch() {
        childBackAfterRecreation(throughLink = false, delayedWatch = true) { Action.Back }
    }

    @Test fun failedRestoredWatchDoesNotGiveAManualReopenTheLinkedBackPath() {
        childBackAfterRecreation(delayedWatch = true, update = {
            Frame("error", id = it.id, error = "Child unavailable")
        }) { Action.Back }
    }

    @OptIn(ExperimentalTestApi::class)
    private fun childBackAfterRecreation(
        throughLink: Boolean = true,
        delayedWatch: Boolean = false,
        initiallyReady: Boolean = true,
        disconnectBeforeSnapshot: Boolean = false,
        modelSavedPiId: String? = null,
        update: (Frame) -> Frame = { it },
        expectedBack: (Session) -> Action,
    ) {
        val parent = session.copy(piId = "parent-pi")
        val child = session.copy(id = "child", piId = if (initiallyReady) "child-pi" else "", name = "Research",
            parent = parent.id, parentPiId = parent.piId)
        val parentUi = UiState(paired = true, connected = true, ready = true, current = parent, related = listOf(child))
        val opening = SessionOpening(RequestFrame(1, 2, Op.watch, session = child.id, piId = child.piId))
        val childSnapshot = Frame("snapshot", id = opening.request.id, ready = initiallyReady, session = child, sessions = listOf(parent))
        val original = mutableStateOf(
            if (throughLink) parentUi else UiState(paired = true, connected = true, sessions = listOf(child)),
        )
        val restarted = mutableStateOf(UiState(verifyAccess = true))
        var restart = false
        val actions = mutableListOf<Action>()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            val ui = remember { if (restart) restarted else original }
            Screens(ui.value) { action ->
                actions.add(action)
                if (action == Action.Open(child)) ui.value = opening.begin(ui.value)
            }
        }
        control(if (throughLink) "Subtask: Research" else "Research").performClick()
        compose.runOnIdle { original.value = original.value.applyStreamFrame(childSnapshot, opening) }
        compose.onNodeWithText("Research").assertIsDisplayed()
        compose.runOnIdle { restart = delayedWatch }
        restoration.emulateSavedInstanceStateRestore()
        val response = update(if (delayedWatch) childSnapshot.copy(control = true) else childSnapshot)
        if (delayedWatch) {
            compose.onNodeWithText("Checking access…").assertIsDisplayed()
            val restore = SessionOpening(RequestFrame(1, 1, Op.watch, session = child.id))
            val restoreFrom = child.draftKey(0).copy(pi = modelSavedPiId ?: child.piId)
            compose.runOnIdle {
                restarted.value = restore.begin(UiState(paired = true, connected = true), restoreFrom = restoreFrom)
            }
            compose.onNodeWithText("Checking session…").assertIsDisplayed()
            val watch = if (disconnectBeforeSnapshot) {
                val lost = "Connection lost. Check Tailscale."
                compose.runOnIdle { restarted.value = restarted.value.disconnected().copy(error = lost) }
                compose.onNodeWithText(lost).assertIsDisplayed()
                val retry = SessionOpening(restore.request.copy(id = 2))
                compose.runOnIdle {
                    val offline = restarted.value
                    restarted.value = retry.begin(offline.copy(connected = true), restoreFrom = checkNotNull(offline.restoreFrom))
                }
                compose.onNodeWithText("Checking session…").assertIsDisplayed()
                retry
            } else restore
            compose.runOnIdle {
                assertNull(restarted.value.current)
                restarted.value = restarted.value.applyStreamFrame(response.copy(id = watch.request.id), watch)
            }
            if (response.type == "error") {
                compose.onNodeWithText(response.error).assertIsDisplayed()
                compose.runOnIdle {
                    restarted.value = restarted.value.applyStreamFrame(Frame("sessions", sessions = listOf(child)), null)
                }
                control("Research").performClick()
                compose.runOnIdle { restarted.value = restarted.value.applyStreamFrame(childSnapshot, opening) }
            }
        } else if (response != childSnapshot) {
            compose.runOnIdle { original.value = original.value.applyFrame(response) }
        }
        compose.onNodeWithText("Research").assertIsDisplayed()
        control("Take control").assertIsDisplayed().assertIsEnabled()
        field("Message").assertDoesNotExist()
        // The hardware key bypasses Compose test actions' synchronization.
        compose.waitForIdle()
        back()
        compose.runOnIdle {
            val opens = List(if (response.type == "error") 2 else 1) { Action.Open(child) }
            assertEquals(opens + expectedBack(parent), actions)
        }
    }

    @Test fun failedNavigationAndRefreshLeaveRetainedControlReleasable() {
        val parent = session.copy(owner = "phone")
        val other = session.copy(id = "other", name = "Other work")
        val reserved = session.copy(id = "saved", name = "Reserved history", live = false, resumeBlocked = true)
        val rows = listOf(parent, other, reserved)
        val pending = SessionOpening(RequestFrame(1, 9, Op.watch, session = other.id))
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = parent, control = true, ready = true, sessions = rows))
        val actions = mutableListOf<Action>()
        compose.setContent {
            Screens(ui.value) { action ->
                actions.add(action)
                if (action == Action.Open(other)) ui.value = pending.begin(ui.value)
            }
        }
        control("Sessions").performClick()
        compose.onNodeWithText("PC only · Inspect on PC").assertIsDisplayed()
        control("Reserved history").assertIsNotEnabled()
        control("Other work").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyStreamFrame(Frame("error", id = 9, error = "Cannot open Other work"), pending)
        }
        compose.onNodeWithText("Cannot open Other work").assertIsDisplayed()
        control("Sessions").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyStreamFrame(Frame("sessions", sessions = rows), null)
                .applyStreamFrame(Frame("snapshot", session = parent, ready = true, control = true), null)
        }
        control("Close sessions").assertIsDisplayed().performClick()
        control("More options").performClick()
        control("Release").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Refresh, Action.Open(other), Action.Refresh, Action.Release), actions) }
    }

    @Test fun rejectedChildLinkKeepsParentControlAfterRefreshAndLateSnapshot() {
        rejectedLinkedWatch(backToParent = false)
    }

    @Test fun rejectedBackToParentKeepsChildControlAfterRefreshAndLateSnapshot() {
        rejectedLinkedWatch(backToParent = true)
    }

    private fun rejectedLinkedWatch(backToParent: Boolean) {
        val parent = session.copy(piId = "parent-pi", busy = true, owner = "phone")
        val child = Session("child", piId = "child-pi", name = "Research", cwd = parent.cwd,
            live = true, busy = true, parent = parent.id, parentPiId = parent.piId)
        val releasedParent = parent.copy(owner = "")
        val original = if (backToParent) child.copy(owner = "phone") else parent
        val target = if (backToParent) releasedParent else child
        val draft = "Unsent follow-up"
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = parent,
            ready = true, control = true, epoch = 2, related = listOf(child),
            messages = listOf(Message("assistant", "Parent transcript"))))
        val actions = mutableListOf<Action>()
        var opening: SessionOpening? = null
        var requestId = 0L
        fun receive(frame: Frame) {
            ui.value = ui.value.applyStreamFrame(frame, opening)
            if (!ui.value.opening) opening = null
        }
        compose.setContent {
            Screens(ui.value) { action ->
                actions.add(action)
                if (action is Action.Open) {
                    val watch = SessionOpening(RequestFrame(1, ++requestId, Op.watch,
                        session = action.session.id, piId = action.session.piId))
                    opening = watch
                    ui.value = watch.begin(ui.value)
                }
            }
        }
        if (backToParent) {
            control("Subtask: Research").performClick()
            compose.runOnIdle {
                receive(Frame("snapshot", id = requestId, session = child, ready = true, epoch = 3,
                    sessions = listOf(releasedParent), messages = listOf(Message("assistant", "Child transcript"))))
            }
            control("Take control").assertIsDisplayed().performClick()
            compose.runOnIdle {
                receive(Frame("control", session = original, epoch = 4, ready = true, control = true))
                assertEquals(listOf(Action.Open(child), Action.Take), actions)
                actions.clear()
            }
        }
        compose.runOnIdle { ui.value = ui.value.copy(draft = original.id to draft) }
        control("Stop reply").assertIsDisplayed().assertIsEnabled()
        if (backToParent) back() else control("Subtask: Research").performClick()
        val failure = "live session not found"
        val rejectedId = compose.runOnIdle {
            val watch = checkNotNull(opening).request
            assertEquals(target.id, watch.session)
            assertEquals(target.piId, watch.piId)
            receive(Frame("error", id = watch.id, error = failure))
            watch.id
        }
        compose.onNodeWithText(failure).assertIsDisplayed()
        control("Sessions").performClick()
        compose.runOnIdle {
            receive(Frame("sessions", id = ++requestId, sessions = listOf(original, target)))
            receive(Frame("snapshot", id = rejectedId, session = target, epoch = ui.value.epoch + 1,
                ready = true, messages = listOf(Message("assistant", "Late target transcript"))))
            assertEquals(original, ui.value.current)
        }
        control("Close sessions").assertIsDisplayed().performClick()
        compose.onNodeWithText(original.name).assertIsDisplayed()
        compose.onNodeWithText("Late target transcript").assertDoesNotExist()
        compose.onNode(hasText(draft) and hasSetTextAction()).assertIsDisplayed()
        unavailable("Take control")
        control("Stop reply").assertIsDisplayed().assertIsEnabled().performClick()
        control("More options").performClick()
        control("Release").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.Open(target), Action.Refresh, Action.Abort, Action.Release), actions)
        }
    }

    @Test fun forkSelectsTheEntryAndClosesOnHandoff() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true, control = true))
        val points = Frame("forkPoints", session = session, control = true, messages = listOf(
            Message("user", "Earlier prompt", "b"), Message("assistant", "Earlier reply", "c", inactive = true),
        ))
        compose.setContent {
            Screens(ui.value) {
                actions.add(it)
                if (it == Action.ForkPoints) ui.value = ui.value.applyFrame(points)
            }
        }
        control("More options").performClick()
        control("Tree").performClick()
        control("Fork here").performClick()
        compose.onNodeWithText("Other branch").assertExists()
        control("Open").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.ForkPoints, Action.Fork("b"), Action.Navigate("c")), actions)
            ui.value = ui.value.applyFrame(Frame("control", session = session, epoch = 1))
        }
        compose.onNodeWithText("Session tree").assertDoesNotExist()
        compose.onNodeWithText("Tree").assertDoesNotExist()
    }

    @Test fun renameAfterSearchAndResume() {
        val saved = session.copy(live = false, name = "", cwd = "/work/BranchA", piId = "original")
        val live = saved.copy(id = "live", live = true, owner = "phone")
        val ui = mutableStateOf(UiState(paired = true, connected = true, sessions = listOf(saved)))
        compose.setContent {
            Screens(ui.value) { action ->
                assertEquals(Action.Open(saved), action)
                ui.value = ui.value.applyFrame(Frame("snapshot", session = live, control = true, epoch = 1))
            }
        }
        control("Search sessions").performClick()
        field("Search sessions").performTextReplacement("brancha")
        control("BranchA").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("snapshot", session = live, control = true, epoch = 1, ready = true))
        }
        control("More options").performClick()
        control("Rename").performClick()
        field("Session name").performTextReplacement("Renamed")
        compose.runOnIdle { ui.value = ui.value.copy(control = false, epoch = 2) }
        control("Save").assertDoesNotExist()
        field("Session name").assertDoesNotExist()
    }

    @Test fun renameNeedsControlAndAName() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        control("More options").performClick()
        unavailable("Rename")
        compose.runOnIdle { ui.value = ui.value.copy(control = true, epoch = 2) }
        control("More options").performClick()
        control("Rename").performClick()
        field("Session name").performTextReplacement(" ")
        control("Save").assertIsNotEnabled()
        field("Session name").performTextReplacement(" Mobile ")
        control("Save").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Rename("Mobile")), actions) }
    }

    @Test fun busyInputWaitsForAcknowledgment() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session.copy(busy = true, owner = "phone"),
            control = true, ready = true, draft = session.id to "Next",
        ))
        compose.setContent {
            Screens(ui.value) {
                actions.add(it)
                ui.value = ui.value.copy(pendingPrompt = 5)
            }
        }
        unavailable("Send")
        control("Intervene").performClick()
        control("Steer now").performClick()
        control("Intervene").assertIsDisplayed().assertIsNotEnabled()
        unavailable("Queue next")
        unavailable("Steer now")
        control("Stop reply").assertIsDisplayed()
        compose.runOnIdle { ui.value = ui.value.applyFrame(Frame("error", id = 5, error = "Try again")) }
        control("Intervene").performClick()
        control("Queue next").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Steer("Next"), Action.Queue("Next")), actions) }
    }

    @Test fun modelOptionsCloseOnHandoff() {
        val actions = mutableListOf<Action>()
        val options = ModelOptions("pc/Atlas", listOf("pc/Atlas", "pc/Birch"), "low", listOf("low", "high"))
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session.copy(owner = "phone"),
            control = true, ready = true, options = options, draft = session.id to "Next review",
        ))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        control("More options").performClick()
        control("Model").performClick()
        control("pc/Atlas").assertIsNotEnabled()
        field("Find a model").performTextInput("missing")
        compose.onNodeWithText("No matching models", substring = true).assertExists()
        field("Find a model").performTextReplacement("PC/BIRCH")
        control("pc/Atlas").assertDoesNotExist()
        control("pc/Birch").performClick().assertIsEnabled()
        compose.runOnIdle { ui.value = ui.value.copy(options = options.copy(model = "pc/Birch")) }
        control("pc/Birch").assertIsNotEnabled()
        control("Thinking").performClick()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("high", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        control("high").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.Model("pc/Birch"), Action.Thinking("high")), actions)
            ui.value = ui.value.copy(control = false, epoch = 2)
        }
        field("Find a model").assertDoesNotExist()
        unavailable("Model: pc/Birch. Thinking: low")
    }

    @Test fun selectProjectCommandBeforeSend() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session.copy(owner = "phone"),
            control = true, ready = true, draft = session.id to "Draft",
            commands = listOf(Command("check", "prompt"), Command("skill:review", "skill")),
        ))
        compose.setContent {
            Screens(ui.value) {
                if (it is Action.Edit) ui.value = ui.value.copy(draft = session.id to it.text)
                else actions.add(it)
            }
        }
        val editor = field("Message")
        editor.performTextReplacement("/missing")
        compose.onNodeWithText("No matching commands", substring = true).assertExists()
        editor.performTextReplacement("/CH")
        unavailable("/skill:review")
        control("/check").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Highlighted suggestion"))
            .performClick()
        compose.runOnIdle {
            assertEquals(session.id to "/check ", ui.value.draft)
            assertEquals(emptyList<Action>(), actions)
        }
        editor.performTextReplacement("/check sample")
        control("Send").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Send("/check sample")), actions) }
    }

    @Test fun commandInsertionIsGatedWhenAnImageArrivesAndWhenBusy() {
        fun commandButton(name: String) = label(name) and hasClickAction() and !hasSetTextAction()
        fun unavailableCommand(name: String) {
            compose.onAllNodes(commandButton(name) and isEnabled()).assertCountEquals(0)
        }
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session.copy(owner = "phone"),
            ready = true, control = true, draft = session.id to "Review the note",
            commands = listOf(Command("check", "prompt")),
        ))
        compose.setContent {
            Screens(ui.value) { action ->
                if (action is Action.Edit) ui.value = ui.value.copy(draft = session.id to action.text)
                else actions.add(action)
            }
        }
        control("Attach image").performClick()
        control("Choose photo").assertIsDisplayed().assertIsEnabled()
        control("Choose image file").assertIsDisplayed().assertIsEnabled()
        // A decoded picker result is model state; no external picker or file I/O is simulated here.
        compose.runOnIdle { ui.value = ui.value.copy(image = sampleImage) }
        unavailable("Choose photo")
        unavailable("Choose image file")
        unavailableCommand("Commands")
        unavailableCommand("/check")
        unavailable("Start subtask")
        control("Send").assertIsEnabled()
        val editor = field("Message").assert(hasText("Review the note"))
        editor.performTextReplacement("/check")
        editor.assert(hasText("/check"))
        compose.onNode(hasContentDescription("Slash command suggestions")).assertDoesNotExist()
        unavailable("Send")
        unavailableCommand("/check")
        editor.performTextReplacement("Review the note")

        compose.waitUntil(5_000) {
            compose.onAllNodes(hasContentDescription("Attached image preview")).fetchSemanticsNodes().size == 1
        }
        control("Remove image · image/png").performClick()
        compose.runOnIdle { ui.value = ui.value.copy(image = null) }
        compose.onNode(commandButton("Commands")).performClick()
        compose.onNode(commandButton("/check")).assertIsEnabled()
        compose.runOnIdle { ui.value = ui.value.copy(current = ui.value.current?.copy(busy = true)) }
        unavailableCommand("/check")
        unavailableCommand("Commands")
        unavailable("Send")
        control("Stop reply").assertIsDisplayed()
        field("Message").assert(hasText("Review the note"))
        compose.runOnIdle { assertEquals(listOf(Action.RemoveImage), actions) }
    }

    @Test fun noModelInventoryOffersNoFabricatedChoices() {
        val actions = mutableListOf<Action>()
        val options = ModelOptions("", emptyList(), "", emptyList())
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session, ready = true, control = true,
            draft = session.id to "Review the note",
        ))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        control("More options").performClick()
        unavailable("Model")
        // A reported empty inventory is different from options not having arrived yet.
        compose.runOnIdle { ui.value = ui.value.copy(options = options) }
        control("More options").performClick()
        control("Model").performClick()
        compose.onNodeWithText("No models available", substring = true).assertIsDisplayed()
        unavailable("Thinking")
        compose.runOnIdle { ui.value = ui.value.copy(current = session.copy(busy = true)) }
        field("Find a model").assertDoesNotExist()
        control("More options").performClick()
        unavailable("Model")
        compose.runOnIdle { assertEquals(emptyList<Action>(), actions) }
    }

    @Test fun copyOnlyCompletedReplies() {
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true, delta = "partial"))
        compose.setContent { Screens(ui.value) {} }
        control("Demo").performClick()
        compose.onNodeWithText("Copy last reply to clipboard").assertDoesNotExist()
        compose.runOnIdle { ui.value = ui.value.copy(messages = listOf(Message("assistant", "done"))) }
        compose.onNodeWithText("Copy last reply to clipboard").assertHasClickAction()
        val clip = replyClip("done")
        assertEquals("done", clip.getItemAt(0).text)
        assertEquals(true, clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE"))
    }

    @Test fun cloneAndReloadFromDetails() {
        val actions = mutableListOf<Action>()
        val ui = UiState(paired = true, connected = true, current = session, ready = true, control = true)
        compose.setContent { Screens(ui) { actions.add(it) } }
        for (choice in listOf("Clone session", "Reload Pi resources")) {
            control("Demo").performClick()
            control(choice).performClick()
        }
        compose.runOnIdle { assertEquals(listOf(Action.Details, Action.Clone, Action.Details, Action.Reload), actions) }
    }

    @Test fun quitNeedsConfirmation() {
        val actions = mutableListOf<Action>()
        val ui = UiState(paired = true, connected = true, current = session, ready = true, control = true)
        compose.setContent { Screens(ui) { actions.add(it) } }
        for (choice in listOf("Cancel", "Quit")) {
            control("Demo").performClick()
            control("Quit session").performClick()
            control(choice).performClick()
        }
        compose.runOnIdle { assertEquals(listOf(Action.Details, Action.Details, Action.Quit), actions) }
    }

    @Test fun compactAndStop() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true, control = true))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        control("Demo").performClick()
        control("Compact session").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("compacting", session = session.copy(busy = true, compacting = true), control = true))
        }
        unavailable("Intervene")
        unavailable("Steer now")
        unavailable("Queue next")
        control("Stop compaction").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Details, Action.Compact, Action.Abort), actions) }
    }

    @Test fun readOnlySessionDetails() {
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true))
        compose.setContent {
            Screens(ui.value) {
                assertEquals(Action.Details, it)
                ui.value = ui.value.applyFrame(Frame("details", session = session,
                    messages = listOf(Message("Automatic retry", "Off"))))
            }
        }
        control("Demo").performClick()
        compose.onNodeWithText("Automatic retry: Off").assertIsDisplayed()
        for (action in listOf("Clone session", "Reload Pi resources", "Compact session", "Quit session")) {
            unavailable(action)
        }
        control("Close").performClick()
        control("Take control").assertIsDisplayed()
    }

    @Test fun nativeButtonNeedsControl() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session, ready = true,
            commands = listOf(Command("mark-ready", "extension", "Mark ready")),
            messages = listOf(Message("assistant", "Prior note")),
        ))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        val button = control("Mark ready · /mark-ready")
        button.assertIsNotEnabled()
        compose.runOnIdle { ui.value = ui.value.copy(control = true, epoch = 3) }
        button.performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.Press("mark-ready", 3)), actions)
            ui.value = ui.value.copy(current = session.copy(busy = true))
        }
        button.assertIsNotEnabled()
        compose.runOnIdle {
            ui.value = ui.value.copy(current = session, dialog = Dialog("q", "confirm", "Confirm update", remote = true))
        }
        unavailable("Mark ready · /mark-ready")
        compose.runOnIdle {
            ui.value = ui.value.copy(dialog = null, commands = emptyList())
            assertEquals(listOf(Action.Press("mark-ready", 3)), actions)
        }
        button.assertDoesNotExist()
    }

    @Test fun extensionUpdatesInReadOnlyMode() {
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true))
        val panels = listOf(Message("warning", "Check output"), Message("status", "Ready"), Message("widget", "One\nTwo"))
        compose.setContent { Screens(ui.value) { error("Unexpected action") } }
        compose.runOnIdle { ui.value = ui.value.applyFrame(Frame("panels", session = session, panels = panels)) }
        control("Session updates").performClick()
        compose.onNodeWithText("Check output").assertIsDisplayed()
        compose.onNodeWithText("Ready").assertIsDisplayed()
        compose.onNodeWithText("One\nTwo").assertIsDisplayed()
        compose.runOnIdle { ui.value = ui.value.applyFrame(Frame("panels", session = session)) }
        control("Session updates").assertDoesNotExist()
        compose.onNodeWithText("Check output").assertDoesNotExist()
        compose.onNodeWithText("One\nTwo").assertDoesNotExist()
    }

    @Test fun editMultilineQuestion() {
        val actions = mutableListOf<Action>()
        val question = Dialog("edit", "editor", "Edit", remote = true, message = "First\nSecond")
        val ui = UiState(paired = true, connected = true, current = session, ready = true, control = true, dialog = question)
        compose.setContent { Screens(ui) { actions.add(it) } }
        compose.onNode(hasText("First\nSecond") and hasSetTextAction()).performTextReplacement("First\nThird")
        control("Submit").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Answer("edit", 0, "First\nThird")), actions) }
    }

    @Test fun answerAfterTakeover() {
        val actions = mutableListOf<Action>()
        val question = Dialog("q", "select", "Pick", remote = true, choices = listOf("First", "Second"))
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session, ready = true, dialog = question,
        ))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        compose.onNodeWithText("Pick", substring = true).assertIsDisplayed()
        control("Second").assertDoesNotExist()
        unavailable("Send")
        control("Take control").performClick()
        control("Second").assertDoesNotExist()
        compose.runOnIdle { ui.value = ui.value.copy(control = true, epoch = 4) }
        control("First").assertIsDisplayed()
        control("Second").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.Take, Action.Answer("q", 4, "Second")), actions)
            ui.value = ui.value.copy(control = false, epoch = 5)
        }
        compose.onNodeWithText("Second").assertDoesNotExist()
    }

    @Test fun backFromControllerQuestionNavigatesWithoutAnAnswerOrCancellation() {
        val actions = mutableListOf<Action>()
        val question = Dialog("q", "confirm", "Proceed?", remote = true)
        val ui = UiState(paired = true, connected = true, current = session.copy(owner = "phone"),
            ready = true, control = true, epoch = 4, dialog = question)
        compose.setContent { Screens(ui) { actions.add(it) } }
        control("Cancel").assertIsDisplayed().assertIsEnabled()
        back()
        compose.runOnIdle { assertEquals(listOf(Action.Back), actions) }
    }

    @Test fun phoneClockDoesNotBlockDenialOrCancellationBeforePcDismissal() {
        val actions = mutableListOf<Action>()
        // The PC still reports an open question although its deadline is in the phone's past.
        val confirm = Dialog("confirm", "confirm", "Proceed?", remote = true, deadline = 1L)
        val input = Dialog("input", "input", "Name", remote = true, deadline = 1L)
        val denial = Action.Answer(confirm.id, 7, "no")
        val cancel = Action.Answer(input.id, 7, null)
        val controlled = session.copy(owner = "phone")
        val dismissal = Frame("dismiss", session = controlled, epoch = 7, control = true)
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = controlled, ready = true, control = true,
            epoch = 7, dialog = confirm))
        compose.setContent {
            Screens(ui.value) { action ->
                if (action is Action.Answer) assertTrue(ui.value.canAnswer(action))
                actions.add(action)
            }
        }
        compose.onNodeWithText("Answer before ", substring = true).assertIsDisplayed()
        control("Yes").assertIsDisplayed().assertIsEnabled()
        unavailable("Send")
        control("No").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(dismissal.copy(type = "dialog", dialog = input))
        }
        field("Answer").assertIsDisplayed()
        control("Cancel").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(denial, cancel), actions)
            ui.value = ui.value.applyFrame(dismissal)
            assertFalse(ui.value.canAnswer(denial))
            assertFalse(ui.value.canAnswer(cancel))
        }
        field("Answer").assertDoesNotExist()
        control("Cancel").assertDoesNotExist()
        control("No").assertDoesNotExist()
        control("Submit").assertDoesNotExist()
    }

    @Test fun ownerSendsOnePrompt() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session.copy(owner = "phone"),
            control = true, ready = true, dialog = Dialog("id", "custom", "Terminal request"),
            draft = session.id to "Kept draft",
        ))
        compose.setContent {
            Screens(ui.value) {
                if (it is Action.Edit) ui.value = ui.value.copy(draft = session.id to it.text)
                else actions.add(it)
            }
        }
        compose.onNodeWithText("Terminal request", substring = true).assertIsDisplayed()
        unavailable("Send")
        unavailable("Submit")
        compose.runOnIdle { ui.value = ui.value.copy(dialog = null) }
        field("Message").assert(hasText("Kept draft")).performTextReplacement("Hello")
        control("Send").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Send("Hello")), actions) }
    }

    private val sampleImage = Attachment("image/png",
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABAQAAAAA3bvkkAAAACklEQVQI12NoAAAAggCB3UNq9AAAAABJRU5ErkJggg==")
}
