package dev.remotepi

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ScreensTest {
    @get:Rule val compose = createComposeRule()
    private val session = Session("a", name = "Demo", cwd = "/work", live = true, busy = false, owner = "pc")

    @Test fun viewOnlyUntilExplicitTakeover() {
        val actions = mutableListOf<Action>()
        compose.setContent {
            Screens(UiState(paired = true, connected = true, current = session, ready = true)) { actions.add(it) }
        }
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.onNodeWithText("Take control").performClick()
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(listOf(Action.Take), actions) }
    }

    @Test fun ownerSendsOnePrompt() {
        val actions = mutableListOf<Action>()
        val ui = mutableStateOf(UiState(
            paired = true, connected = true, current = session.copy(owner = "phone"),
            control = true, ready = true, dialogOpen = true,
        ))
        compose.setContent {
            Screens(ui.value) {
                if (it is Action.Edit) ui.value = ui.value.copy(draft = session.id to it.text)
                else actions.add(it)
            }
        }
        compose.onNodeWithText("Message").performTextInput("Hello")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.runOnIdle { ui.value = ui.value.copy(dialogOpen = false) }
        compose.onNodeWithText("Send").performClick()
        compose.runOnIdle { assertEquals(listOf(Action.Send("Hello")), actions) }
    }
}
