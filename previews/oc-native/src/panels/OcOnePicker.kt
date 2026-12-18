/*
 * Adapted from OpenCode Mobile's Android One Picker.
 * Copyright (c) 2026 Anomaly. MIT; see ../../LICENSE.OpenCode and origins.md.
 */
package dev.remotepi.ocpreview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private data class PickerModel(val shortName: String, val providerTitle: String)
private val confirmedModel = PickerModel("Sonnet 4.6", "Anthropic")
private const val reportedThinkingLevel = "high"
private val modelCatalog = listOf(
    confirmedModel,
    PickerModel("Opus 4.6", "Anthropic"),
    PickerModel("Haiku 4.5", "Anthropic"),
    PickerModel("GPT-5.4", "OpenAI"),
)

@Composable
internal fun OcOnePicker(modifier: Modifier, height: Dp, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val sections = remember(query) {
        val needle = query.trim()
        modelCatalog.filter { it.shortName.contains(needle, ignoreCase = true) || it.providerTitle.contains(needle, ignoreCase = true) }
            .groupBy { it.providerTitle }
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth().height(height).panelSurface().semantics { isTraversalGroup = true },
        color = colors.surface,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                OnePickerGrabber()
                OnePickerListView(sections, Modifier.weight(1f))
                // The search stays under the scrollable rows, in the resting bottom band.
                PanelSearch("Search Models", query, { query = it },
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp), clearable = true)
            }
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(end = 8.dp).heightIn(min = 48.dp)) {
                Text("Close", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun OnePickerGrabber() {
    Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.padding(top = 3.dp).size(40.dp, 4.dp)
            .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)))
    }
}

@Composable
private fun OnePickerListView(sections: Map<String, List<PickerModel>>, modifier: Modifier) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fadePx = 24.dp.toPx().coerceAtMost(size.height / 2)
                if (fadePx <= 0f) return@drawWithContent
                if (listState.canScrollBackward) {
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = fadePx),
                        size = size.copy(height = fadePx), blendMode = BlendMode.DstIn)
                }
                if (listState.canScrollForward) {
                    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - fadePx, endY = size.height),
                        size = size.copy(height = fadePx), topLeft = Offset(0f, size.height - fadePx), blendMode = BlendMode.DstIn)
                }
            },
    ) {
        sections.entries.forEachIndexed { index, (provider, models) ->
            item(key = "spacer-top-$provider", contentType = "inset") { Spacer(Modifier.height(2.dp)) }
            item(key = "header-$provider", contentType = "header") { OnePickerSectionHeader(provider, isFirst = index == 0) }
            items(models, key = { "$provider-${it.shortName}" }, contentType = { "row" }) { item ->
                OnePickerRowCell(item, isCurrent = item == confirmedModel)
            }
            item(key = "spacer-bottom-$provider", contentType = "inset") { Spacer(Modifier.height(8.dp)) }
        }
        if (sections.isEmpty()) item {
            Text("No matching models", Modifier.padding(22.dp), style = OpenCodeTextStyles.title3, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun OnePickerSectionHeader(title: String, isFirst: Boolean) {
    Text(
        title,
        style = OpenCodeTextStyles.footnote,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = if (isFirst) 2.dp else 12.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun OnePickerRowCell(item: PickerModel, isCurrent: Boolean) {
    val colors = MaterialTheme.colorScheme
    val secondary = if (isCurrent) colors.onSurface else colors.onSurfaceVariant
    Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).semantics(mergeDescendants = true) { selected = isCurrent }) {
        if (isCurrent) {
            Box(Modifier.matchParentSize().padding(horizontal = 12.dp, vertical = 1.dp)
                .background(colors.secondaryContainer, RoundedCornerShape(4.dp)))
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                // Shared neutral glyph keeps the upstream spine without importing provider marks.
                OcIcon("code", size = 20.dp, tint = secondary)
                Spacer(Modifier.size(12.dp))
                Text(item.shortName, style = OpenCodeTextStyles.body,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (isCurrent) {
                Text("Thinking: $reportedThinkingLevel", Modifier.padding(start = 12.dp),
                    style = OpenCodeTextStyles.subheadline, color = secondary, maxLines = 1)
                OcIcon("check", modifier = Modifier.padding(start = 6.dp), size = 16.dp)
            }
        }
    }
}
