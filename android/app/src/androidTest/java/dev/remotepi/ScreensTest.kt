package dev.remotepi

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ScreensTest {
    @get:Rule val compose = createComposeRule()
    private val session = Session("a", name = "Demo", cwd = "/work", live = true, busy = false, owner = "pc")

    @Test fun transcriptUsesDistinctAppAndCodeFonts() {
        val state = UiState(paired = true, connected = true, current = session, ready = true,
            messages = listOf(Message("assistant", "Check labels"), Message("toolResult", "axis.kt")))
        compose.setContent { Screens(state) {} }
        fun style(text: String) = mutableListOf<TextLayoutResult>().also { results ->
            compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        }.single().layoutInput.style
        val reply = style("Check labels")
        val output = style("axis.kt")
        assertEquals(13.sp, reply.fontSize)
        assertEquals(18.sp, reply.lineHeight)
        assertEquals(12.sp, output.fontSize)
        assertEquals(CodeStyle.fontFamily, output.fontFamily)
        assertEquals(AppTypography.bodyMedium.fontFamily, reply.fontFamily)
    }

    @Test fun interruptedSendKeepsTheDraftWithItsSession() {
        val lost = UiState(paired = true, connected = true, current = session, control = true,
            draft = session.id to "Check Firefox", pendingPrompt = 8).disconnected().disconnected()
        val ui = mutableStateOf(lost.copy(connected = true))
        compose.setContent { Screens(ui.value) { error("Unexpected action") } }
        compose.onNodeWithText("Delivery unknown.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Check Firefox").assertIsDisplayed()
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.runOnIdle { ui.value = ui.value.copy(current = session.copy(id = "other")) }
        compose.onNodeWithText("Delivery unknown.", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Check Firefox").assertDoesNotExist()
    }

    @Test fun offlineSessionCannotTakeControl() {
        val actions = mutableListOf<Action>()
        compose.setContent { Screens(UiState(paired = true, current = session, control = true)) { actions.add(it) } }
        compose.onNodeWithText("Take control").assertDoesNotExist()
        compose.onNodeWithContentDescription("Message").assertDoesNotExist()
        compose.onNodeWithText("Reconnect").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Retry), actions) }
    }

    @Test fun inspectToolOutputAndKeepErrorsVisible() {
        val long = "read\n" + "status\n".repeat(9) + "latest line"
        compose.setContent {
            Screens(UiState(paired = true, connected = true, current = session, ready = true,
                messages = listOf(Message("toolResult", long, tool = "read", target = "axis.kt"), Message("toolError", "Check failed")))) {}
        }
        compose.onNodeWithText("Read file · axis.kt").assertIsDisplayed()
        compose.onNodeWithText("status\nlatest line").assertIsDisplayed()
        compose.onNodeWithText("Check failed").assertIsDisplayed()
        compose.onNodeWithText("Show full output").performClick()
        compose.onNodeWithText("Show less").performClick()
        compose.onNodeWithText("Show full output").assertExists()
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
        compose.onNodeWithContentDescription("Pi is working").assertIsDisplayed()
        compose.onNodeWithText("Release").assertDoesNotExist()
        compose.onNodeWithText("Steer now").assertHasClickAction().assertIsDisplayed()
        compose.onNodeWithText("Queue next").assertHasClickAction().assertIsDisplayed()
        compose.onNodeWithText("Stop reply").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Abort), actions) }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Release").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Abort, Action.Release), actions) }
    }

    @Test fun longTranscriptKeepsAccessibleControlsAndScrollPosition() {
        val messages = List(2000) { Message("assistant", "Reply $it") }
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session, ready = true, messages = messages,
        ))
        compose.setContent { Screens(ui.value) {} }
        compose.onNodeWithText("Reply 1999").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back to sessions").assertHasClickAction()
        compose.onNodeWithText("Demo").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithText("Read only · PC has control")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        val history = compose.onNode(hasScrollToIndexAction())
        history.performScrollToIndex(messages.size)
        compose.onNodeWithText("Reply 0").assertIsDisplayed()
        compose.runOnIdle { ui.value = ui.value.copy(messages = messages + Message("assistant", "Latest")) }
        compose.onNodeWithText("Reply 0").assertIsDisplayed()
        compose.onNodeWithText("Take control").assertHasClickAction().assertIsDisplayed()
        history.performScrollToIndex(0)
        compose.onNodeWithText("Latest").assertIsDisplayed()
    }

    @Test fun expandTreeAndCompleteProjectPath() {
        val child = session.copy(id = "b", name = "Notes", cwd = "/work/Docs", parent = session.id)
        val actions = mutableListOf<Action>()
        compose.setContent {
            Screens(UiState(paired = true, connected = true, sessions = listOf(child, session))) { actions.add(it) }
        }
        compose.onNodeWithText("Notes").assertDoesNotExist()
        compose.onNodeWithContentDescription("Expand subtasks for Demo").performClick()
        compose.onNodeWithText("Notes").assertIsDisplayed()
        compose.onNodeWithContentDescription("Collapse subtasks for Demo").performClick()
        compose.onNodeWithText("New session").performClick()
        compose.onNodeWithText("Project path").performTextInput("docs")
        compose.onNodeWithText("Start").assertIsNotEnabled()
        compose.onNodeWithText("/work/Docs").performClick()
        compose.onNodeWithText("Start").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Start(child.cwd)), actions) }
    }

    @Test fun searchKeepsParentAndProjectActions() {
        val child = session.copy(id = "b", name = "Notes", cwd = "/work/Docs", parent = session.id)
        val actions = mutableListOf<Action>()
        compose.setContent {
            Screens(UiState(paired = true, connected = true, sessions = listOf(session, child))) { actions.add(it) }
        }
        val search = compose.onNodeWithContentDescription("Search sessions or projects")
        search.performTextInput("other")
        compose.onNodeWithText("No matching sessions.").assertExists()
        search.performTextReplacement("NOTES")
        compose.onNodeWithText("Demo").assertDoesNotExist()
        compose.onNodeWithContentDescription("Parent: Demo").performScrollTo().performClick()
        search.assertIsDisplayed().performTextReplacement("/docs")
        compose.onNodeWithContentDescription("New session here").performScrollTo().performClick()
        compose.onNodeWithText("Start").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Open(session), Action.Start(child.cwd)), actions) }
    }

    @Test fun viewOnlyUntilExplicitTakeover() {
        val actions = mutableListOf<Action>()
        compose.setContent {
            Screens(UiState(paired = true, connected = true, current = session, ready = true)) { actions.add(it) }
        }
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithContentDescription("Message").assertDoesNotExist()
        compose.onNodeWithText("Take control").performClick()
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithContentDescription("Message").assertDoesNotExist()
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
        compose.onNodeWithText("Start subtask").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("related", session = session, control = true, sessions = listOf(child)))
        }
        compose.onNodeWithContentDescription("Subtask: Research").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("snapshot", session = child, sessions = listOf(session)))
        }
        compose.onNodeWithText("Start subtask").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back to Demo").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.Child("Review the changes"), Action.Open(child), Action.Open(session)), actions)
        }
    }

    @Test fun forkSelectsTheEntryAndClosesOnHandoff() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true, control = true))
        val points = Frame("forkPoints", session = session, control = true, messages = listOf(
            Message("assistant", "Reply", "b"), Message("assistant", "Earlier", "c", inactive = true),
        ))
        compose.setContent {
            Screens(ui.value) {
                actions.add(it)
                if (it == Action.ForkPoints) ui.value = ui.value.applyFrame(points)
            }
        }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Tree").performClick()
        compose.onNodeWithText("Fork here").performClick()
        compose.onNodeWithText("Other branch").assertExists()
        compose.onAllNodesWithText("Open")[1].performClick()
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
        compose.onNodeWithContentDescription("Search sessions or projects").performTextReplacement("brancha")
        compose.onNodeWithText("BranchA").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("snapshot", session = live, control = true, epoch = 1, ready = true))
        }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Rename").performClick()
        compose.onNodeWithText("Session name").performTextReplacement("Renamed")
        compose.runOnIdle { ui.value = ui.value.copy(control = false, epoch = 2) }
        compose.onNodeWithText("Save").assertDoesNotExist()
    }

    @Test fun renameNeedsControlAndAName() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        compose.onNodeWithText("Rename").assertDoesNotExist()
        compose.runOnIdle { ui.value = ui.value.copy(control = true, epoch = 2) }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Rename").performClick()
        compose.onNodeWithText("Session name").performTextReplacement(" ")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Session name").performTextReplacement(" Mobile ")
        compose.onNodeWithText("Save").performClick()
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
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithText("Steer now").performClick()
        compose.onNodeWithText("Queue next").assertIsNotEnabled()
        compose.onNodeWithText("Steer now").assertIsNotEnabled()
        compose.runOnIdle { ui.value = ui.value.applyFrame(Frame("error", id = 5, error = "Try again")) }
        compose.onNodeWithText("Queue next").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Steer("Next"), Action.Queue("Next")), actions) }
    }

    @Test fun modelOptionsCloseOnHandoff() {
        val actions = mutableListOf<Action>()
        val options = ModelOptions("pc/a", listOf("pc/a", "pc/b"), "low", listOf("low", "high"))
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session.copy(owner = "phone"),
            control = true, ready = true, options = options,
        ))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        compose.onNodeWithContentDescription("Model: pc/a. Thinking: low").performClick()
        compose.onNodeWithText("pc/a").assertIsNotEnabled()
        compose.onNodeWithText("Find a model").performTextInput("missing")
        compose.onNodeWithText("No matching models.").assertExists()
        compose.onNodeWithText("Find a model").performTextReplacement("PC/B")
        compose.onNodeWithText("pc/a").assertDoesNotExist()
        compose.onNodeWithText("pc/b").performClick()
        compose.runOnIdle { ui.value = ui.value.copy(options = options.copy(model = "pc/b")) }
        compose.onNodeWithText("pc/b").assertIsNotEnabled()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("high", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        compose.onNodeWithText("high").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.Model("pc/b"), Action.Thinking("high")), actions)
            ui.value = ui.value.copy(control = false, epoch = 2)
        }
        compose.onNodeWithText("Model and thinking").assertDoesNotExist()
    }

    @Test fun selectProjectCommandBeforeSend() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session.copy(owner = "phone"),
            control = true, ready = true, commands = listOf(Command("check", "prompt")),
        ))
        compose.setContent {
            Screens(ui.value) {
                if (it is Action.Edit) ui.value = ui.value.copy(draft = session.id to it.text)
                else actions.add(it)
            }
        }
        compose.onNodeWithContentDescription("Message").performTextInput("/ch")
        compose.onNodeWithText("/check · prompt").performClick()
        compose.runOnIdle { assertEquals(session.id to "/check ", ui.value.draft) }
        compose.onNodeWithText("Send").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Send("/check ")), actions) }
    }

    @Test fun copyOnlyCompletedReplies() {
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true, delta = "partial"))
        compose.setContent { Screens(ui.value) {} }
        compose.onNodeWithText("Demo").performClick()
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
            compose.onNodeWithText("Demo").performClick()
            compose.onNodeWithText(choice).performClick()
        }
        compose.runOnIdle { assertEquals(listOf(Action.Details, Action.Clone, Action.Details, Action.Reload), actions) }
    }

    @Test fun quitNeedsConfirmation() {
        val actions = mutableListOf<Action>()
        val ui = UiState(paired = true, connected = true, current = session, ready = true, control = true)
        compose.setContent { Screens(ui) { actions.add(it) } }
        for (choice in listOf("Cancel", "Quit")) {
            compose.onNodeWithText("Demo").performClick()
            compose.onNodeWithText("Quit session").performClick()
            compose.onNodeWithText(choice).performClick()
        }
        compose.runOnIdle { assertEquals(listOf(Action.Details, Action.Details, Action.Quit), actions) }
    }

    @Test fun compactAndStop() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true, control = true))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        compose.onNodeWithText("Demo").performClick()
        compose.onNodeWithText("Compact session").performClick()
        compose.runOnIdle {
            ui.value = ui.value.applyFrame(Frame("compacting", session = session.copy(busy = true, compacting = true), control = true))
        }
        compose.onNodeWithText("Steer now").assertDoesNotExist()
        compose.onNodeWithText("Stop compaction").performClick()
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
        compose.onNodeWithText("Demo").performClick()
        compose.onNodeWithText("Automatic retry: Off").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithText("Take control").assertIsDisplayed()
    }

    @Test fun nativeButtonNeedsControl() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session, ready = true,
            commands = listOf(Command("mark-ready", "extension", "Mark ready")),
        ))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        val button = compose.onNodeWithText("Mark ready · /mark-ready")
        button.assertIsNotEnabled()
        compose.runOnIdle { ui.value = ui.value.copy(control = true, epoch = 3) }
        button.performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.Press("mark-ready", 3)), actions)
            ui.value = ui.value.copy(current = session.copy(busy = true))
        }
        button.assertIsNotEnabled()
    }

    @Test fun extensionUpdatesInReadOnlyMode() {
        val ui = mutableStateOf(UiState(paired = true, connected = true, current = session, ready = true))
        val panels = listOf(Message("warning", "Check output"), Message("status", "Ready"), Message("widget", "One\nTwo"))
        compose.setContent { Screens(ui.value) { error("Unexpected action") } }
        compose.runOnIdle { ui.value = ui.value.applyFrame(Frame("panels", session = session, panels = panels)) }
        compose.onNodeWithText("Extensions (3) · warning: Check output").performClick()
        compose.onNodeWithText("Ready").assertIsDisplayed()
        compose.onNodeWithText("One\nTwo").assertIsDisplayed()
        compose.runOnIdle { ui.value = ui.value.applyFrame(Frame("panels", session = session)) }
        compose.onNodeWithText("Extension updates").assertDoesNotExist()
    }

    @Test fun editMultilineQuestion() {
        val actions = mutableListOf<Action>()
        val question = Dialog("edit", "editor", "Edit", remote = true, message = "First\nSecond")
        val ui = UiState(paired = true, connected = true, current = session, ready = true, control = true, dialog = question)
        compose.setContent { Screens(ui) { actions.add(it) } }
        compose.onNodeWithText("First\nSecond").performTextReplacement("First\nThird")
        compose.onNodeWithText("Submit").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Answer("edit", 0, "First\nThird")), actions) }
    }

    @Test fun answerAfterTakeover() {
        val actions = mutableListOf<Action>()
        val question = Dialog("q", "select", "Pick", remote = true, choices = listOf("First", "Second"))
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session, ready = true, dialog = question,
        ))
        compose.setContent { Screens(ui.value) { actions.add(it) } }
        compose.onNodeWithText("Second").assertDoesNotExist()
        compose.runOnIdle { ui.value = ui.value.copy(control = true, epoch = 4) }
        compose.onNodeWithText("Second").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Action.Answer("q", 4, "Second")), actions)
            ui.value = ui.value.copy(control = false, epoch = 5)
        }
        compose.onNodeWithText("Second").assertDoesNotExist()
    }

    @Test fun ownerSendsOnePrompt() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session.copy(owner = "phone"),
            control = true, ready = true, dialog = Dialog("id", "custom", "Test"),
        ))
        compose.setContent {
            Screens(ui.value) {
                if (it is Action.Edit) ui.value = ui.value.copy(draft = session.id to it.text)
                else actions.add(it)
            }
        }
        compose.onNodeWithContentDescription("Message").performTextInput("Hello")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.runOnIdle { ui.value = ui.value.copy(dialog = null) }
        compose.onNodeWithText("Send").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Send("Hello")), actions) }
    }
}
