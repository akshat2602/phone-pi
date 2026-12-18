package dev.remotepi

import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.WindowInsets.Type
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File

class GalleryTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun renderPreview() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val theme = checkNotNull(args.getString("theme"))
        val mode = checkNotNull(args.getString("mode"))
        val scenes = checkNotNull(args.getString("scenes")).split(',')
        val dark = theme == "dark"
        val activity = ui.activity
        val decor = activity.window.decorView
        val config = activity.resources.configuration
        val density = activity.resources.displayMetrics.density
        val log = File(activity.cacheDir, "insets.txt")
        log.writeText("$mode $theme ${config.screenWidthDp}x${config.screenHeightDp}dp density=$density fontScale=${config.fontScale}\n")
        check(activity.packageName == "dev.remotepi.ocpreview")
        check(config.screenWidthDp == 360 && config.fontScale == 1f && density == 3f)
        check((config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) == dark)
        inst.runOnMainSync { activity.enableEdgeToEdge() }

        val shown = mutableStateOf(scenes.first())
        ui.setContent { key(shown.value) { OpenCodePreview(scene = shown.value, dark = dark) } }
        fun insets() = ui.runOnIdle { checkNotNull(decor.rootWindowInsets) }
        fun measure(label: String, current: WindowInsets) {
            val cutout = current.displayCutout
            val status = current.getInsets(Type.statusBars()).top
            val nav = current.getInsetsIgnoringVisibility(Type.navigationBars()).bottom
            val ime = current.getInsets(Type.ime()).bottom
            log.appendText("$label status=$status cutout=${cutout?.safeInsetTop} hole=${cutout?.boundingRects} nav=$nav navVisible=${current.isVisible(Type.navigationBars())} ime=$ime imeVisible=${current.isVisible(Type.ime())}\n")
            check(current.isVisible(Type.statusBars()) && status > 0 && cutout != null && cutout.safeInsetTop > 0)
            check(status >= cutout.safeInsetTop) { "$label: status bar $status px clips the ${cutout.safeInsetTop} px cutout inset" }
            check(nav > 0)
            if (!current.isVisible(Type.ime())) check(current.isVisible(Type.navigationBars()))
        }
        fun settleIme(visible: Boolean): WindowInsets {
            repeat(60) {
                if (insets().isVisible(Type.ime()) == visible) {
                    SystemClock.sleep(500)
                    val current = insets()
                    if (current.isVisible(Type.ime()) == visible) return current
                }
                SystemClock.sleep(100)
            }
            measure("IME timeout: expected visible=$visible", insets())
            error("Expected real IME visibility=$visible")
        }
        fun capture(scene: String) {
            // Assert the resting viewport, without scrolling or interacting before capture.
            val labels = when (scene) {
                "chat" -> listOf("Notebook fixture", "2 tests passed")
                "drawer" -> listOf("Live", "Saved")
                "new" -> listOf("All Projects")
                "projects" -> listOf("Enter full PC path")
                "writing" -> listOf("Check the return path.")
                "models" -> listOf("Anthropic", "Sonnet 4.6")
                "attach" -> listOf("Choose photo")
                "commands" -> listOf("Slash command suggestions", "/check")
                "running" -> listOf("Stop reply")
                "steer" -> listOf("Steer now", "Queue next", "Stop reply")
                "changes" -> listOf("PASS: blank preserves draft")
                "question" -> listOf("Extension question")
                "watch" -> listOf("Watching · PC has control")
                "offline" -> listOf("Offline · Last update")
                else -> error("No smoke assertion for scene $scene")
            }
            for (label in labels) {
                val matches = ui.onAllNodes(
                    hasText(label, substring = true) or hasContentDescription(label, substring = true),
                    useUnmergedTree = true,
                )
                check(matches.fetchSemanticsNodes().indices.any { matches[it].isDisplayed() }) {
                    "$scene ($mode/$theme): no displayed text or accessibility label containing '$label'"
                }
            }
            if (scene == "chat") {
                fun assertTextStyle(text: String, size: TextUnit, weight: FontWeight) {
                    val layouts = mutableListOf<TextLayoutResult>()
                    ui.onNode(hasText(text), useUnmergedTree = true)
                        .assertIsDisplayed()
                        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(layouts)) }
                    val style = layouts.single().layoutInput.style
                    check(style.fontSize == size && style.fontWeight == weight) {
                        "chat ($mode/$theme), '$text': expected $size $weight, got ${style.fontSize} ${style.fontWeight}"
                    }
                }
                assertTextStyle("Recover the draft", 16.sp, FontWeight.Medium)
                assertTextStyle("Empty saves now keep the previous draft. Normal edits still save.", 15.sp, FontWeight.Normal)
            }
            val bitmap = checkNotNull(inst.uiAutomation.takeScreenshot())
            try {
                check(bitmap.width == 1080 && bitmap.height == 2400)
                File(activity.cacheDir, "$scene-$theme.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
        }

        for (scene in scenes) {
            ui.runOnIdle { shown.value = scene }
            ui.waitForIdle()
            if (scene != "writing") {
                measure(scene, settleIme(false))
                capture(scene)
                continue
            }

            val before = insets()
            measure("writing-before", before)
            val editable = hasSetTextAction()
            val focused = ui.onNode(editable and isFocused(), useUnmergedTree = true)
            if (!before.isVisible(Type.ime())) {
                val field = if (ui.onAllNodes(editable and isFocused(), useUnmergedTree = true).fetchSemanticsNodes().size == 1) {
                    focused
                } else {
                    ui.onNode(editable, useUnmergedTree = true)
                }
                field.assertIsDisplayed().performTouchInput { click() }
            }
            val open = settleIme(true)
            measure(scene, open)
            val editor = focused.assertIsDisplayed().fetchSemanticsNode().boundsInWindow
            val imeTop = ui.runOnIdle { decor.height } - open.getInsets(Type.ime()).bottom
            log.appendText("writing-focused-editor=$editor imeTop=$imeTop\n")
            check(editor.height > 0f && editor.width > 0f && editor.bottom <= imeTop)
            capture(scene)
            inst.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            measure("writing-after-back", settleIme(false))
        }
    }
}
