package dev.remotepi

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RemoteThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun forgetPcColorsMeetTextContrast() {
        val schemes = mutableMapOf<Boolean, ColorScheme>()
        compose.setContent {
            for (dark in listOf(false, true)) {
                RemoteTheme(dark) {
                    val scheme = MaterialTheme.colorScheme
                    SideEffect { schemes[dark] = scheme }
                }
            }
        }
        compose.runOnIdle {
            for (dark in listOf(false, true)) {
                val colors = schemes.getValue(dark)
                val surfaces = mapOf(
                    "page" to colors.background,
                    "surface" to colors.surface,
                    "lowest container" to colors.surfaceContainerLowest,
                    "low container" to colors.surfaceContainerLow,
                    "container" to colors.surfaceContainer,
                    "high container" to colors.surfaceContainerHigh,
                    "highest container" to colors.surfaceContainerHighest,
                    "code fill" to colors.surfaceVariant,
                )
                for ((role, surface) in surfaces) {
                    assertContrast(dark, role, colors.error, surface)
                }
                assertContrast(dark, "selected fill", colors.onSurface, colors.primaryContainer)
                assertContrast(dark, "error container", colors.onErrorContainer, colors.errorContainer)
                assertContrast(dark, "inverse surface", colors.inverseOnSurface, colors.inverseSurface)
            }
        }
    }

    private fun assertContrast(dark: Boolean, role: String, foreground: Color, surface: Color) {
        val ink = foreground.luminance()
        val fill = surface.luminance()
        val ratio = (maxOf(ink, fill) + 0.05f) / (minOf(ink, fill) + 0.05f)
        assertTrue("Forget PC on $role (dark=$dark): $ratio:1", ratio >= 4.5f)
    }
}
