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

Upstream: android/feature/session/src/main/kotlin/ai/opencode/feature/session/SessionViewHeader.kt
Revision: 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e
*/

package dev.remotepi.ocpreview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val headerButtonSize = 48.dp

/** The AX sizes start at about 1.65× body. */
private fun isAccessibilityFontScale(fontScale: Float): Boolean = fontScale >= 1.65f

@Composable
internal fun SessionHeaderControls(
    scene: String,
    navigationIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDraft = scene == "new"
    val title = when (scene) {
        "new" -> "New Session"
        "running" -> "Check autosave"
        "changes" -> "Keep the last edit"
        "question" -> "Restore a note"
        "watch" -> "Review the parser"
        else -> "Recover the draft"
    }
    val subtitle = if (scene == "watch") "Notebook · PC has control" else "Notebook"

    // A Material top app bar: start-aligned title, plain icon buttons, 64 dp tall.
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .heightIn(min = TOP_APP_BAR_HEIGHT),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navigationIcon()
        Box(
            Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            HeaderTitle(title, subtitle)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            when {
                !isDraft -> FloatingControl("more", "Session actions")
                else -> Spacer(Modifier.size(headerButtonSize))
            }
        }
    }
}

/** Material 3's small top app bar height. */
private val TOP_APP_BAR_HEIGHT = 64.dp

@Composable
internal fun FloatingControl(symbol: String, label: String) {
    Box(Modifier.size(headerButtonSize), contentAlignment = Alignment.Center) {
        OcIcon(symbol, label = label)
    }
}

@Composable
private fun HeaderTitle(title: String, subtitle: String) {
    val projectColor = MaterialTheme.colorScheme.onSurfaceVariant
    val fontScale = LocalDensity.current.fontScale
    val maxLines = if (isAccessibilityFontScale(fontScale)) 2 else 1
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = headerButtonSize)
                .padding(horizontal = 8.dp, vertical = if (isAccessibilityFontScale(fontScale)) 8.dp else 3.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = projectColor,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
