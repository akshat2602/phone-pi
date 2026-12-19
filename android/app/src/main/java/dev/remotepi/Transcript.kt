// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Anomaly. See assets/licenses/OpenCode.txt.
// Adapted from OpenCode Mobile Android at 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e:
// android/feature/transcript/src/main/kotlin/ai/opencode/feature/transcript/list/TranscriptList.kt
// android/feature/transcript/src/main/kotlin/ai/opencode/feature/transcript/user/{UserMessageLayout,TranscriptUserBubble}.kt
// android/feature/media/src/main/kotlin/ai/opencode/feature/media/MediaFoundation.kt
// android/feature/session/src/main/kotlin/ai/opencode/feature/session/SessionTranscriptView.kt

package dev.remotepi

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val readableColumnWidth = 720.dp
private val gutter = 16.dp
private val controlShape = RoundedCornerShape(4.dp)
private val proseStyle = OpenCodeTextStyles.body.copy(lineHeight = 1.28.em)
private val piParagraphGap = 12.dp
private val blankLineDelimiter = Regex("""\r?\n(?:[ \t]*+\r?\n)++""")
private val transcriptMetaStyle = OpenCodeTextStyles.subheadline.let { it.copy(lineHeight = it.fontSize * (22f / 17f)) }

internal fun UiState.hasLiveReply(session: Session): Boolean =
    connected && !restoring && ready && session.live && session.busy && !session.compacting

internal fun appendedReplyStart(previous: String, current: String, wasCurrent: Boolean, live: Boolean): Int? =
    previous.length.takeIf { wasCurrent && live && it < current.length && current.startsWith(previous) }

@Composable
internal fun Conversation(
    state: UiState,
    session: Session,
    scroll: LazyListState,
    dispatch: (Action) -> Unit,
    modifier: Modifier = Modifier,
) = key(session.id, session.piId, session.viewId) {
    val live = state.hasLiveReply(session)
    val current = state.connected && !state.restoring && state.ready && session.live
    val activity = remember(state.tools) { state.tools.filterNot { it.tool == "say" } }
    val groups = remember(state.messages) { transcriptGroups(state.messages) }
    val children = remember(state.related, session) { state.related.filter { it.isChildOf(session) } }
    val buttons = remember(state.commands) { state.commands.filter { it.source == "extension" && it.button.isNotBlank() } }
    val canPress = state.canOpen && current && state.control && !session.busy && !state.dialogOpen
    val working = when {
        current && session.compacting -> "Compacting history"
        live && state.delta.isEmpty() && activity.isEmpty() && !state.dialogOpen &&
            state.messages.lastOrNull()?.role.let { it == null || it == "user" } -> "Preparing a reply…"
        else -> null
    }

    // Render the aggregate straight from the stream. Only the highlight is animated.
    var previous by remember(state.epoch) { mutableStateOf(state.delta to current) }
    var marked by remember(state.epoch) { mutableStateOf<Pair<String, Int>?>(null) }
    val sweep = remember(state.epoch) { Animatable(1f) }
    LaunchedEffect(state.epoch, state.delta, live, current) {
        val start = appendedReplyStart(previous.first, state.delta, previous.second, live)
        previous = state.delta to current
        marked = null
        if (start != null) {
            sweep.snapTo(0f)
            marked = state.delta to start
            if (coroutineContext[MotionDurationScale]?.scaleFactor != 0f) {
                sweep.animateTo(1f, tween(durationMillis = 520, easing = LinearOutSlowInEasing))
                marked = null
            }
        }
    }

    val away by remember(scroll) { derivedStateOf { scroll.firstVisibleItemIndex != 0 || scroll.firstVisibleItemScrollOffset != 0 } }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier) {
        val fraction = if (maxWidth < 340.dp || LocalDensity.current.fontScale >= 1.5f) 1f else 0.8f
        val tight = maxHeight < 120.dp
        LazyColumn(
            reverseLayout = true,
            state = scroll,
            modifier = Modifier.fillMaxSize().testTag("transcript-list"),
            contentPadding = if (tight) PaddingValues(top = 4.dp) else PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (tight) 4.dp else 16.dp, Alignment.Top),
        ) {
            // Index zero is permanent: follow at the edge; elsewhere Compose anchors by item key.
            item(key = "latest-edge") { Spacer(Modifier.height(1.dp)) }
            itemsIndexed(activity.asReversed(), key = { index, tool ->
                if (tool.callId.isNotBlank()) "running:${tool.callId}" else "legacy-tool:$index"
            }) { _, tool ->
                TranscriptRow {
                    ToolResult(tool, live, activity = { WorkingIndicator(it) })
                }
            }
            if (state.delta.isNotEmpty() || working != null) item(key = "reply-activity") {
                TranscriptRow {
                    val status = if (state.delta.isEmpty()) null else if (live) "Live reply" else "Partial reply"
                    PiTurn(status) {
                        if (state.delta.isNotEmpty()) {
                            val start = marked?.takeIf { live && it.first == state.delta }?.second
                            PartialProse(state.delta, fraction, start) { sweep.value }
                        }
                        if (working != null) WorkingIndicator(working)
                    }
                }
            }
            items(children.asReversed(), key = { "child:${it.id}" }) { child ->
                TranscriptRow {
                    val label = "Subtask: ${child.displayName()}"
                    OutlinedButton(enabled = state.canOpen, onClick = { dispatch(Action.Open(child)) }, shape = controlShape,
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = label }) {
                        Text(label, Modifier.clearAndSetSemantics {})
                    }
                }
            }
            items(buttons.asReversed(), key = { "button:${it.name}" }) { command ->
                TranscriptRow {
                    TextButton(enabled = canPress, onClick = { dispatch(Action.Press(command.name, state.epoch)) },
                        modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("${command.button} · /${command.name}")
                    }
                }
            }
            if (state.panels.isNotEmpty()) item(key = "session-updates") {
                TranscriptRow { SessionUpdates(state.panels) }
            }
            items(groups.asReversed(), key = { it.first }) { group ->
                TranscriptRow {
                    val message = state.messages[group.first]
                    when (message.role) {
                        "user" -> UserTurn(message.text, fraction)
                        "assistant" -> PiTurn {
                            Text(rememberAssistantProse(message.text), Modifier.fillMaxWidth(fraction), style = proseStyle)
                        }
                        "toolResult", "toolError" -> ToolGroup(state.messages.subList(group.first, group.last + 1))
                        else -> SessionUpdate(message)
                    }
                }
            }
        }
        if (away) Box(
            Modifier.align(Alignment.BottomCenter).widthIn(max = readableColumnWidth).fillMaxWidth().padding(horizontal = gutter),
            contentAlignment = Alignment.BottomEnd,
        ) {
            val colors = MaterialTheme.colorScheme
            Surface(shape = CircleShape, color = colors.surface, border = BorderStroke(1.dp, colors.outline)) {
                IconButton(onClick = { scope.launch { scroll.scrollToItem(0) } }, modifier = Modifier.size(48.dp)) {
                    OcIcon("arrowDown", label = "Jump to latest")
                }
            }
        }
    }
}

@Composable
private fun TranscriptRow(content: @Composable () -> Unit) {
    val modifier = Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = readableColumnWidth)
        .fillMaxWidth().padding(horizontal = gutter)
    Box(modifier, contentAlignment = Alignment.TopStart) { content() }
}

@Composable
private fun UserTurn(text: String, fraction: Float) {
    TrailingFractionLayout(fraction, Modifier.fillMaxWidth()) {
        Box {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Speaker("You")
                Text(text, style = proseStyle)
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
        val placeable = measurable.measure(Constraints(maxWidth = childMax, maxHeight = constraints.maxHeight))
        layout(available, placeable.height) { placeable.placeRelative(available - placeable.width, 0) }
    }
}

@Composable
private fun PiTurn(status: String? = null, content: @Composable () -> Unit) {
    Column {
        Speaker("Pi", status)
        Spacer(Modifier.height(2.dp))
        Column(verticalArrangement = Arrangement.spacedBy(piParagraphGap)) { content() }
    }
}

@Composable
private fun Speaker(name: String, status: String? = null) {
    Text(
        if (status == null) name else "$name · $status",
        if (status == null) Modifier else Modifier.semantics { stateDescription = status; liveRegion = LiveRegionMode.Polite },
        style = OpenCodeTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
    )
}

@Composable
private fun rememberAssistantProse(text: String): AnnotatedString {
    val halfGap = with(LocalDensity.current) {
        // Compose ceils each spacer line; target the middle of that pixel interval.
        val halfGapPx = (piParagraphGap / 2f).roundToPx() - 0.5f
        (halfGapPx / proseStyle.fontSize.toPx()).em
    }
    return remember(text, halfGap) {
        val firstContent = text.indexOfFirst { !it.isWhitespace() }
        if (firstContent < 0) return@remember AnnotatedString(text)
        val lastContent = text.indexOfLast { !it.isWhitespace() }
        val blank = ParagraphStyle(
            lineHeight = 0.sp,
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Bottom,
                trim = LineHeightStyle.Trim.None,
                mode = LineHeightStyle.Mode.Fixed,
            ),
        )
        val spacer = blank.copy(lineHeight = halfGap)
        val styles = buildList {
            // shortcut: leave gaps after 128 plain to bound Compose 1.8 range scans; revisit with linear layout.
            for (delimiter in blankLineDelimiter.findAll(text, firstContent).takeWhile { it.range.last < lastContent }.take(128)) {
                val end = delimiter.range.last + 1
                val lastLineStart = text.lastIndexOf('\n', end - 2) + 1
                // The final LF makes two native lines; give each half the gap and collapse the rest.
                add(AnnotatedString.Range(blank, delimiter.range.first, lastLineStart))
                add(AnnotatedString.Range(spacer, lastLineStart, end))
            }
        }
        AnnotatedString(text, paragraphStyles = styles)
    }
}

@Composable
private fun PartialProse(text: String, fraction: Float, start: Int?, progress: () -> Float) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface.copy(alpha = if (colors.surface.luminance() > 0.5f) 0.15f else 0.18f)
    Text(rememberAssistantProse(text), Modifier.fillMaxWidth(fraction).drawBehind {
        val result = layout ?: return@drawBehind
        if (start != null && result.layoutInput.text.text == text) {
            val path = result.getPathForRange(start, text.length)
            val bounds = path.getBounds()
            val travel = progress()
            if (travel == 0f || bounds.width <= 1f) drawPath(path, ink)
            else {
                val front = bounds.left + bounds.width * travel * 2f
                drawPath(path, Brush.horizontalGradient(
                    listOf(ink.copy(alpha = 0f), ink, ink.copy(alpha = 0f)),
                    startX = front - bounds.width, endX = front,
                ))
            }
        }
    }, style = proseStyle, onTextLayout = { layout = it })
}

@Composable
private fun WorkingIndicator(title: String) {
    val spacing = (8 * LocalDensity.current.fontScale).dp
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) {
        Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (height in listOf(8, 15, 11)) Box(Modifier.width(3.dp).height(height.dp).background(colors.onSurface, controlShape))
        }
        Text(title, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = transcriptMetaStyle.copy(fontWeight = FontWeight.Medium), color = colors.onSurfaceVariant)
    }
}

@Composable
private fun SessionUpdates(panels: List<Message>) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.heightIn(min = 48.dp).semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        ) {
            Text("Session updates", Modifier.weight(1f, fill = false), style = transcriptMetaStyle)
            OcIcon(if (expanded) "down" else "right", modifier = Modifier.padding(start = 4.dp), size = 16.dp)
        }
        Column(Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (panel in if (expanded) panels else panels.take(1)) {
                SessionUpdate(panel, summary = !expanded)
            }
        }
    }
}

@Composable
private fun SessionUpdate(message: Message, summary: Boolean = false) {
    val title = when (message.role) {
        "warning" -> "Warning"
        "error" -> "Error"
        "info" -> "Notice"
        "status" -> "Status"
        "widget" -> "Widget"
        else -> "Session update"
    }
    val colors = MaterialTheme.colorScheme
    val error = message.role == "error"
    Column(if (error) Modifier.fillMaxWidth().background(colors.errorContainer, controlShape).padding(8.dp) else Modifier) {
        Text(title, style = transcriptMetaStyle.copy(fontWeight = FontWeight.Medium),
            color = if (error) colors.onErrorContainer else colors.onSurface)
        Text(if (summary) message.text.take(160) else message.text, style = proseStyle,
            color = if (error) colors.onErrorContainer else colors.onSurface)
    }
}
