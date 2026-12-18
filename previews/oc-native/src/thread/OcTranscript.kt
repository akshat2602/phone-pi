// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Anomaly
// Adapted for the isolated Remote Pi preview. See origins.md and ../../LICENSE.OpenCode.

package dev.remotepi.ocpreview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

private val readableColumnWidth = 720.dp
private val gutter = 16.dp
private val controlShape = RoundedCornerShape(4.dp)
private val proseStyle = OpenCodeTextStyles.body.copy(lineHeight = 1.28.em)
private val transcriptMetaStyle = OpenCodeTextStyles.subheadline.let {
    it.copy(lineHeight = it.fontSize * (22f / 17f))
}
private val toolCodeStyle = OpenCodeTextStyles.footnote.copy(fontFamily = OcMono)

@Composable
fun OcTranscript(scene: String, modifier: Modifier) {
    val rows = transcriptRows(scene)
    BoxWithConstraints(modifier) {
        val dockCap = maxHeight * 0.8f
        val turnFraction = if (maxWidth < 340.dp || LocalDensity.current.fontScale >= 1.5f) 1f else 0.8f
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            key(scene) {
                LazyColumn(
                    reverseLayout = true,
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("transcript-list"),
                    contentPadding = PaddingValues(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(rows.asReversed()) { row ->
                        val rowModifier = Modifier
                            .fillMaxWidth()
                            .wrapContentWidth()
                            .widthIn(max = readableColumnWidth)
                            .fillMaxWidth()
                            .padding(horizontal = gutter)
                        Box(rowModifier, contentAlignment = Alignment.TopStart) { row(turnFraction) }
                    }
                }
            }
            if (scene == "question") {
                RequestDock(Modifier.widthIn(max = readableColumnWidth).fillMaxWidth().heightIn(max = dockCap))
            }
        }
    }
}

private fun transcriptRows(scene: String): List<@Composable (Float) -> Unit> = when (scene) {
    "new" -> emptyList()
    "writing" -> listOf(
        { fraction -> UserTurn("Recover the draft", fraction) },
        { fraction -> PiTurn { Prose("The draft is safe. I found the last saved text.", fraction) } },
    )
    "running" -> listOf(
        { fraction -> UserTurn("Can closing an empty editor still wipe a Notebook draft? Check autosave too.", fraction) },
        { fraction ->
            PiTurn {
                Prose("The close handler uses the same save function as autosave. I’m checking what happens when it receives only whitespace.", fraction)
                WorkingIndicator("Checking the autosave path")
            }
        },
    )
    "changes" -> listOf(
        { fraction -> UserTurn("Keep the last edit when the editor saves a blank draft.", fraction) },
        { fraction ->
            PiTurn {
                Prose("Blank saves now leave the existing draft alone.", fraction)
                InlineToolGroupView(isExpanded = true)
            }
        },
    )
    "question" -> listOf(
        { fraction -> UserTurn("Restore my Notebook draft from before the editor closed.", fraction) },
        { fraction -> PiTurn { Prose("I found the saved draft and a newer autosave. They contain different edits.", fraction) } },
    )
    "watch" -> listOf(
        { fraction -> UserTurn("Review the parser’s handling of unfinished input. Don’t change any files yet.", fraction) },
        { fraction ->
            PiTurn {
                Prose("An unfinished list is reported as a syntax error, even though the next keystroke could finish it.", fraction)
                Prose("I’d keep the last valid preview while the list is open and reserve errors for input that can’t be completed. No files changed.", fraction)
            }
        },
    )
    "offline" -> listOf(
        { fraction -> UserTurn("Where did the draft go after I cleared the editor?", fraction) },
        { fraction -> PiTurn { Prose("The last save replaced it with whitespace. We should check for an earlier copy before changing the save handler.", fraction) } },
    )
    "chat" -> listOf(
        { fraction -> UserTurn("I cleared the Notebook editor to start a new note. When I reopened the app, Recover Draft brought back an empty page. What happened?", fraction) },
        { fraction ->
            PiTurn {
                Prose("The save handler overwrites the stored draft even when it gets only spaces. Recover Draft then reads those spaces, not the last text you wrote.", fraction)
                Prose("The check belongs at save time, before the old value is replaced.", fraction)
            }
        },
        { fraction -> UserTurn("Ignore blank saves, but keep saving normal edits. Can you test both?", fraction) },
        { fraction ->
            PiTurn {
                InlineToolGroupView(isExpanded = false)
                Prose("Empty saves now keep the previous draft. Normal edits still save.", fraction)
            }
        },
    )
    else -> emptyList()
}

@Composable
private fun UserTurn(text: String, fraction: Float) {
    TrailingFractionLayout(fraction, Modifier.fillMaxWidth()) {
        Box {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Speaker("You")
                Text(text, style = proseStyle, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun TrailingFractionLayout(fraction: Float, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val measurable = measurables.firstOrNull() ?: return@Layout layout(0, 0) {}
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth else measurable.maxIntrinsicWidth(constraints.maxHeight)
        val childMax = (available * fraction).toInt()
        val placeable = measurable.measure(Constraints(minWidth = 0, maxWidth = childMax, minHeight = 0, maxHeight = constraints.maxHeight))
        layout(available, placeable.height) { placeable.placeRelative(available - placeable.width, 0) }
    }
}

@Composable
private fun PiTurn(content: @Composable () -> Unit) {
    Column {
        Speaker("Pi")
        Spacer(Modifier.height(2.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun Speaker(name: String) {
    Text(name, style = OpenCodeTextStyles.subheadline.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun Prose(text: String, fraction: Float) {
    Text(text, Modifier.fillMaxWidth(fraction), style = proseStyle, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun WorkingIndicator(title: String) {
    val fontScale = LocalDensity.current.fontScale
    val spacing = (8 * fontScale).dp
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) {
        Row(
            Modifier.clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            for (height in listOf(8, 15, 11)) {
                Box(Modifier.width(3.dp).height(height.dp).background(ink, controlShape))
            }
        }
        Text(title, style = transcriptMetaStyle.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private data class ToolRow(val name: String, val detail: String, val result: String)

private val DraftTools = listOf(
    ToolRow("Edit", "draft.js", """
        |@@ -1,5 +1,6 @@
        | function saveDraft(store, text) {
        |+  if (!text.trim()) return;
        |   store.draft = text;
        | }
        |${' '}
        | module.exports = { saveDraft };
    """.trimMargin()),
    ToolRow("Run", "node test.js", """
        PASS: blank preserves draft
        PASS: text saves draft
    """.trimIndent()),
)

private fun activity(tools: List<ToolRow>): String {
    val files = LinkedHashSet<String>()
    var commands = 0
    for (row in tools) {
        when (row.name) {
            "Edit" -> files += row.detail
            "Run" -> commands += 1
        }
    }
    val parts = mutableListOf<String>()
    fun part(verb: String, clauses: List<String>) {
        if (clauses.isNotEmpty()) parts += "$verb ${clauses.joinToString(", ")}"
    }
    val edited = if (files.size > 2) listOf("${files.size} files") else files.map { it.substringAfterLast('/') }
    part("Edited", edited)
    part("Ran", if (commands > 0) listOf("$commands ${if (commands == 1) "command" else "commands"}") else emptyList())
    return parts.joinToString(" · ")
}

@Composable
private fun InlineToolGroupView(isExpanded: Boolean) {
    val cue = if (isExpanded) "" else " · 2 tests passed"
    Column(Modifier.fillMaxWidth()) {
        InlineToolGroupHeaderLabel(
            activity(DraftTools) + cue,
            isExpanded,
            Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {
                stateDescription = if (isExpanded) "Expanded" else "Collapsed"
            },
        )
        if (isExpanded) {
            Column(Modifier.padding(start = 8.dp)) {
                for (row in DraftTools) {
                    InlineRowLabel(row)
                    ToolBody(row)
                }
            }
        }
    }
}

@Composable
private fun InlineToolGroupHeaderLabel(title: String, expanded: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f, fill = false)) {
            Text(title, style = transcriptMetaStyle.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
            Text("Notebook fixture", style = transcriptMetaStyle, color = colors.onSurfaceVariant)
        }
        OcIcon(
            if (expanded) "down" else "right",
            modifier = Modifier.align(Alignment.CenterVertically).padding(start = 4.dp),
            size = 16.dp,
            tint = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun InlineRowLabel(row: ToolRow) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(row.name, Modifier.alignByBaseline(), style = OpenCodeTextStyles.subheadline, color = colors.onSurfaceVariant)
        Text(
            row.detail,
            Modifier.alignByBaseline().weight(1f, fill = false),
            style = if (row.name == "Run") toolCodeStyle else OpenCodeTextStyles.subheadline.copy(fontFamily = OcMono),
            color = colors.onSurface,
        )
    }
}

@Composable
private fun ToolBody(row: ToolRow) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .clip(controlShape)
            .background(colors.surfaceVariant)
            .border(0.5.dp, colors.outline, controlShape),
    ) {
        if (row.name == "Edit") {
            DiffPreview(DiffPreviewLines.lines(row.result), Modifier.padding(vertical = 4.dp))
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(row.result, style = toolCodeStyle, color = colors.onSurface)
            }
        }
    }
}

@Composable
private fun DiffPreview(lines: List<DiffPreviewLines.Line>, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > 0.5f
    val addedMark = Color(0xFF14674B)
    val removedMark = Color(0xFF943B54)
    Column(modifier) {
        Text("+${lines.count { it.kind == DiffPreviewLines.Kind.Added }}  −${lines.count { it.kind == DiffPreviewLines.Kind.Removed }} lines", Modifier.padding(start = 6.dp), style = toolCodeStyle, color = colors.onSurface)
        for (line in lines) {
            val (mark, fill) = when (line.kind) {
                DiffPreviewLines.Kind.Added -> addedMark to if (light) Color(0xFFE2F3E9) else Color(0xFF16453C)
                DiffPreviewLines.Kind.Removed -> removedMark to if (light) Color(0xFFFBE5E7) else Color(0xFF542E3B)
                DiffPreviewLines.Kind.Context, DiffPreviewLines.Kind.Hunk -> Color.Transparent to Color.Transparent
            }
            val changed = mark != Color.Transparent
            val body = if (line.kind == DiffPreviewLines.Kind.Hunk) line.text else line.text.drop(1)
            val spoken = when (line.kind) {
                DiffPreviewLines.Kind.Added -> "Added line ${line.new}: $body"
                DiffPreviewLines.Kind.Removed -> "Removed line ${line.old}: $body"
                DiffPreviewLines.Kind.Context -> "Old line ${line.old}, new line ${line.new}: $body"
                DiffPreviewLines.Kind.Hunk -> "Hunk $body"
            }
            Row(Modifier.fillMaxWidth().background(fill).clearAndSetSemantics { contentDescription = spoken }) {
                if (line.kind != DiffPreviewLines.Kind.Hunk) {
                    val scaled = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val gutters = listOf(line.old?.toString().orEmpty(), line.new?.toString().orEmpty(), line.text.take(1))
                    gutters.forEachIndexed { index, label ->
                        Text(
                            label.ifEmpty { " " },
                            Modifier.width(((if (index == 2) 16 else 18) * scaled).dp).background(mark),
                            style = toolCodeStyle,
                            color = if (changed) Color.White else colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Text(
                    body.ifEmpty { " " }, Modifier.weight(1f).padding(horizontal = 6.dp), style = toolCodeStyle,
                    color = colors.onSurface,
                )
            }
        }
    }
}

private object DiffPreviewLines {
    enum class Kind { Added, Removed, Context, Hunk }
    data class Line(val kind: Kind, val text: String, val old: Int?, val new: Int?)
    private val hunk = Regex("""^@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@""")

    fun lines(patch: String): List<Line> {
        val result = mutableListOf<Line>()
        var old = 0
        var new = 0
        for (line in patch.split("\n")) {
            if (line.startsWith("Index:") || line.startsWith("===") || line.startsWith("---") || line.startsWith("+++") || line.startsWith("\\")) continue
            val kind = when {
                line.startsWith("@@") -> Kind.Hunk
                line.startsWith("+") -> Kind.Added
                line.startsWith("-") -> Kind.Removed
                else -> Kind.Context
            }
            if (kind == Kind.Context && line.isEmpty() && result.isEmpty()) continue
            hunk.find(line)?.destructured?.let { (from, to) -> old = from.toInt(); new = to.toInt() }
            result += when (kind) {
                Kind.Hunk -> Line(kind, line, null, null)
                Kind.Added -> Line(kind, line, null, new++)
                Kind.Removed -> Line(kind, line, old++, null)
                Kind.Context -> Line(kind, line, old++, new++)
            }
        }
        while (result.lastOrNull()?.let { it.kind == Kind.Context && it.text.isEmpty() } == true) result.removeAt(result.lastIndex)
        return result
    }
}

@Composable
private fun RequestDock(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.background(colors.surface).padding(start = 20.dp, end = 20.dp, bottom = 8.dp)) {
        RequestHeader()
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(
                "Which draft should Pi restore?",
                Modifier.padding(bottom = 4.dp).semantics { heading() },
                style = OpenCodeTextStyles.body, color = colors.onSurface,
            )
            Column {
                RequestOptionRow("Saved draft")
                HorizontalDivider(color = colors.outline)
                RequestOptionRow("Newer autosave")
            }
        }
    }
}

@Composable
private fun RequestHeader() {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            Column {
                Text("Extension question", style = OpenCodeTextStyles.footnote.copy(fontWeight = FontWeight.Medium), color = colors.onSurface)
                Text("You’re in control", style = OpenCodeTextStyles.footnote, color = colors.onSurfaceVariant)
            }
        }
        Box(
            Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) { role = Role.Button; disabled() },
            contentAlignment = Alignment.Center,
        ) {
            Text("Cancel", style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
        }
    }
}

@Composable
private fun RequestOptionRow(title: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) { role = Role.Button; disabled() }
            .padding(horizontal = 8.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(22.dp).heightIn(min = 22.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(18.dp).border(1.dp, colors.outline, CircleShape))
        }
        Text(title, Modifier.weight(1f), style = OpenCodeTextStyles.body, color = colors.onSurface)
    }
}
