/*
MIT License

Copyright (c) 2026 Anomaly

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

Upstream: android/feature/session/src/main/kotlin/ai/opencode/feature/session/SessionView.kt
Revision: 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e
*/

package dev.remotepi

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import dev.remotepi.ocpreview.*

@Composable
fun OpenCodePreview(scene: String, dark: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
    val base = when (scene) {
        "drawer" -> "chat"
        "projects" -> "new"
        "models", "attach", "commands" -> "writing"
        "steer" -> "running"
        else -> scene
    }
    val composerScene = when (scene) {
        "models", "attach", "commands", "steer" -> scene
        else -> base
    }
    OcTheme(dark) {
        val colors = MaterialTheme.colorScheme
        Box(
            Modifier.fillMaxSize().background(colors.background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Column(Modifier.fillMaxSize()) {
                SessionHeaderControls(
                    scene = base,
                    navigationIcon = { FloatingControl("menu", "Sessions") },
                    modifier = Modifier.semantics {
                        isTraversalGroup = true
                        traversalIndex = -1f
                    },
                )
                OcTranscript(base, Modifier.fillMaxWidth().weight(1f))
                if (base != "question") {
                    Column(
                        Modifier.fillMaxWidth()
                            .wrapContentWidth()
                            .widthIn(max = 720.dp),
                    ) {
                        OcComposer(composerScene)
                    }
                }
            }
            when (scene) {
                "drawer", "projects", "models", "attach", "commands" -> {
                    Box(Modifier.matchParentSize()) { OcPanels(scene) }
                }
            }
        }
    }
}
