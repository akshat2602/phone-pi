package dev.remotepi

import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.WindowInsets.Type
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

private const val DraftText = "Check the return path."
private const val PartialText = "The draft is safe."
private const val Sonnet = "anthropic/claude-sonnet-4-6"
private const val Opus = "anthropic/claude-opus-4-6"

@SdkSuppress(minSdkVersion = 35)
class GalleryTest {
    @get:Rule val ui = createEmptyComposeRule()
    private var scenario: ActivityScenario<ComponentActivity>? = null
    private lateinit var activity: ComponentActivity
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val state = mutableStateOf(UiState())
    private val entry = mutableIntStateOf(0)
    private val actions = mutableListOf<Action>()
    private val editor = hasSetTextAction() and hasContentDescription("Message")
    private val notebook = Session("notebook", "notebook-pi", "Recover the draft", "/work/Notebook",
        live = true, busy = false, owner = "phone", viewId = "draft-view")
    private val parser = Session("parser", "parser-pi", "Check parser edge cases", "/work/Fieldnotes",
        live = true, busy = true, owner = "pc", viewId = "parser-view")
    private val list = UiState(paired = true, connected = true, sessions = listOf(notebook, parser) + listOf(
        "Clean up import warnings" to "Notebook", "Document backup options" to "Fieldnotes",
        "Check build on CI" to "Workshop", "Add tests for empty notebooks" to "Notebook",
    ).mapIndexed { index, (name, project) ->
        Session("saved-$index", "history-$index", name, "/work/$project", live = false, busy = false)
    })
    private val options = ModelOptions(Sonnet, listOf(Sonnet, Opus, "anthropic/claude-haiku-4-5", "openai/gpt-5.4"),
        "high", listOf("off", "low", "medium", "high"))
    private val commands = listOf(Command("check", "prompt"), Command("skill:sample", "skill"), Command("remote-child", "extension"))
    private val testResult = Message("toolResult", "bash\nPASS: blank preserves draft\nPASS: text saves draft", tool = "bash", callId = "check")
    private val editResult = Message("toolResult", "edit\n@@ -1,2 +1,3 @@\n function saveDraft(store, text) {\n+  if (!text.trim()) return;\n   store.draft = text;",
        tool = "edit", target = "draft.js", callId = "edit")
    private val finished = "Empty saves now keep the previous draft. Normal edits still save."
    private val chat = snapshot(messages = listOf(
        Message("user", "I cleared the Notebook editor to start a new note. When I reopened the app, Recover Draft brought back an empty page. What happened?"),
        Message("assistant", "The save handler overwrites the stored draft even when it gets only spaces. Recover Draft then reads those spaces, not the last text you wrote.\n\nThe check belongs at save time, before the old value is replaced."),
        Message("user", "Ignore blank saves, but keep saving normal edits. Can you test both?"),
        editResult, testResult, Message("assistant", finished),
    ))
    private val writing = snapshot(messages = listOf(
        Message("user", "Recover the draft"),
        Message("assistant", "The draft is safe. I found the last saved text."),
    ))
    private val busy = notebook.copy(name = "Check autosave", busy = true)
    private lateinit var output: File

    @After fun closeHost() { scenario?.close() }

    @Test fun renderScreens() {
        configure(360, 800, 1f)
        show(chat)
        capture("chat", finished, "2 tool results")

        tap("Sessions")
        expect(Action.Refresh)
        capture("drawer", "Live", "Saved")
        tap("New Session")
        capture("new", "Start session", "All Projects")
        tap("All Projects")
        capture("projects", "Enter full PC path", parser.cwd)
        tap(parser.cwd)
        tap("Start session")
        expect(Action.Start(parser.cwd))

        show(writing)
        openIme()
        ui.onNode(editor).performTextInput(DraftText)
        val modelName = Sonnet.substringAfterLast('/')
        val model = ui.onNodeWithText(modelName, useUnmergedTree = true)
        val modelBounds = safeBounds(model)
        val chipBounds = targetBounds("Model: $Sonnet. Thinking: high")
        val modelLine = checkSingleLine(model, modelName, modelBounds).translate(model.fetchSemanticsNode().positionOnScreen)
        check(modelBounds.enclosesLine(modelLine) && chipBounds.enclosesLine(modelLine)) {
            "Model line=$modelLine (width=${modelLine.width}px) must fit visible text=$modelBounds and chip=$chipBounds"
        }
        capture("writing", DraftText, ime = true)
        closeImeWithoutLeaving(DraftText)
        back()
        expect(Action.Back)

        show(writing.copy(draft = notebook.id to DraftText))
        tap("Model: $Sonnet. Thinking: high")
        capture("models", "Thinking", Opus)
        tap(Opus)
        expect(Action.Model(Opus))

        show(writing)
        tap("Attach image")
        capture("attach", "Choose photo", "Choose image file")

        show(writing)
        tap("Commands")
        openIme()
        ui.onNode(editor).performTextInput("/")
        closeImeWithoutLeaving("/")
        capture("commands", "Slash command suggestions", "/check")
        tap("/check")
        expect(Action.Edit("/check "))

        val runningText = "The close handler uses the same save function as autosave. I’m checking what happens when it receives only whitespace."
        val running = streaming(runningText).copy(
            messages = listOf(Message("user", "Can closing an empty editor still wipe a Notebook draft? Check autosave too.")),
            tools = listOf(Message("tool", "read", tool = "read", target = "draft.js", callId = "autosave-read")),
        )
        show(running)
        capture("running", "Stop reply", runningText, "Read file · draft.js")
        show(running.copy(draft = busy.id to DraftText))
        tap("Intervene")
        capture("steer", "Steer now", "Queue next", "Stop reply")
        tap("Steer now")
        expect(Action.Steer(DraftText))

        show(snapshot(session = notebook.copy(name = "Keep the last edit"), messages = listOf(
            Message("user", "Keep the last edit when the editor saves a blank draft."),
            Message("assistant", "Blank saves now leave the existing draft alone."), editResult, testResult,
        )))
        tap("2 tool results")
        fun reveal(title: String) {
            val scope = withinToolResult(ui.onNodeWithText(title))
            ui.onNode(hasText("Show available output") and hasClickAction() and scope)
                .performScrollTo().assertIsEnabled().assertIsDisplayed().performTouchInput { click() }
        }
        reveal("Edit file · draft.js")
        reveal("Run command")
        for (result in listOf(editResult, testResult)) {
            safeBounds(ui.onNodeWithText(result.text.substringAfter('\n')).assert(!hasClickAction()))
        }
        capture("changes", "draft.js", "@@ -1,2 +1,3 @@", "   store.draft = text;",
            "PASS: blank preserves draft", "PASS: text saves draft")

        val question = Dialog("restore-draft", "select", "Which draft should Pi restore?", remote = true,
            choices = listOf("Saved draft", "Newer autosave"))
        show(snapshot(session = busy.copy(name = "Restore a note"), dialog = question, messages = listOf(
            Message("user", "Restore my Notebook draft from before the editor closed."),
            Message("assistant", "I found the saved draft and a newer autosave. They contain different edits."),
        )))
        capture("question", question.title, "Saved draft", "Newer autosave")
        tap("Saved draft")
        expect(Action.Answer(question.id, 4, "Saved draft"))

        show(chat)
        tap("Sessions")
        tap(parser.name)
        expect(Action.Open(parser))
        capture("watch", "Watching · PC has control", "Take control",
            "An unfinished list is reported as a syntax error, even though the next keystroke could finish it.")
        ui.onNode(editor).assertDoesNotExist()
        tap("Take control")
        expect(Action.Take)

        show(snapshot(messages = listOf(
            Message("user", "Where did the draft go after I cleared the editor?"),
            Message("assistant", "The last save replaced it with whitespace. We should check for an earlier copy before changing the save handler."),
        )).copy(pendingPrompt = 8, draft = notebook.id to DraftText).disconnected())
        capture("offline", "Offline · Last update", "Delivery not confirmed", "Reconnect", DraftText)
        ui.onNode(editor).assertDoesNotExist()
        tap("Reconnect")
        expect(Action.Retry)
    }

    @Test fun busyActionsWithRealImeAtLargeText() {
        configure(320, 640, 2f)
        val pressured = streaming(PartialText).copy(
            panels = listOf(Message("status", "Autosave check")),
            commands = commands + Command("mark-ready", "extension", "Mark ready"),
        )
        show(pressured)
        openIme()
        val draft = "Check autosave"
        ui.onNode(editor).performTextInput(draft)
        val partial = hasText(PartialText)
        val transcript = ui.onNode(hasScrollToIndexAction() and hasAnyDescendant(partial), useUnmergedTree = true)
        val reply = ui.onNode(partial, useUnmergedTree = true)
        val field = ui.onNode(editor and isFocused() and hasText(draft))
        fun checkBusyBounds(choosing: Boolean) {
            val viewport = safeBounds(transcript, minHeightDp = 48)
            check(viewport.height > 48 * 3) { "Only 48 dp of transcript is visible: $viewport" }
            val replyBounds = safeBounds(reply)
            val fieldBounds = safeBounds(field, minHeightDp = 48)
            checkSingleLine(field, draft, fieldBounds)
            val stop = targetBounds("Stop reply")
            val choices = if (choosing) listOf(targetBounds("Steer now"), targetBounds("Queue next"))
                else listOf(targetBounds("Intervene"))
            check(viewport.top <= replyBounds.top && replyBounds.bottom <= viewport.bottom &&
                replyBounds.bottom <= fieldBounds.top && (choices + stop).all { fieldBounds.bottom <= it.top }) {
                "Transcript, editor or busy controls overlap: $viewport $replyBounds $fieldBounds $stop $choices"
            }
            check(choices.none { it.overlaps(stop) } && (!choosing || !choices[0].overlaps(choices[1]))) { "Busy actions overlap" }
            log("busy choosing=$choosing transcript=$viewport reply=$replyBounds editor=$fieldBounds stop=$stop actions=$choices")
        }
        ui.onNode(label("Start subtask")).assertDoesNotExist()
        checkBusyBounds(choosing = false)
        capture("busy-ime", PartialText, "Stop reply", ime = true)

        val deliveries = listOf("Steer now" to Action.Steer(draft), "Queue next" to Action.Queue(draft))
        for ((label, action) in deliveries) {
            checkBusyBounds(choosing = false)
            tap("Intervene")
            awaitIme(true)
            checkBusyBounds(choosing = true)
            tap(label)
            expect(action)
            check(insets().isVisible(Type.ime())) { "$label closed the IME" }
            safeBounds(reply)
            log("tapped $label")
        }

        targetBounds("Stop reply")
        tap("Stop reply")
        expect(Action.Abort)
        check(insets().isVisible(Type.ime())) { "Stop closed the IME" }
        tap("Intervene")
        checkBusyBounds(choosing = true)
        capture("busy-choices", PartialText, "Steer now", "Queue next", "Stop reply", ime = true)
        closeImeWithoutLeaving(draft)
        ui.onNode(label("Steer now")).assertDoesNotExist()
        ui.onNode(label("Queue next")).assertDoesNotExist()
        targetBounds("Start subtask")
        ui.runOnIdle { check(actions.filterNot { it is Action.Edit } == deliveries.map { it.second } + Action.Abort) }
        log("Stop, Steer and Queue each dispatched once; Back dismissed the IME and choices without dispatch")
        capture("busy-after-back", PartialText, "Stop reply")
    }

    private fun snapshot(session: Session = notebook, messages: List<Message> = emptyList(), dialog: Dialog? = null) =
        list.applyFrame(Frame("snapshot", session = session, control = session.owner == "phone", ready = true,
            epoch = 4, messages = messages, options = options, commands = commands, dialog = dialog))

    private fun streaming(text: String) = snapshot(busy).applyFrame(Frame("delta", session = busy,
        control = true, epoch = 4, delta = text))

    private fun show(fixture: UiState) {
        ui.runOnIdle { state.value = fixture; entry.intValue++; actions.clear() }
        ui.waitForIdle()
    }

    private fun dispatch(action: Action) {
        actions.add(action)
        when (action) {
            is Action.Edit -> state.value = state.value.copy(draft = checkNotNull(state.value.current).id to action.text)
            is Action.Open -> {
                check(action.session == parser)
                state.value = snapshot(parser, listOf(
                    Message("user", "Review the parser’s handling of unfinished input. Don’t change any files yet."),
                    Message("assistant", "An unfinished list is reported as a syntax error, even though the next keystroke could finish it.\n\nI’d keep the last valid preview while the list is open and reserve errors for input that can’t be completed. No files changed."),
                ))
            }
            Action.Back -> state.value = list
            else -> Unit // Requests are observed, not acknowledged by the fixture.
        }
    }

    private fun configure(widthDp: Int, heightDp: Int, fontScale: Float) {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Gallery requires the disposable emulator runner", args.getString("productGallery") == "true")
        check(Build.HARDWARE == "ranchu") { "Gallery requires an Android emulator" }
        val theme = args.getString("theme")
        check(theme == "light" || theme == "dark")
        // This host is only launched for the opted-in fixture, never MainActivity or PairScanner.
        val host = ActivityScenario.launch(ComponentActivity::class.java)
        scenario = host
        host.onActivity { activity = it }
        val config = activity.resources.configuration
        val metrics = activity.windowManager.maximumWindowMetrics.bounds
        check(activity.javaClass == ComponentActivity::class.java && activity.packageName == "dev.remotepi")
        check(metrics.width() == widthDp * 3 && metrics.height() == heightDp * 3 && config.densityDpi == 480 && config.fontScale == fontScale) {
            "Expected ${widthDp}×${heightDp}dp at ${fontScale} font scale; got $metrics, ${config.densityDpi}dpi, ${config.fontScale}"
        }
        check((config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) == (theme == "dark"))
        output = File(activity.cacheDir, "product-gallery")
        check(output.isDirectory || output.mkdir())
        File(output, "insets.txt").writeText("$theme ${widthDp}x${heightDp}dp fontScale=$fontScale\n")
        host.onActivity {
            it.enableEdgeToEdge()
            // Match the production host's manifest in this synthetic ComponentActivity.
            @Suppress("DEPRECATION")
            it.window.setSoftInputMode(SOFT_INPUT_ADJUST_RESIZE)
            it.setContent { key(entry.intValue) { Screens(state.value, ::dispatch) } }
        }
    }

    private fun label(text: String, substring: Boolean = false): SemanticsMatcher =
        hasText(text, substring = substring, ignoreCase = true) or hasContentDescription(text, substring = substring, ignoreCase = true)

    private fun target(text: String) = ui.onNode(label(text) and hasClickAction()).assertIsEnabled()

    private fun tap(text: String) = target(text).assertIsDisplayed().performTouchInput { click() }

    private fun targetBounds(text: String) = safeBounds(target(text), minHeightDp = 48, minWidthDp = 48)

    private fun expect(action: Action) = ui.runOnIdle {
        check(actions.lastOrNull() == action) { "Expected $action; dispatched $actions" }
    }

    private fun openIme() {
        ui.onNode(editor).assertIsDisplayed().performTouchInput { click() }
        awaitIme(true)
        safeBounds(ui.onNode(editor and isFocused()))
    }

    private fun back() = inst.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    private fun closeImeWithoutLeaving(draft: String) {
        val before = ui.runOnIdle { actions.toList() }
        back()
        awaitIme(false)
        ui.onNode(editor and hasText(draft)).assertIsDisplayed()
        ui.runOnIdle { check(actions == before) { "IME Back dispatched app actions: $actions" } }
    }

    private fun insets() = ui.runOnIdle { checkNotNull(activity.window.decorView.rootWindowInsets) }

    private fun log(line: String) = File(output, "insets.txt").appendText("$line\n")

    private fun awaitIme(visible: Boolean): WindowInsets {
        val deadline = SystemClock.uptimeMillis() + 8000
        do {
            if (insets().isVisible(Type.ime()) == visible) {
                SystemClock.sleep(350) // Wait for inset animation to finish, not just the visibility flag.
                val settled = insets()
                if (settled.isVisible(Type.ime()) == visible) return settled
            }
            SystemClock.sleep(100)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Expected real IME visibility=$visible, insets=${insets()}")
    }

    private fun checkSingleLine(interaction: SemanticsNodeInteraction, expected: String, visible: Rect): Rect {
        val results = mutableListOf<TextLayoutResult>()
        interaction.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(results)) }
        val layout = results.single()
        val line = if (layout.lineCount == 1) Rect(layout.getLineLeft(0), layout.getLineTop(0),
            layout.getLineRight(0), layout.getLineBottom(0)) else null
        val visibleEnd = if (line != null) layout.getLineEnd(0, visibleEnd = true) else -1
        val ellipsized = line != null && layout.isLineEllipsized(0)
        // The paragraph's cached width can exceed the measured size even when this line fits.
        val available = Rect(0f, 0f, minOf(layout.size.width.toFloat(), visible.width),
            minOf(layout.size.height.toFloat(), visible.height))
        check(layout.layoutInput.text.text == expected && line != null && visibleEnd == expected.length && !ellipsized &&
            line.width > 0 && line.height > 0 && available.enclosesLine(line)) {
            "Expected one visible line '$expected', got '${layout.layoutInput.text.text}': " +
                "constraints=${layout.layoutInput.constraints}, size=${layout.size}, visible=$visible, available=$available, " +
                "lines=${layout.lineCount}, line=$line, lineWidth=${line?.width}px, visibleEnd=$visibleEnd, ellipsized=$ellipsized, " +
                "overflowWidth=${layout.didOverflowWidth}, overflowHeight=${layout.didOverflowHeight}"
        }
        return line
    }

    private fun Rect.enclosesLine(line: Rect) = line.left >= left - 1f && line.right <= right + 1f &&
        line.top >= top - 1f && line.bottom <= bottom + 1f // Geometry is in physical pixels.

    private fun safeBounds(interaction: SemanticsNodeInteraction, minHeightDp: Int = 0, minWidthDp: Int = 0): Rect {
        val node = interaction.assertIsDisplayed().fetchSemanticsNode()
        val bounds = node.boundsInRoot.translate(node.positionOnScreen - node.positionInRoot)
        val safe = insets().getInsets(Type.systemBars() or Type.displayCutout() or Type.ime())
        val screen = activity.windowManager.maximumWindowMetrics.bounds
        check(bounds.width > 0 && bounds.height > 0 && bounds.width >= minWidthDp * 3 && bounds.height >= minHeightDp * 3 &&
            bounds.width >= node.size.width - 1 && bounds.height >= node.size.height - 1 &&
            bounds.left >= safe.left && bounds.top >= safe.top &&
            bounds.right <= screen.width() - safe.right && bounds.bottom <= screen.height() - safe.bottom) {
            "Clipped or undersized ${node.config}: $bounds (${node.size}) with safe insets $safe on $screen"
        }
        return bounds
    }

    private fun capture(name: String, vararg labels: String, ime: Boolean = false) {
        val current = awaitIme(ime)
        val status = current.getInsets(Type.statusBars()).top
        val cutout = checkNotNull(current.displayCutout)
        val nav = current.getInsetsIgnoringVisibility(Type.navigationBars()).bottom
        val keyboard = current.getInsets(Type.ime()).bottom
        log("$name status=$status cutout=${cutout.safeInsetTop} nav=$nav ime=$keyboard")
        check(current.isVisible(Type.statusBars()) && cutout.safeInsetTop > 0 && status >= cutout.safeInsetTop && nav > 0)
        if (ime) check(keyboard > nav) else check(current.isVisible(Type.navigationBars()))
        for (text in labels) {
            val nodes = ui.onAllNodes(label(text, substring = true), useUnmergedTree = true)
            check(nodes.fetchSemanticsNodes().indices.any { nodes[it].isDisplayed() }) { "$name: '$text' was not displayed" }
        }
        val bitmap = checkNotNull(inst.uiAutomation.takeScreenshot())
        try {
            File(output, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }
}
