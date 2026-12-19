package dev.remotepi

import android.content.ActivityNotFoundException
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.app.ActivityOptionsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DialogContentDimTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun hostedAlertsStaySecureWithoutNativeDimAndDismissNormally() {
        val state = mutableStateOf(UiState(verifyAccess = true, error = "Access denied"))
        val actions = mutableListOf<Action>()
        ActivityScenario.launch(ComponentActivity::class.java).use { host ->
            lateinit var activity: ComponentActivity
            fun installScreens() = host.onActivity {
                activity = it
                it.window.addFlags(FLAG_SECURE)
                it.enableEdgeToEdge()
                it.setContent {
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides UnavailablePicker) {
                        Screens(state.value) { action -> actions.add(action) }
                    }
                }
            }
            fun hostAppearance() = compose.runOnIdle {
                val window = activity.window
                assertTrue(window.attributes.flags and FLAG_SECURE != 0)
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars to bars.isAppearanceLightNavigationBars
            }
            installScreens()
            val normalAppearance = hostAppearance()
            fun button(label: String) = compose.onNode((hasText(label) or hasContentDescription(label)) and hasClickAction())
            fun checkOpen(title: String) {
                compose.onNode(hasText(title) and hasAnyAncestor(isDialog())).assertIsDisplayed()
                assertEquals(normalAppearance, hostAppearance())
                compose.runOnIdle { assertDialogFlags(nativeDim = false) }
            }
            fun checkClosed(title: String) {
                compose.onNodeWithText(title).assertDoesNotExist()
                assertEquals(normalAppearance, hostAppearance())
                compose.runOnIdle { assertNull(dialogWindow()) }
            }
            fun dismissWith(label: String) {
                compose.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            }
            fun checkForget() {
                button("Forget PC").performScrollTo().performClick()
                checkOpen("Forget this PC?")
            }

            checkForget()
            dismissWith("Cancel")
            checkClosed("Forget this PC?")
            checkForget()
            host.recreate()
            installScreens()
            checkClosed("Forget this PC?")
            checkForget()
            dismissWith("Cancel")
            checkClosed("Forget this PC?")

            val session = Session("fixture", name = "Demo", cwd = "/work", live = true, busy = false, owner = "phone")
            compose.runOnIdle { state.value = UiState(paired = true, connected = true, current = session, ready = true, control = true) }
            button("More options").performClick()
            button("Rename").performClick()
            checkOpen("Rename session")
            val renameWindow = compose.runOnIdle { checkNotNull(dialogWindow()) }
            val rename = renameWindow.decorView
            val hostDecor = activity.window.decorView
            val ime = WindowInsetsCompat.Type.ime()
            fun renameReady(): Boolean {
                val windows = WindowInspector.getGlobalWindowViews()
                return windows.size == 2 && rename in windows && hostDecor in windows &&
                    rename.hasWindowFocus() && !hostDecor.hasWindowFocus()
            }
            fun imeVisible(): Boolean? {
                val dialogInsets = ViewCompat.getRootWindowInsets(rename) ?: return null
                val hostInsets = ViewCompat.getRootWindowInsets(hostDecor) ?: return null
                return dialogInsets.isVisible(ime) || hostInsets.isVisible(ime)
            }

            compose.waitUntil("Rename focused with no menu window and known IME state", 5_000) {
                compose.runOnUiThread { renameReady() && imeVisible() != null }
            }
            if (compose.runOnUiThread { checkNotNull(imeVisible()) }) {
                compose.runOnUiThread { WindowCompat.getInsetsController(renameWindow, rename).hide(ime) }
                compose.waitUntil("IME hidden without closing Rename", 5_000) {
                    compose.runOnUiThread { imeVisible() == false }
                }
                checkOpen("Rename session")
            }
            compose.waitUntil("Rename focused with no menu window and IME hidden", 5_000) {
                compose.runOnUiThread { renameReady() && imeVisible() == false }
            }
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            // Focus can be reported before Android settles input routing after the popup closes.
            instrumentation.uiAutomation.waitForIdle(500, 5_000)
            compose.runOnUiThread {
                assertTrue("Rename must still be ready for Back after platform idle", renameReady() && imeVisible() == false)
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitUntil("Rename window detached and host refocused", 5_000) {
                compose.runOnUiThread { !rename.isAttachedToWindow && activity.hasWindowFocus() }
            }
            checkClosed("Rename session")
            button("Demo").performClick()
            button("Quit session").performClick()
            checkOpen("Quit this session?")
            dismissWith("Cancel")
            checkClosed("Quit this session?")
            button("Attach image").performClick()
            button("Choose image file").performClick()
            checkOpen("Cannot choose image")
            dismissWith("Close")
            checkClosed("Cannot choose image")
            compose.runOnIdle { assertEquals(listOf(Action.Details), actions) }
        }
    }

    @Test fun alertWithoutContentHostKeepsNativeDimming() {
        ActivityScenario.launch(ComponentActivity::class.java).use { host ->
            host.onActivity {
                it.window.addFlags(FLAG_SECURE)
                it.setContent { RemoteTheme(dark = false) { ForgetDialog(dismiss = {}) { error("Unexpected action") } } }
            }
            compose.onNodeWithText("Forget this PC?").assertIsDisplayed()
            compose.runOnIdle { assertDialogFlags(nativeDim = true) }
        }
    }
}

private fun assertDialogFlags(nativeDim: Boolean) {
    val flags = checkNotNull(dialogWindow()).attributes.flags
    assertTrue("Compose AlertDialog must inherit FLAG_SECURE", flags and FLAG_SECURE != 0)
    assertEquals("Native dim belongs only to the nonhost fallback", nativeDim, flags and FLAG_DIM_BEHIND != 0)
}

private fun dialogWindow(): Window? =
    WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull { it.dialogWindow() }

private fun View.dialogWindow(): Window? {
    if (this is DialogWindowProvider) return window
    if (this is ViewGroup) for (index in 0 until childCount) {
        getChildAt(index).dialogWindow()?.let { return it }
    }
    return null
}

private object UnavailablePicker : ActivityResultRegistry(), ActivityResultRegistryOwner {
    override val activityResultRegistry: ActivityResultRegistry get() = this

    override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
        options: ActivityOptionsCompat?) {
        throw ActivityNotFoundException()
    }
}
