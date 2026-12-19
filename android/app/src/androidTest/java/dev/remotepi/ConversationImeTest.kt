package dev.remotepi

import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ConversationImeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Suppress("DEPRECATION")
    @Test fun busyActionsKeepTheKeyboardOpenAndBackDismissesItFirst() {
        val session = Session("busy", name = "Notes", cwd = "/work", live = true, busy = true, owner = "phone")
        val ui = UiState(paired = true, connected = true, current = session, ready = true, control = true,
            delta = "Still working", draft = session.id to "Next step")
        val actions = mutableListOf<Action>()
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            // Mirror the production Activity's adjustResize manifest setting on the test host.
            compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        // GalleryTest owns the 320×640 dp / 200% geometry check on a matching system configuration.
        compose.setContent { Screens(ui) { actions.add(it) } }

        val decor = compose.activity.window.decorView
        fun imeVisible(): Boolean = compose.runOnIdle {
            ViewCompat.getRootWindowInsets(decor)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        fun action(name: String) = compose.onNode((hasText(name) or hasContentDescription(name)) and hasClickAction())
            .assertIsEnabled()
        fun tap(node: SemanticsNodeInteraction) = node.assertIsDisplayed().performTouchInput { click() }

        val editor = compose.onNodeWithContentDescription("Message")
        tap(editor)
        compose.waitUntil(5_000) { imeVisible() }
        editor.assertIsFocused()
        val partial = compose.onNodeWithText("Still working").assertIsDisplayed()
        tap(action("Stop reply"))
        assertTrue("Stop must be reachable without dismissing the IME", imeVisible())
        for (name in listOf("Steer now", "Queue next")) {
            tap(action("Intervene"))
            assertTrue("The intervention menu must be reachable with the IME visible", imeVisible())
            tap(action(name))
            assertTrue("$name must work without dismissing the IME", imeVisible())
            partial.assertIsDisplayed()
        }
        compose.runOnIdle { assertEquals(listOf(Action.Abort, Action.Steer("Next step"), Action.Queue("Next step")), actions) }

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) { !imeVisible() }
        partial.assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(Action.Abort, Action.Steer("Next step"), Action.Queue("Next step")), actions) }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.runOnIdle {
            assertEquals(listOf(Action.Abort, Action.Steer("Next step"), Action.Queue("Next step"), Action.Back), actions)
        }
    }
}
