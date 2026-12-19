/*
 * Adapted from OpenCode Mobile Android at 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e:
 * android/feature/composer/src/main/kotlin/ai/opencode/feature/composer/AutocompleteViews.kt and
 * android/feature/session/src/main/kotlin/ai/opencode/feature/session/SessionViewComposer.kt.
 * Copyright (c) 2026 Anomaly, MIT; see assets/licenses/OpenCode.txt.
 */
package dev.remotepi

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal fun commandPrefix(draft: String): String? =
    if (draft.startsWith('/') && draft.none(Char::isWhitespace)) draft.drop(1) else null

internal fun insertComposerCommand(name: String, draft: String): String {
    val args = if (draft.startsWith('/')) draft.substringAfter(' ', "") else draft
    return "/$name $args"
}

internal fun isRegularComposerText(draft: String): Boolean =
    when (draft.trimStart().firstOrNull()) {
        '/', '!' -> false
        else -> true
    }

// The open autocomplete slot in the shared expanded composer, above the text input.
@Composable
internal fun CommandRows(commands: List<Command>, choose: (Command) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        reverseLayout = true,
        modifier = modifier.fillMaxWidth().heightIn(max = 248.dp)
            .padding(start = 8.dp, end = 8.dp, top = 8.dp)
            .semantics { isTraversalGroup = true; contentDescription = "Slash command suggestions" },
    ) {
        if (commands.isEmpty()) item {
            Text("No matching commands", Modifier.padding(10.dp), style = OpenCodeTextStyles.subheadline)
        }
        items(commands, key = { it.name }) { command ->
            AutocompleteRow(command, isHighlighted = command == commands.first(), onClick = { choose(command) })
        }
    }
}

internal fun Command.sourceLabel(): String = when (source) {
    "prompt" -> "Prompt template"
    "skill" -> "Skill"
    "extension" -> "Extension command"
    else -> source.ifBlank { "Command" }
}

@Composable
private fun AutocompleteRow(command: Command, isHighlighted: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(4.dp))
            .background(if (isHighlighted) colors.secondaryContainer else Color.Transparent)
            .drawBehind {
                if (isHighlighted) {
                    val markerWidth = 2.dp.toPx()
                    val markerHeight = 24.dp.toPx()
                    val inset = 4.dp.toPx()
                    val start = if (layoutDirection == LayoutDirection.Ltr) inset else size.width - inset - markerWidth
                    drawRoundRect(
                        color = colors.onSurface,
                        topLeft = Offset(start, (size.height - markerHeight) / 2),
                        size = Size(markerWidth, markerHeight),
                        cornerRadius = CornerRadius(markerWidth / 2),
                    )
                }
            }
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (isHighlighted) stateDescription = "Highlighted suggestion" }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TitleAndLabel(
            title = {
                Text("/${command.name}", style = OpenCodeTextStyles.subheadline, fontFamily = OcMono,
                    color = colors.onSurface, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            },
            label = {
                Text(command.sourceLabel(), style = OpenCodeTextStyles.subheadline,
                    color = if (isHighlighted) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            },
            gap = 8.dp,
        )
    }
}

// The narrower label takes no more than half the room. Either truncates only past its share.
@Composable
private fun TitleAndLabel(title: @Composable () -> Unit, label: @Composable () -> Unit, gap: Dp) {
    Layout(contents = listOf(title, label)) { (titles, labels), constraints ->
        val width = constraints.maxWidth
        val t = titles.first()
        val l = labels.first()
        val room = (width - gap.roundToPx()).coerceAtLeast(0)
        val titleIdeal = t.maxIntrinsicWidth(Int.MAX_VALUE)
        val labelIdeal = l.maxIntrinsicWidth(Int.MAX_VALUE)
        val (titleWidth, labelWidth) = if (titleIdeal <= labelIdeal) {
            val first = minOf(titleIdeal, room / 2)
            first to minOf(labelIdeal, room - first)
        } else {
            val first = minOf(labelIdeal, room / 2)
            minOf(titleIdeal, room - first) to first
        }
        val tp = t.measure(Constraints(maxWidth = titleWidth.coerceAtLeast(0)))
        val lp = l.measure(Constraints(maxWidth = labelWidth.coerceAtLeast(0)))
        val height = maxOf(tp.height, lp.height)
        layout(width, height) {
            tp.placeRelative(0, (height - tp.height) / 2)
            lp.placeRelative(tp.width + gap.roundToPx(), (height - lp.height) / 2)
        }
    }
}
