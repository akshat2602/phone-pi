package dev.remotepi

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File

class GalleryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun alucard() = render(false)
    @Test fun dracula() = render(true)

    private fun render(dark: Boolean) {
        val theme = if (dark) "dracula" else "alucard"
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        val session = Session("demo", name = "Fix login", cwd = "/project/auth", live = true, busy = false, owner = "phone")
        val list = UiState(paired = true, connected = true, sessions = listOf(session.copy(owner = "pc", busy = true),
            session.copy(id = "api", name = "Update the API", cwd = "/project/server")) +
            listOf("Release notes", "Review cache limits for offline sessions", "Dark mode colors", "Fix keyboard shortcuts",
                "Check offline mode", "Update icons", "Review error messages", "Session tests").map {
                session.copy(id = it, name = it, live = false, owner = "")
            })
        val family = list.copy(sessions = list.sessions + listOf(
            session.copy(id = "child", name = "Check Firefox", parent = session.id, busy = true, owner = "pc"),
            session.copy(id = "leaf", name = "Test sign-in", parent = "child", owner = "pc")))
        val chat = list.copy(current = session, ready = true, control = true,
            options = ModelOptions("demo/Sonnet 4.6", listOf("demo/Sonnet 4.6", "demo/Opus 4.6", "demo/GPT-5.4"),
                "medium", listOf("off", "low", "medium", "high")), messages = listOf(
                Message("user", "When does the redirect happen?"),
                Message("assistant", "Only after a refresh. A new sign-in works."),
                Message("user", "Fix the login redirect after a page refresh. Add a test, too."),
                Message("assistant", "I fixed the redirect in auth.ts.\n\nThe router sent you to the login page before the app could restore your saved session.\n\nIt now waits for that session before it checks your login.\n\nAll 12 tests passed.")))
        val busy = chat.copy(current = session.copy(busy = true), draft = session.id to "Check private tabs, too.",
            messages = chat.messages + Message("user", "Can you check Firefox, too?"),
            tools = listOf(Message("tool", "bash\nRunning 2 tests\nFirefox\nSign in with email: OK\nRefresh with a valid session",
                tool = "bash", target = "npx playwright test", callId = "sample")))
        val pc = chat.copy(current = session.copy(owner = "pc"), control = false)
        val ui = mutableStateOf(UiState())
        val scale = mutableStateOf(1f)
        compose.setContent {
            val config = Configuration(LocalConfiguration.current)
            val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
            CompositionLocalProvider(LocalConfiguration provides config,
                LocalDensity provides Density(LocalDensity.current.density, scale.value)) {
                Screens(ui.value) { check(it == Action.Details) }
            }
        }
        fun capture(name: String, state: UiState, font: Float = 1f) {
            compose.runOnIdle { ui.value = state; scale.value = font }
            compose.waitForIdle()
            val root = if (name in listOf("models", "project", "details", "tree")) compose.onNode(isDialog()) else compose.onRoot()
            val bitmap = root.captureToImage().asAndroidBitmap()
            File(dir, "$theme-$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }
        capture("pair", UiState())
        capture("sessions", list)
        compose.onNodeWithText("Busy", substring = true).assertIsDisplayed()
        capture("family", family)
        compose.onNodeWithContentDescription("Expand subtasks for Fix login").performClick()
        compose.onNodeWithContentDescription("Expand subtasks for Check Firefox").performClick()
        capture("expanded", family)
        compose.onNodeWithText("New session").performClick()
        compose.onNodeWithText("Project path").performTextInput("auth")
        capture("project", family)
        compose.onNodeWithText("Cancel").performClick()
        capture("chat", chat)
        val say = Message("toolResult", "say\nThe sign-in test passed. I will check Firefox next.", tool = "say")
        capture("reply", chat.applyFrame(Frame("message", session = session, messages = listOf(say), control = true)))
        compose.onNodeWithText("The sign-in test passed. I will check Firefox next.").assertIsDisplayed()
        compose.onNodeWithText("Run say").assertDoesNotExist()
        capture("busy", busy)
        compose.onNodeWithContentDescription("Pi is working").assertIsDisplayed()
        compose.onNodeWithText("Phone control", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Show full output").performClick()
        capture("tools", busy)
        capture("handoff", pc)
        capture("delivery", pc.copy(uncertainSession = session.id to session.piId, draft = session.id to "Check Firefox, too."))
        capture("large", chat, 2f)
        capture("large-busy", busy, 2f)
        compose.onNodeWithText("Stop reply").assertIsDisplayed()
        compose.runOnIdle { ui.value = chat; scale.value = 1f }
        compose.onNodeWithContentDescription("Model: demo/Sonnet 4.6. Thinking: medium").performClick()
        compose.onNodeWithText("Thinking").assertIsDisplayed()
        capture("models", chat)
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithText("Fix login").performClick()
        capture("details", chat.copy(details = listOf(Message("Messages", "2 user · 2 assistant"),
            Message("Tools", "2 calls · 2 results"), Message("Model", "demo/Sonnet 4.6"), Message("Thinking", "medium"))))
        compose.onNodeWithContentDescription("Close").performClick()
        capture("tree", chat.copy(forkPoints = listOf(Message("assistant", "I fixed the redirect.", "one"),
            Message("user", "Add a regression test.", "two"), Message("assistant", "Try the other branch.", "three", inactive = true))))
    }
}
