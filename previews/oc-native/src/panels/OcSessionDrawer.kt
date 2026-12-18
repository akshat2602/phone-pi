/*
 * Adapted from OpenCode Mobile's Android drawer.
 * Copyright (c) 2026 Anomaly. MIT; see ../../LICENSE.OpenCode and origins.md.
 */
package dev.remotepi.ocpreview

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class DrawerSession(
    val title: String,
    val project: String,
    val live: Boolean = false,
    val busy: Boolean = false,
    val selected: Boolean = false,
)

private val drawerSessions = listOf(
    DrawerSession("Recover the draft", "Notebook", live = true, selected = true),
    DrawerSession("Check parser edge cases", "Fieldnotes", live = true, busy = true),
    DrawerSession("Clean up import warnings", "Notebook"),
    DrawerSession("Document backup options", "Fieldnotes"),
    DrawerSession("Check build on CI", "Workshop"),
    DrawerSession("Add tests for empty notebooks", "Notebook"),
)

@Composable
internal fun OcSessionDrawer(modifier: Modifier, width: Dp) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var headerHeight by remember { mutableIntStateOf(0) }
    var controlsHeight by remember { mutableIntStateOf(0) }
    var showsSearch by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val endSearch = { showsSearch = false; search = "" }
    BackHandler(enabled = showsSearch, onBack = endSearch)
    val listPadding = PaddingValues(
        top = with(density) { headerHeight.toDp() } + 4.dp,
        bottom = with(density) { controlsHeight.toDp() } + 3.dp + 12.dp,
    )
    Box(
        modifier.width(width).fillMaxHeight()
            .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
            .background(colors.surface)
            .panelSurface()
            .semantics { isTraversalGroup = true },
    ) {
        val needle = search.trim()
        val visible = drawerSessions.filter {
            it.title.contains(needle, ignoreCase = true) || it.project.contains(needle, ignoreCase = true)
        }
        val (live, saved) = visible.partition { it.live }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
            listOf("Live" to live, "Saved" to saved).forEach { (section, rows) ->
                if (rows.isNotEmpty()) {
                    item(key = section) { DrawerListHeaderCell(section) }
                    items(rows, key = { it.title }) { DrawerListSessionCell(it) }
                }
            }
            if (visible.isEmpty()) {
                item {
                    Text("No matching sessions", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = OpenCodeTextStyles.headline)
                }
            }
        }
        // The title band and search sit above the scrolling list.
        Box(
            Modifier.fillMaxWidth().onSizeChanged { headerHeight = it.height }
                .background(colors.surface)
                .semantics { isTraversalGroup = true; traversalIndex = -1f }
                .padding(horizontal = 10.dp).padding(top = 8.dp, bottom = 4.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (showsSearch) {
                PanelSearch("Search sessions", search, { search = it }, Modifier.padding(end = 58.dp),
                    textStyle = OpenCodeTextStyles.body)
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(start = 10.dp, end = 58.dp).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Sessions", style = OpenCodeTextStyles.title1, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.MiddleEllipsis, modifier = Modifier.semantics { heading() })
                }
            }
            Surface(shape = RoundedCornerShape(4.dp), color = colors.surface) {
                Box(
                    Modifier.size(48.dp).clickable(role = Role.Button) { if (showsSearch) endSearch() else showsSearch = true },
                    contentAlignment = Alignment.Center,
                ) {
                    if (showsSearch) OcIcon("close", "Close search") else OcIcon("search", "Search sessions or projects")
                }
            }
        }
        // New Session and Settings stay at the drawer's bottom.
        if (!showsSearch) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(colors.surface)
                    .semantics { isTraversalGroup = true; traversalIndex = 1f }
                    .padding(horizontal = 10.dp).padding(bottom = 3.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().onSizeChanged { controlsHeight = it.height },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DrawerNewSessionButton()
                    Spacer(Modifier.weight(1f))
                    Surface(shape = RoundedCornerShape(4.dp), color = colors.surfaceVariant) {
                        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) { OcIcon("settings", "Settings") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerListHeaderCell(title: String) {
    Box(
        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp)
            .heightIn(min = 34.dp).padding(start = 20.dp, end = 10.dp)
            .semantics { heading() },
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(title, style = OpenCodeTextStyles.headline,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DrawerListSessionCell(row: DrawerSession) {
    val colors = MaterialTheme.colorScheme
    val titleStyle = OpenCodeTextStyles.subheadline.copy(fontWeight = when {
        row.selected -> FontWeight.SemiBold
        row.busy -> FontWeight.Medium
        else -> FontWeight.Normal
    })
    val density = LocalDensity.current
    val tileSide = when {
        density.fontScale >= 40f / 17f -> 24.dp
        density.fontScale >= 28f / 17f -> 23.dp
        density.fontScale >= 23f / 17f -> 22.dp
        else -> 20.dp
    }
    // The initial is sized from the tile, which already follows font scale.
    val initialSize = with(density) { (tileSide.value * 0.55f).roundToInt().dp.toSp() }
    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .background(if (row.selected) colors.secondaryContainer else Color.Transparent, RoundedCornerShape(4.dp))
                .clearAndSetSemantics {
                    contentDescription = "${row.title}, ${row.project}"
                    selected = row.selected
                    stateDescription = when {
                        row.busy -> "Live session, working"
                        row.live -> "Live session"
                        else -> "Saved session"
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 10.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(tileSide).background(colors.surfaceVariant, RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        row.project.take(1),
                        maxLines = 1,
                        style = TextStyle(
                            fontFamily = OpenCodeTextStyles.caption2.fontFamily,
                            fontSize = initialSize,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
                Spacer(Modifier.width(9.dp))
                FadingTitle(row.title, titleStyle, colors.onSurface, Modifier.weight(1f))
                if (row.busy || row.selected) {
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                        if (row.selected) OcIcon("check", size = 16.dp)
                        else DrawerListActivityRing(Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerListActivityRing(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val tail = color.copy(alpha = 0f)
    Canvas(modifier) {
        val inset = 0.9.dp.toPx()
        val brush = Brush.sweepGradient(
            0f to tail, 0.72f to color, 0.78f to color, 0.9f to tail,
            center = center,
        )
        drawArc(
            brush = brush,
            startAngle = 0f,
            sweepAngle = 360f * 0.72f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun FadingTitle(text: String, style: TextStyle, color: Color, modifier: Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Written in measure, read in draw: an overflow change only redraws.
    val overflows = remember { mutableStateOf(false) }
    Layout(
        content = { Text(text, style = style, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible) },
        modifier = modifier.clipToBounds().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (!overflows.value) return@drawWithContent
                val stop = (20.dp.toPx() / max(size.width, 1f)).coerceIn(0f, 1f)
                val brush = if (rtl) {
                    Brush.horizontalGradient(0f to Color.Transparent, stop to Color.Black, 1f to Color.Black)
                } else {
                    Brush.horizontalGradient(0f to Color.Black, (1f - stop) to Color.Black, 1f to Color.Transparent)
                }
                drawRect(brush = brush, blendMode = BlendMode.DstIn)
            },
    ) { measurables, constraints ->
        val placeable = measurables.first().measure(Constraints(maxHeight = constraints.maxHeight))
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
        val height = min(max(constraints.minHeight, placeable.height), constraints.maxHeight)
        val overflow = placeable.width > width + 0.5.dp.toPx()
        if (overflows.value != overflow) overflows.value = overflow
        layout(width, height) { placeable.placeRelative(0, (height - placeable.height) / 2) }
    }
}

@Composable
private fun DrawerNewSessionButton() {
    val colors = MaterialTheme.colorScheme
    val fontScale = min(LocalDensity.current.fontScale, 28f / 17f)
    val glyph = 17f * fontScale
    val bearing = 2.75f * glyph / 17f
    val rise = 0.75f * glyph / 17f
    Surface(shape = RoundedCornerShape(4.dp), color = colors.surfaceVariant) {
        Row(
            Modifier.heightIn(min = 50.dp)
                .padding(start = max(4f, (50f - glyph) / 2 - bearing).dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OcIcon("edit", size = glyph.dp, modifier = Modifier.offset(y = -rise.dp))
            Text("New Session", style = OpenCodeTextStyles.subheadline, fontWeight = FontWeight.Medium,
                color = colors.onSurface, maxLines = 1)
        }
    }
}
