/*
 * Adapted from OpenCode Mobile, revision 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e.
 * Copyright (c) 2026 Anomaly. MIT; see assets/licenses/OpenCode.txt.
 * Sources under android/feature/drawer/src/main/kotlin/ai/opencode/feature/drawer/:
 * HomeView.kt, HomeViewDrawer.kt, container/SessionDrawerController.kt,
 * list/DrawerListSupportCells.kt, list/DrawerListSessionCell.kt, list/DrawerListCellParts.kt.
 */
package dev.remotepi

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal fun UiState.drawerSessions(): List<Session> {
    val active = current
    val rows = (sessions + related.filter { it.live }).distinctBy(Session::id)
    if (active == null) return rows
    // The active snapshot supersedes a listed row; an ended live ID is not a saved-history ID.
    return if (active.live && rows.none { it.id == active.id }) listOf(active) + rows
    else rows.mapNotNull { if (it.id == active.id) active.takeIf(Session::live) else it }
}

@Composable
internal fun SessionDrawer(
    state: UiState,
    dismiss: () -> Unit,
    onNew: (String?) -> Unit,
    onForget: () -> Unit,
    dispatch: (Action) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val searchFocus = remember { FocusRequester() }
    var showsSearch by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(emptySet<String>()) }
    var menu by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val sessions = remember(state.sessions, state.related, state.current) { state.drawerSessions() }
    val byId = remember(sessions) { sessions.associateBy(Session::id) }
    val needle = search.trim()
    val (live, saved) = remember(sessions, needle, expanded) {
        val rows = if (needle.isEmpty()) sessionTree(sessions, expanded) else sessions.filter {
            it.displayName().contains(needle, ignoreCase = true) || it.cwd.contains(needle, ignoreCase = true)
        }.map { SessionRow(it, 0, 0) }
        rows.partition { it.session.live }
    }
    val liveStatus = state.connected && !state.restoring
    val canSwitch = state.canOpen
    fun leave() {
        keyboard?.hide()
        focus.clearFocus()
        dismiss()
    }
    fun open(session: Session) {
        if (session.id != state.current?.id) {
            if (!canSwitch || session.resumeBlocked) return
            dispatch(Action.Open(session))
        }
        leave()
    }
    fun newSession(cwd: String?) {
        if (!canSwitch) return
        keyboard?.hide()
        focus.clearFocus()
        onNew(cwd)
    }
    fun closeSearch() {
        keyboard?.hide()
        focus.clearFocus()
        showsSearch = false
        search = ""
    }
    BackHandler {
        when {
            imeVisible -> keyboard?.hide()
            showsSearch -> closeSearch()
            else -> leave()
        }
    }
    LaunchedEffect(showsSearch) {
        if (showsSearch) {
            searchFocus.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(needle) { list.scrollToItem(0) }

    BoxWithConstraints(Modifier.fillMaxSize()) drawerBounds@{
        val drawerWidth = minOf((maxWidth - 56.dp).coerceAtLeast(0.dp), 360.dp)
        val scrim = if (colors.surface.red > 0.5f) Color.Black.copy(alpha = 0.32f)
        else Color(0.24f, 0.24f, 0.24f, 0.60f)
        Box(Modifier.fillMaxSize().background(scrim))
        Box(
            Modifier.align(Alignment.CenterEnd).width(maxWidth - drawerWidth).fillMaxHeight()
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = ::leave)
                .semantics { contentDescription = "Close sessions" },
        )
        Column(
            Modifier.width(drawerWidth).fillMaxHeight()
                .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                .background(colors.surface).panelSurface()
                .semantics { paneTitle = "Sessions"; isTraversalGroup = true },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showsSearch) {
                    PanelSearch("Search sessions", search, { search = it }, Modifier.weight(1f).focusRequester(searchFocus),
                        clearable = true, textStyle = OpenCodeTextStyles.body)
                    DrawerIconButton("close", "Close search", onClick = ::closeSearch)
                } else {
                    Text("Sessions", Modifier.weight(1f).padding(start = 10.dp).semantics { heading() },
                        style = OpenCodeTextStyles.title1, fontWeight = FontWeight.Bold)
                    DrawerIconButton("search", "Search sessions") { showsSearch = true }
                }
            }

            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp)) {
                if (!state.connected || state.opening || state.restoring || state.pendingPrompt != null || state.readingImage) {
                    item {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                            Text(when {
                                !state.connected -> "Offline"
                                state.opening -> "Opening session…"
                                state.restoring -> "Checking session…"
                                state.readingImage -> "Reading image…"
                                else -> "Sending…"
                            }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = OpenCodeTextStyles.body)
                            if (!state.connected) TextButton(onClick = { dispatch(Action.Retry) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Reconnect")
                            }
                        }
                    }
                }
                listOf((if (liveStatus) "Live" else "Last seen live") to live, "Saved" to saved).forEach { (section, rows) ->
                    if (rows.isNotEmpty()) {
                        item(key = "section:$section") { DrawerListHeaderCell(section) }
                        items(rows, key = { "session:${it.session.id}" }) { row ->
                            val session = row.session
                            val parent = byId[session.parent]?.takeIf { session.isChildOf(it) }
                            val expandedRow = session.id in expanded
                            DrawerListSessionCell(
                                row = row,
                                liveStatus = liveStatus,
                                current = state.current?.id == session.id,
                                canSwitch = canSwitch,
                                parent = parent.takeIf { needle.isNotEmpty() },
                                expanded = expandedRow,
                                onExpand = { expanded = if (expandedRow) expanded - session.id else expanded + session.id },
                                open = ::open,
                                onNew = { newSession(session.cwd) },
                            )
                        }
                    }
                }
                if (live.isEmpty() && saved.isEmpty()) item {
                    Text(when {
                        sessions.isNotEmpty() -> "No matching sessions."
                        state.connected -> "No sessions to show."
                        else -> "Reconnect to see your sessions."
                    }, Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = OpenCodeTextStyles.headline)
                }
            }

            if (!showsSearch || !imeVisible && this@drawerBounds.maxHeight >= 240.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        DrawerNewSessionButton(canSwitch) { newSession(null) }
                    }
                    Box {
                        Surface(shape = RoundedCornerShape(4.dp), color = colors.surfaceVariant) {
                            DrawerIconButton("more", "More options") { menu = true }
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = colors.surface) {
                            DropdownMenuItem(
                                text = { Text("Refresh") },
                                enabled = state.connected,
                                onClick = { menu = false; dispatch(Action.Refresh) },
                            )
                            DropdownMenuItem(
                                text = { Text("Forget PC", color = colors.error) },
                                onClick = { menu = false; onForget() },
                            )
                        }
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
        Text(title, style = OpenCodeTextStyles.headline, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DrawerListSessionCell(
    row: SessionRow,
    liveStatus: Boolean,
    current: Boolean,
    canSwitch: Boolean,
    parent: Session?,
    expanded: Boolean,
    onExpand: () -> Unit,
    open: (Session) -> Unit,
    onNew: () -> Unit,
) {
    val session = row.session
    val title = session.displayName()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(4.dp)
    val busy = liveStatus && session.live && (session.busy || session.compacting)
    val status = buildList {
        if (session.resumeBlocked) add("PC only · Inspect on PC")
        if (liveStatus && session.live) {
            if (busy) add(if (session.compacting) "Compaction" else "Busy")
            when (session.owner) {
                "pc" -> add("PC control")
                "phone" -> add("Phone control")
                "" -> add("No controller")
            }
        }
    }.joinToString(" · ")
    val titleStyle = OpenCodeTextStyles.subheadline.copy(fontWeight = when {
        current -> FontWeight.SemiBold
        busy -> FontWeight.Medium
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
    Row(
        Modifier.fillMaxWidth().padding(start = (10 + row.depth.coerceAtMost(3) * 8).dp, end = 10.dp)
            .clip(shape).background(if (current) colors.secondaryContainer else Color.Transparent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (parent != null) {
            DrawerIconButton("back", "Parent: ${parent.displayName()}", canSwitch) { open(parent) }
        } else if (row.children > 0) {
            val label = if (expanded) "Collapse" else "Expand"
            DrawerIconButton(if (expanded) "down" else "right", "$label subtasks for $title", onClick = onExpand)
        }
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp)
                .selectable(selected = current, enabled = current || (canSwitch && !session.resumeBlocked), role = Role.Button) { open(session) }
                .semantics { stateDescription = when {
                    current && liveStatus -> "Current live session"
                    current -> "Current session, last seen live"
                    !session.live -> "Saved session"
                    liveStatus -> "Live session"
                    else -> "Last seen live"
                } }
                .padding(start = if (row.children == 0 && parent == null) 10.dp else 0.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(tileSide).background(colors.surfaceVariant, shape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                Text(session.projectName().take(1), maxLines = 1, color = colors.onSurface,
                    style = OpenCodeTextStyles.caption2.copy(fontSize = initialSize, fontWeight = FontWeight.SemiBold))
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = titleStyle, color = colors.onSurface,
                    maxLines = if (density.fontScale >= 1.65f) 2 else 1, overflow = TextOverflow.Ellipsis)
                val detailColor = if (current) colors.onSecondaryContainer else colors.onSurfaceVariant
                if (session.cwd.isNotBlank() && session.cwd != title) {
                    Text(session.cwd, style = OpenCodeTextStyles.footnote, color = detailColor,
                        maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
                if (status.isNotEmpty()) Text(status, style = OpenCodeTextStyles.footnote, color = detailColor)
            }
            if (busy || current) {
                Spacer(Modifier.width(4.dp))
                Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    if (current) OcIcon("check", size = 16.dp)
                    else DrawerListActivityRing(Modifier.size(14.dp))
                }
            }
        }
        if (isAbsolutePcPath(session.cwd)) DrawerIconButton("plus", "New session here", canSwitch, onClick = onNew)
    }
}

@Composable
private fun DrawerListActivityRing(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val tail = color.copy(alpha = 0f)
    Canvas(modifier) {
        val inset = 0.9.dp.toPx()
        val brush = Brush.sweepGradient(0f to tail, 0.72f to color, 0.78f to color, 0.9f to tail, center = center)
        drawArc(brush, startAngle = 0f, sweepAngle = 360f * 0.72f, useCenter = false,
            topLeft = Offset(inset, inset), size = Size(size.width - inset * 2, size.height - inset * 2),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun DrawerIconButton(symbol: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        OcIcon(symbol, tint = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f))
    }
}

@Composable
private fun DrawerNewSessionButton(enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fontScale = minOf(LocalDensity.current.fontScale, 28f / 17f)
    val glyph = 17f * fontScale
    val bearing = 2.75f * glyph / 17f
    val rise = 0.75f * glyph / 17f
    val shape = RoundedCornerShape(4.dp)
    Surface(shape = shape, color = colors.surfaceVariant) {
        Row(
            Modifier.heightIn(min = 50.dp).clip(shape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(start = maxOf(4f, (50f - glyph) / 2 - bearing).dp, end = 18.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val ink = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.60f)
            OcIcon("edit", size = glyph.dp, modifier = Modifier.offset(y = -rise.dp), tint = ink)
            Text("New Session", style = OpenCodeTextStyles.subheadline, fontWeight = FontWeight.Medium, color = ink)
        }
    }
}
