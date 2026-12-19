package dev.remotepi

import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ComposerSafetyTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val session = Session("draft", piId = "pi", cwd = "/work", live = true, busy = false, owner = "phone")

    @Test fun unconfirmedSlashDraftKeepsItsWarningAheadOfSuggestions() {
        val height = mutableStateOf(206.dp)
        showDock(editable("/check").copy(commands = listOf(Command("check", "extension"))), height, 1f)

        compose.onNodeWithText("Delivery not confirmed").assertIsDisplayed()
        val suggestions = compose.onNodeWithContentDescription("Slash command suggestions")
        suggestions.assertDoesNotExist()
        compose.runOnIdle { height.value = 320.dp }
        suggestions.assertIsDisplayed()
        val warning = compose.onNodeWithText("Delivery unknown. Check the conversation before sending again.").assertIsDisplayed()
        assertTrue(warning.getUnclippedBoundsInRoot().bottom <= suggestions.getUnclippedBoundsInRoot().top)
        compose.onNodeWithContentDescription("Send").assertIsEnabled()
    }

    @Test fun clippedRetainedAttachmentAndWarningKeepSendDisabled() {
        val height = mutableStateOf(112.dp)
        val image = Attachment("image/png",
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")
        showDock(editable("Retained draft").copy(image = image), height, 2f)

        val send = compose.onNodeWithContentDescription("Send")
        val editor = compose.onNodeWithContentDescription("Message")
        send.assertIsDisplayed().assertIsNotEnabled().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        editor.assertIsDisplayed().assert(hasText("Retained draft"))

        // The approved warning and decoded preview need more than the 286 dp left by a 420 dp dock.
        compose.runOnIdle { height.value = 500.dp }
        val previewLabel = "Attached image preview"
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasContentDescription(previewLabel)).fetchSemanticsNodes().size == 1
        }
        val warning = compose.onNodeWithText("Delivery unknown. Check the conversation before sending again.")
        val preview = compose.onNodeWithContentDescription(previewLabel)
        val remove = compose.onNodeWithText("Remove image · image/png")
        for (node in listOf(compose.onNodeWithText("Delivery not confirmed"), warning, preview, remove)) {
            node.assertIsDisplayed()
            assertEquals(node.getUnclippedBoundsInRoot(), node.getBoundsInRoot())
        }
        remove.assertIsEnabled().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        compose.runOnIdle {
            val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
            assertTrue(insets?.isVisible(WindowInsetsCompat.Type.ime()) == false)
        }
        send.assertIsDisplayed().assertIsEnabled().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        compose.runOnIdle { height.value = 112.dp }
        send.assertIsNotEnabled()
        editor.assertIsDisplayed().assert(hasText("Retained draft"))
    }

    @Test fun clippedDeliveryWarningBlocksInterventionButKeepsEditorAndStop() {
        val height = mutableStateOf(112.dp)
        showDock(editable("Next step").copy(current = session.copy(busy = true)), height, 2f)

        val intervene = compose.onNodeWithText("Intervene")
        intervene.assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithContentDescription("Stop reply").assertIsDisplayed().assertIsEnabled()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("Message").assertIsDisplayed().assert(hasText("Next step"))
        compose.runOnIdle { height.value = 400.dp }
        intervene.assertIsDisplayed().assertIsEnabled()
    }

    @Suppress("DEPRECATION")
    @Test fun interventionMenuKeepsWindowFocusAndBackDismissesWithoutDispatch() {
        val busy = session.copy(busy = true)
        val actions = mutableListOf<Action>()
        val ui = editable("Next step").copy(current = busy, uncertainSession = null, delta = "Working")
        val imeType = WindowInsetsCompat.Type.ime()
        var completedImeAnimations = 0
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            // Observe the host; leave Compose's own inset callback in place.
            val host = compose.activity.findViewById<View>(android.R.id.content)
            ViewCompat.setWindowInsetsAnimationCallback(
                host,
                object : WindowInsetsAnimationCompat.Callback(WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                    override fun onProgress(
                        insets: WindowInsetsCompat, runningAnimations: List<WindowInsetsAnimationCompat>,
                    ) = insets

                    override fun onEnd(animation: WindowInsetsAnimationCompat) {
                        if ((animation.typeMask and imeType) != 0) completedImeAnimations++
                    }
                },
            )
        }
        compose.setContent { Screens(ui) { actions.add(it) } }
        val decor = compose.activity.window.decorView
        fun imeVisible() = ViewCompat.getRootWindowInsets(decor)?.isVisible(imeType) == true
        fun awaitImeChange(visible: Boolean, change: () -> Unit) {
            val before = compose.runOnIdle { completedImeAnimations }
            change()
            compose.waitUntil(5_000) {
                compose.runOnIdle { completedImeAnimations > before && imeVisible() == visible }
            }
        }
        fun back() = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

        val editor = compose.onNodeWithContentDescription("Message")
        val intervene = compose.onNode(hasText("Intervene") and hasClickAction())
        val steer = compose.onNodeWithText("Steer now")
        awaitImeChange(visible = true) { editor.performTouchInput { click() } }
        intervene.assertIsDisplayed().assertIsEnabled().performTouchInput { click() }
        steer.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        editor.assertIsFocused()
        compose.runOnIdle {
            assertTrue(imeVisible())
            assertTrue(decor.hasWindowFocus())
        }

        awaitImeChange(visible = false, change = ::back)
        steer.assertDoesNotExist()
        intervene.assertIsDisplayed().assertIsEnabled().performTouchInput { click() }
        steer.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        back()
        steer.assertDoesNotExist()
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
    }

    private fun editable(draft: String) = UiState(
        paired = true, connected = true, current = session, ready = true, control = true,
        draft = session.id to draft, uncertainSession = session.id to session.piId,
    )

    private fun showDock(state: UiState, height: State<Dp>, fontScale: Float) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                RemoteTheme(dark = false) {
                    SessionDock(state, checkNotNull(state.current), compact = false, onModels = {}, dispatch = {}, question = null,
                        modifier = Modifier.width(320.dp).heightIn(max = height.value))
                }
            }
        }
    }
}
