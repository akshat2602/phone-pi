package dev.remotepi

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class AttachmentPickerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val session = Session("live", piId = "pi", viewId = "main", name = "Review", cwd = "/work",
        live = true, busy = false, owner = "phone")
    private val other = session.copy(id = "other", piId = "other-pi", name = "Other work", owner = "pc")
    private val draft = "Check the image"
    private val epoch = 7L
    private val ui = MutableStateFlow(UiState(
        paired = true, connected = true, current = session, ready = true, control = true,
        epoch = epoch, draft = session.id to draft, sessions = listOf(session, other),
    ))
    private val actions = mutableListOf<Action>()
    private val picker = PickerRegistry()

    @Test fun photoReturnsToSameDraftAfterBackgroundAndWatchReconnect() {
        showScreens()
        choose("Choose photo", PickVisualMedia::class.java)
        val key = session.draftKey(epoch)

        // Mirror MainActivity's stop/start around the picker, with the transport replaced by frames.
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.runOnUiThread { ui.value = ui.value.disconnected() }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithText("Offline · Last update").assertIsDisplayed()
        val watched = session.copy(owner = "pc")
        val watch = beginWatch(watched, restoreFrom = key)
        compose.onNodeWithText("Checking session…").assertIsDisplayed()
        finishWatch(watch, watched)
        compose.onNodeWithText("Watching · PC has control").assertIsDisplayed()
        compose.onNodeWithText(draft).assertIsDisplayed()

        val photo = Uri.parse("content://picker.test/reconnected-photo")
        compose.runOnIdle { picker.returnUri(photo) }
        compose.runOnIdle {
            assertEquals(key, ui.value.draftKey)
            assertEquals(listOf(Action.Attach(photo, key)), actions)
        }
    }

    @Test fun fileReturnsToSameDraftWhileQuestionReplacesComposer() {
        showScreens()
        choose("Choose image file", OpenDocument::class.java)
        val question = Dialog("confirm", "confirm", "Keep this change?", remote = true)
        compose.runOnIdle {
            ui.value = ui.value.applyStreamFrame(Frame("dialog", session = session, epoch = epoch,
                control = true, dialog = question), null)
        }
        control("Yes").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithContentDescription("Message").assertDoesNotExist()

        val file = Uri.parse("content://picker.test/during-question")
        compose.runOnIdle { picker.returnUri(file) }
        control("Yes").assertIsDisplayed().assertIsEnabled()
        compose.runOnIdle {
            assertEquals(session.id to draft, ui.value.draft)
            assertEquals(listOf(Action.Attach(file, session.draftKey(epoch))), actions)
        }
    }

    @Test fun fileResultIsDiscardedAfterSwitchingSessions() {
        showScreens()
        choose("Choose image file", OpenDocument::class.java)
        control("Sessions").performClick()
        control(other.name).performClick()
        val watch = beginWatch(other)
        finishWatch(watch, other)
        compose.onNodeWithText("Watching · PC has control").assertIsDisplayed()
        assertDiscarded(other, "previous-session", listOf(Action.Refresh, Action.Open(other)))
    }

    @Test fun photoResultIsDiscardedAfterChangingViewsInTheSameSession() {
        showScreens()
        choose("Choose photo", PickVisualMedia::class.java)
        val changed = session.copy(viewId = "second-view")
        compose.runOnIdle {
            ui.value = ui.value.applyStreamFrame(Frame("snapshot", session = changed, ready = true,
                epoch = epoch, control = true, messages = listOf(Message("assistant", "New view"))), null)
        }
        compose.onNodeWithText("New view").assertIsDisplayed()
        control("Attach image").assertIsEnabled()
        assertDiscarded(changed, "previous-view", emptyList())
    }

    private fun showScreens() = compose.setContent {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
            Screens(ui.collectAsStateWithLifecycle().value) { actions.add(it) }
        }
    }

    private fun control(label: String) = compose.onNode(
        (hasText(label) or hasContentDescription(label)) and hasClickAction(),
    )

    private fun choose(label: String, contract: Class<*>) {
        control("Attach image").assertIsDisplayed().performClick()
        control(label).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(contract, picker.pending?.contract?.javaClass) }
    }

    private fun beginWatch(target: Session, restoreFrom: DraftKey? = null): SessionOpening {
        val watch = SessionOpening(RequestFrame(1, 1, Op.watch, session = target.id))
        compose.runOnIdle { ui.value = watch.begin(ui.value.copy(connected = true), restoreFrom) }
        return watch
    }

    private fun finishWatch(watch: SessionOpening, target: Session) = compose.runOnIdle {
        ui.value = ui.value.applyStreamFrame(Frame("snapshot", id = watch.request.id, session = target,
            ready = true, epoch = epoch + 1), watch)
    }

    private fun assertDiscarded(target: Session, path: String, expected: List<Action>) {
        val stale = Uri.parse("content://picker.test/$path")
        compose.runOnIdle { picker.returnUri(stale) }
        compose.onNodeWithText(draft).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(target, ui.value.current)
            assertNull(ui.value.draft)
            assertEquals(expected, actions)
        }
    }

    private class PickerRegistry : ActivityResultRegistry(), ActivityResultRegistryOwner {
        data class Launch(val requestCode: Int, val contract: ActivityResultContract<*, *>)
        override val activityResultRegistry: ActivityResultRegistry get() = this
        var pending: Launch? = null
            private set

        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
            options: ActivityOptionsCompat?) {
            check(pending == null) { "Picker launched twice before returning" }
            pending = Launch(requestCode, contract)
        }

        fun returnUri(uri: Uri) {
            val launch = checkNotNull(pending)
            pending = null
            dispatchResult(launch.requestCode, Activity.RESULT_OK, Intent().setData(uri))
        }
    }
}
