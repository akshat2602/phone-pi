/*
 * Adapted from OpenCode Mobile's Android attachment menu and autocomplete views.
 * Copyright (c) 2026 Anomaly. MIT; see ../../LICENSE.OpenCode and origins.md.
 */
package dev.remotepi.ocpreview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

// Only image attachment entries are shown: this preview does not offer camera, location or clipboard access.
private val attachmentItems = listOf("Choose photo" to "image", "Choose image file" to "file")

@Composable
internal fun OcAttachmentMenu(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.panelSurface(), shape = RoundedCornerShape(4.dp),
        color = colors.surface, border = BorderStroke(1.dp, colors.outline),
    ) {
        Column(Modifier.widthIn(min = 160.dp).width(IntrinsicSize.Max).padding(vertical = 8.dp)) {
            for ((title, icon) in attachmentItems) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OcIcon(icon, size = 20.dp)
                    Text(title, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

private data class SlashCommand(val title: String, val source: String)
private val notebookCommands = listOf(
    SlashCommand("/check", "Prompt template"),
    SlashCommand("/skill:sample", "Skill"),
    SlashCommand("/remote-child", "Extension command"),
)

/** The open autocomplete slot in the shared expanded composer, above the text input. */
@Composable
internal fun OcCommandRows() {
    LazyColumn(
        reverseLayout = true,
        modifier = Modifier.fillMaxWidth().heightIn(max = 248.dp)
            .padding(start = 8.dp, end = 8.dp, top = 8.dp)
            .semantics { isTraversalGroup = true; contentDescription = "Slash command suggestions" },
    ) {
        items(notebookCommands, key = { it.title }) { item ->
            AutocompleteRow(item, isHighlighted = item == notebookCommands.first())
        }
    }
}

@Composable
private fun AutocompleteRow(item: SlashCommand, isHighlighted: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .background(if (isHighlighted) colors.secondaryContainer else Color.Transparent, RoundedCornerShape(4.dp))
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
            .semantics(mergeDescendants = true) {
                if (isHighlighted) stateDescription = "Highlighted suggestion"
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TitleAndLabel(
            title = {
                Text(item.title, style = OpenCodeTextStyles.subheadline, fontFamily = OcMono,
                    color = colors.onSurface, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            },
            label = {
                Text(item.source, style = OpenCodeTextStyles.subheadline,
                    color = if (isHighlighted) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            },
            gap = 8.dp,
        )
    }
}

/** The narrower label takes no more than half the room. Either truncates only past its share. */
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
