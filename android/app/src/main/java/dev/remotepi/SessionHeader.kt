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

See assets/licenses/OpenCode.txt for the OpenCode MIT notice.
*/
package dev.remotepi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val headerButtonSize = 48.dp
private val topAppBarHeight = 64.dp

@Composable
internal fun SessionHeader(
    session: Session,
    pcHasControl: Boolean,
    compact: Boolean,
    sessionsEnabled: Boolean,
    onSessions: () -> Unit,
    onDetails: (() -> Unit)?,
    actions: List<Pair<String, () -> Unit>>,
) {
    val project = session.projectName()
    val subtitle = when {
        !pcHasControl -> project
        project.isBlank() -> "PC has control"
        else -> "$project · PC has control"
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            .heightIn(min = if (compact) headerButtonSize else topAppBarHeight)
            .semantics {
                isTraversalGroup = true
                traversalIndex = -1f
            },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onSessions, enabled = sessionsEnabled, modifier = Modifier.size(headerButtonSize)) {
            OcIcon("menu", label = "Sessions", tint = LocalContentColor.current)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            HeaderTitle(session.displayName(), subtitle, compact, onDetails)
        }
        if (actions.isNotEmpty()) {
            var expanded by remember(actions.map { it.first }) { mutableStateOf(false) }
            Box {
                IconButton(onClick = { expanded = true }, modifier = Modifier.size(headerButtonSize)) {
                    OcIcon("more", label = "More options")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    actions.forEach { (label, onClick) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            modifier = Modifier.heightIn(min = headerButtonSize),
                            onClick = { expanded = false; onClick() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderTitle(title: String, subtitle: String, compact: Boolean, onDetails: (() -> Unit)?) {
    val largeText = LocalDensity.current.fontScale >= 1.65f
    val maxLines = if (!compact && largeText) 2 else 1
    val click = if (onDetails == null) Modifier else Modifier.clickable(
        role = Role.Button,
        onClickLabel = "Session details",
        onClick = onDetails,
    )
    Surface(shape = MaterialTheme.shapes.medium, color = Color.Transparent, tonalElevation = 0.dp) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = headerButtonSize).then(click)
                .padding(horizontal = 8.dp, vertical = if (compact) 0.dp else if (largeText) 8.dp else 3.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (!compact && subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
