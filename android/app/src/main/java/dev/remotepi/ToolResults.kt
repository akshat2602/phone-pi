// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Anomaly. See assets/licenses/OpenCode.txt.
// Adapted from OpenCode Mobile Android at 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e:
// android/feature/transcript/src/main/kotlin/ai/opencode/feature/transcript/rows/{ToolRows,InlineRows}.kt

package dev.remotepi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val controlShape = RoundedCornerShape(4.dp)
private val metaStyle = OpenCodeTextStyles.subheadline.let { it.copy(lineHeight = it.fontSize * (22f / 17f)) }
private val codeStyle = OpenCodeTextStyles.footnote.copy(fontFamily = OcMono)
private const val maxPageChars = 1024
private const val maxPageLineBreaks = 39
private val legacyToolNames = listOf("bash", "read", "edit", "write", "ls", "grep", "find", "subagent")

private fun String.hasToolEnvelope(name: String): Boolean =
    startsWith(name) && (length == name.length || this[name.length] == '\n')

private fun toolName(message: Message): String = message.tool.ifEmpty {
    legacyToolNames.firstOrNull { message.text.hasToolEnvelope(it) }.orEmpty()
}

internal fun transcriptGroups(messages: List<Message>): List<IntRange> = buildList {
    var start = 0
    while (start < messages.size) {
        val first = messages[start]
        var end = start + 1
        if (first.role == "toolResult") {
            while (end < messages.size && messages[end].role == "toolResult" &&
                (toolName(messages[end]) == "read") == (toolName(first) == "read")) end++
        }
        add(start until end)
        start = end
    }
}

internal fun toolTitle(message: Message): String {
    val name = toolName(message)
    val action = when (name) {
        "bash" -> "Run command"
        "read" -> "Read file"
        "edit" -> "Edit file"
        "write" -> "Write file"
        "ls" -> "List files"
        "grep" -> "Search text"
        "find" -> "Find files"
        "subagent" -> "Run subagent"
        "start_pi_session" -> "Start Pi session"
        "" -> "Tool output"
        else -> "Run ${visibleToolText(name.take(96), multiline = false)}"
    }
    return if (message.target.isBlank()) action else "$action · ${visibleToolText(message.target.take(96), multiline = false)}"
}

private fun Char.needsToolEscape(multiline: Boolean): Boolean =
    !(multiline && (this == '\n' || this == '\t')) &&
        (isISOControl() || this == '\u061C' || this in '\u200E'..'\u200F' ||
            this in '\u2028'..'\u202E' || this in '\u2066'..'\u2069')

private fun visibleToolText(text: String, multiline: Boolean = true): String = buildString {
    for (char in text) {
        if (char.needsToolEscape(multiline)) {
            append("\\u")
            append(char.code.toString(16).padStart(4, '0'))
        } else append(char)
    }
}

internal class ToolOutput(private val text: String, private val start: Int) {
    val isEmpty: Boolean get() = start == text.length

    // Index the received string without copying or escaping the whole body.
    fun pages(): List<IntRange> = buildList {
        var first = start
        while (first < text.length) {
            var end = first
            var chars = 0
            var breaks = 0
            var lineEnd = first
            while (end < text.length && breaks < maxPageLineBreaks) {
                val char = text[end]
                val width = Character.charCount(Character.codePointAt(text, end))
                val escapedWidth = if (char.needsToolEscape(multiline = true)) 6 else width
                if (chars + escapedWidth > maxPageChars) break
                chars += escapedWidth
                end += width
                if (char == '\n') {
                    breaks++
                    lineEnd = end
                }
            }
            if (end < text.length && lineEnd > first) end = lineEnd
            add(first until end)
            first = end
        }
    }

    fun pageText(page: IntRange): String = visibleToolText(text.substring(page))
}

internal fun toolOutput(message: Message): ToolOutput {
    val text = message.text
    val name = toolName(message)
    // Strip only the bridge's exact envelope, not the first line of arbitrary output.
    val start = if (name.isNotEmpty() && text.hasToolEnvelope(name)) minOf(text.length, name.length + 1) else 0
    return ToolOutput(text, start)
}

@Composable
internal fun ToolGroup(messages: List<Message>) {
    if (messages.size == 1) {
        ToolResult(messages.single())
        return
    }
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val reads = messages.all { toolName(it) == "read" }
    val summary = if (reads) "${messages.size} read calls completed" else "${messages.size} tool results"
    val details = remember(messages) { messages.take(if (reads) 4 else 2).joinToString(if (reads) ", " else " · ") {
        if (reads) visibleToolText(it.target.take(96), multiline = false).ifBlank { "Read file" } else toolTitle(it)
    } }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(controlShape)
                .clickable(role = Role.Button, onClick = { expanded = !expanded })
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(details, style = metaStyle, color = colors.onSurfaceVariant)
                Text(summary, style = metaStyle.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
            }
            OcIcon(if (expanded) "down" else "right", modifier = Modifier.padding(start = 4.dp), size = 16.dp,
                tint = colors.onSurfaceVariant)
        }
        if (expanded) Column(Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            messages.forEachIndexed { index, message -> key(message.callId, index) { ToolResult(message) } }
        }
    }
}

@Composable
internal fun ToolResult(message: Message, live: Boolean = false, activity: (@Composable (String) -> Unit)? = null) {
    val active = message.role == "tool"
    val failed = message.role == "toolError"
    val colors = MaterialTheme.colorScheme
    val tint = when {
        failed -> colors.onErrorContainer
        !active -> colors.tertiary
        else -> colors.onSurfaceVariant
    }
    val output = remember(message) { toolOutput(message) }
    var expanded by remember(message.callId) { mutableStateOf(false) }
    Column(
        if (failed) Modifier.fillMaxWidth().background(colors.errorContainer, controlShape).padding(8.dp) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(toolTitle(message), style = metaStyle.copy(fontWeight = if (failed) FontWeight.Medium else FontWeight.Normal),
            color = if (failed) tint else colors.onSurface)
        when {
            active && live && activity != null -> activity("In progress")
            active -> Text("Last update", style = metaStyle, color = tint)
            else -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OcIcon(if (failed) "close" else "check", size = 16.dp, tint = tint)
                Text(if (failed) "Failed" else "Complete", style = metaStyle, color = tint)
            }
        }
        if (message.callId.isNotBlank()) Text("Call ID: ${visibleToolText(message.callId.take(160), multiline = false)}", style = codeStyle,
            color = if (failed) tint else colors.onSurfaceVariant)
        if (!output.isEmpty) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }) {
                Text(if (expanded) "Show less" else "Show available output", color = if (failed) tint else colors.onSurface)
            }
            if (expanded) ToolBody(output, active)
        } else if (!active) Text("No displayable output.", style = metaStyle,
            color = if (failed) tint else colors.onSurfaceVariant)
    }
}

@Composable
private fun ToolBody(output: ToolOutput, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    val pages = remember(output) { output.pages() }
    var selected by remember { mutableIntStateOf(0) }
    val index = selected.coerceAtMost(pages.lastIndex)
    Text(if (active) "Latest output" else "Output", style = metaStyle, color = colors.onSurfaceVariant)
    if (pages.size > 1) {
        Text("Page ${index + 1} of ${pages.size}", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = metaStyle, color = colors.onSurfaceVariant)
        Row {
            TextButton(onClick = { selected = index - 1 }, enabled = index > 0,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text("Previous page")
            }
            TextButton(onClick = { selected = index + 1 }, enabled = index < pages.lastIndex,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text("Next page")
            }
        }
    }
    val text = remember(output, index) { output.pageText(pages[index]) }
    // The wire carries plain tool text, not validated patches or test metadata.
    Text(text, Modifier.fillMaxWidth().clip(controlShape).background(colors.surfaceVariant)
        .border(0.5.dp, colors.outline, controlShape).padding(horizontal = 8.dp, vertical = 6.dp),
        style = codeStyle, color = colors.onSurface)
}
