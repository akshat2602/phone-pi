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

Adapted from OpenCode Mobile Android; see origins.md for pinned paths and ranges.
*/

package dev.remotepi.ocpreview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val Draft = "Check the return path."
private val ComposerShape = RoundedCornerShape(4.dp)

private object ComposerTunables {
    const val barHeight = 56f
    const val horizontalMargin = 20f
    const val keyboardHorizontalMargin = 8f
    const val keyboardGap = 8f
    const val innerHorizontal = 6f
    const val innerVertical = 4f
    const val textLeading = 52f
    const val expandedTextLeading = 11f
    const val expandedTopInset = 16f
    const val expandedRowGap = 12f
    const val pillGap = 10f
    const val faceDiameter = 40f
    const val trailingSpacing = 4f
    const val leadingSpacing = 9f
}

@Composable
fun OcComposer(scene: String) {
    val writing = scene == "writing"
    val margin = if (writing) ComposerTunables.keyboardHorizontalMargin else ComposerTunables.horizontalMargin
    // The preview's parent already applies system and IME insets.
    Column(
        Modifier.fillMaxWidth().padding(
            start = margin.dp,
            top = 6.dp,
            end = margin.dp,
            bottom = if (writing) ComposerTunables.keyboardGap.dp else 0.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(ComposerTunables.pillGap.dp),
    ) {
        when (scene) {
            "watch" -> WatchDock()
            "offline" -> OfflineDock()
            "chat", "changes", "new", "writing", "running", "models", "commands", "attach", "steer" -> {
                if (scene == "new") DraftProjectsOverlay()
                if (scene == "steer") DeliveryMenu(Modifier.align(Alignment.End).padding(end = ComposerTunables.innerHorizontal.dp))
                Composer(scene)
            }
            else -> Unit
        }
    }
}

@Composable
private fun Composer(scene: String) {
    val steering = scene == "steer"
    val expanded = steering || scene == "writing" || scene == "new" || scene == "models" || scene == "commands"
    val running = scene == "running"
    val field = if (scene == "writing") rememberTextFieldState(Draft, TextRange(Draft.length)) else null
    val showAttachment = scene != "commands" && field?.text?.startsWith('/') != true
    var focused by remember(scene) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(ComposerShape)
            .background(colors.surface)
            .border(if (focused) 3.dp else 1.dp, if (focused) colors.primary else colors.outline, ComposerShape),
    ) {
        if (scene == "commands") OcCommandRows()
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = ComposerTunables.innerHorizontal.dp)
                .padding(top = if (expanded) 0.dp else ComposerTunables.innerVertical.dp, bottom = ComposerTunables.innerVertical.dp),
        ) {
            ComposerLayout(
                expanded = expanded,
                input = {
                    ComposerInput(
                        expanded = expanded,
                        text = when (scene) {
                            "commands" -> "/"
                            "steer" -> Draft
                            else -> ""
                        },
                        placeholder = if (running) "Steer or queue" else "Message Pi",
                        field = field,
                        onFocusedChange = { focused = it },
                    )
                },
                leading = { if (!running && !steering) ComposerLeadingControls(expanded, showAttachment) },
                trailing = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(ComposerTunables.trailingSpacing.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (steering) {
                            DockAction("Stop reply", filled = false)
                            DockAction("Intervene")
                        } else {
                            if (!running) SlashCommandButton()
                            TrailingButton(stop = running, hasDraft = field?.text?.isNotBlank() == true)
                        }
                    }
                },
            )
        }
    }
}

private object ComposerLayoutMetrics {
    val expandedTextInset: Float get() = ComposerTunables.expandedTextLeading
    val collapsedTextInset: Float get() = ComposerTunables.textLeading
    val expandedRowGap: Float get() = ComposerTunables.expandedRowGap
    val configuredRowHeight: Float get() = max(32f, ComposerTunables.barHeight - 2 * ComposerTunables.innerVertical)

    fun inputX(progress: Float, collapsedInset: Float): Float =
        collapsedInset + (expandedTextInset - collapsedInset) * progress
}

// OpenCode ComposerViews.kt:188–193, 213–217, 240–315; the same three slots in both dock positions.
@Composable
private fun ComposerLayout(
    expanded: Boolean,
    input: @Composable () -> Unit,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf(input, leading, trailing), modifier = modifier) { (inputs, leadings, trailings), constraints ->
        val p = if (expanded) 1f else 0f
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 320.dp.roundToPx()
        val px = { v: Float -> v.dp.toPx() }
        val trailingPlaceable = trailings.map { it.measure(Constraints(maxWidth = width, maxHeight = constraints.maxHeight)) }
        val trailingWidth = trailingPlaceable.maxOfOrNull { it.width } ?: 0
        val collapsedTextInset = if (leadings.isEmpty()) ComposerLayoutMetrics.expandedTextInset else ComposerLayoutMetrics.collapsedTextInset
        val inputX = px(ComposerLayoutMetrics.inputX(p, collapsedTextInset))
        val collapsedRightPad = px(collapsedTextInset) + px(4f)
        val collapsedWidth = width - collapsedRightPad - trailingWidth
        val expandedWidth = width - inputX - px(ComposerLayoutMetrics.expandedTextInset)
        val inputWidth = (collapsedWidth + (expandedWidth - collapsedWidth) * p).roundToInt().coerceAtLeast(0)
        val leadingWidth = (width - trailingWidth - px(4f)).roundToInt().coerceAtLeast(0)
        val leadingPlaceable = leadings.map { it.measure(Constraints(maxWidth = leadingWidth, maxHeight = constraints.maxHeight)) }
        val controls = maxOf(
            px(ComposerLayoutMetrics.configuredRowHeight).roundToInt(),
            leadingPlaceable.maxOfOrNull { it.height } ?: 0,
            trailingPlaceable.maxOfOrNull { it.height } ?: 0,
        )
        val gap = if (expanded) px(ComposerLayoutMetrics.expandedRowGap).roundToInt() else 0
        // In a short window the editor scrolls before it takes space from the controls.
        val inputMax = if (constraints.hasBoundedHeight && expanded) {
            (constraints.maxHeight - gap - controls).coerceAtLeast(0)
        } else {
            constraints.maxHeight
        }
        val inputPlaceable = inputs.map { it.measure(Constraints(minWidth = inputWidth, maxWidth = inputWidth, maxHeight = inputMax)) }
        val inputHeight = inputPlaceable.maxOfOrNull { it.height } ?: 0
        val height = if (expanded) inputHeight + gap + controls else max(inputHeight, controls)
        val laidOut = height.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, laidOut) {
            val controlsY = laidOut - controls / 2f
            val inputY = if (expanded) 0 else (controlsY - inputHeight / 2f).roundToInt()
            inputPlaceable.forEach { it.placeRelative(inputX.roundToInt(), inputY) }
            leadingPlaceable.forEach { it.placeRelative(0, (controlsY - it.height / 2f).roundToInt()) }
            trailingPlaceable.forEach { it.placeRelative(width - it.width, (controlsY - it.height / 2f).roundToInt()) }
        }
    }
}

@Composable
private fun ComposerInput(
    expanded: Boolean,
    text: String,
    placeholder: String,
    field: TextFieldState?,
    onFocusedChange: (Boolean) -> Unit,
) {
    val topInset = if (expanded) ComposerTunables.expandedTopInset.dp else 0.dp
    val colors = MaterialTheme.colorScheme
    Box {
        if (field?.text?.isEmpty() ?: text.isEmpty()) {
            Text(
                placeholder,
                style = OpenCodeTextStyles.body,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = topInset).then(if (field != null) Modifier.clearAndSetSemantics {} else Modifier),
            )
        }
        if (field != null) {
            ComposerTextInput(field, topInset, placeholder, onFocusedChange)
        } else if (text.isNotEmpty()) {
            Text(text, Modifier.padding(top = topInset), style = OpenCodeTextStyles.body, color = colors.onSurface)
        }
    }
}

@Composable
private fun ComposerTextInput(state: TextFieldState, appliedTopInset: Dp, accessibilityLabel: String, onFocusedChange: (Boolean) -> Unit) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focusRequester) {
        withFrameNanos { }
        focusRequester.requestFocus()
        keyboard?.show()
    }
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        state = state,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = appliedTopInset)
            .focusRequester(focusRequester)
            .onFocusChanged { onFocusedChange(it.isFocused) }
            .semantics { contentDescription = accessibilityLabel },
        textStyle = OpenCodeTextStyles.body.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
    )
}

@Composable
private fun ComposerLeadingControls(expanded: Boolean, showAttachment: Boolean) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ComposerTunables.leadingSpacing.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showAttachment) AttachmentPickerButton()
        if (expanded) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(ComposerTunables.leadingSpacing.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Pi", Modifier.padding(horizontal = 8.dp), style = OpenCodeTextStyles.subheadline.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
                OnePickerChip("Sonnet 4.6", Modifier.weight(1f, fill = false))
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun AttachmentPickerButton() {
    Box(
        Modifier.size(48.dp).fixtureButton("Add attachment"),
        contentAlignment = Alignment.Center,
    ) {
        OcIcon("plus")
    }
}

@Composable
private fun OnePickerChip(name: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).fixtureButton("Choose model", name),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                name,
                style = OpenCodeTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            OcIcon("down", size = 11.dp, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun SlashCommandButton() {
    Box(
        Modifier.size(48.dp).fixtureButton("Slash commands"),
        contentAlignment = Alignment.Center,
    ) {
        Text("/", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge)
    }
}

// OpenCode DictationViews.kt:504–515; the static menu shares Intervene's trailing edge above the dock.
@Composable
private fun DeliveryMenu(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val itemColors = MenuDefaults.itemColors(disabledTextColor = colors.onSurface, disabledLeadingIconColor = colors.onSurface)
    Column(
        modifier.width(IntrinsicSize.Max)
            .background(colors.surface, ComposerShape)
            .border(1.dp, colors.outline, ComposerShape)
            .padding(vertical = 8.dp),
    ) {
        DropdownMenuItem(
            text = { Text("Steer now") },
            leadingIcon = { OcIcon("right", size = 16.dp) },
            onClick = {},
            modifier = Modifier.fixtureButton("Steer now"),
            enabled = false,
            colors = itemColors,
        )
        DropdownMenuItem(
            text = { Text("Queue next") },
            leadingIcon = { OcIcon("clock", size = 16.dp) },
            onClick = {},
            modifier = Modifier.fixtureButton("Queue next"),
            enabled = false,
            colors = itemColors,
        )
    }
}

@Composable
private fun TrailingButton(stop: Boolean, hasDraft: Boolean) {
    val colors = MaterialTheme.colorScheme
    val filled = stop || hasDraft
    Box(
        Modifier.size(48.dp).fixtureButton(if (stop) "Stop reply" else "Send message"),
        contentAlignment = Alignment.Center,
    ) {
        ComposerControlLabel(
            systemImage = if (stop) "stop" else "send",
            foreground = if (filled) colors.onPrimary else colors.onSurface,
            background = if (filled) colors.primary else colors.surfaceVariant,
        )
    }
}

@Composable
private fun ComposerControlLabel(systemImage: String, foreground: Color, background: Color) {
    val fontScale = LocalDensity.current.fontScale
    // The filled face grows inside the fixed 48 dp slot without moving its neighbors.
    val diameter = (ComposerTunables.faceDiameter * fontScale).coerceIn(ComposerTunables.faceDiameter, 46f)
    val textScale = min(fontScale, 28f / 17f)
    Box(
        Modifier
            .size(diameter.dp)
            .clip(ComposerShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        OcIcon(systemImage, size = (24f * textScale).dp, tint = foreground)
    }
}

@Composable
private fun DraftProjectsOverlay() {
    Column(Modifier.fillMaxWidth()) {
        DraftProjectRow("Notebook", "folder", chosen = true)
        DraftProjectRow("All Projects", "search", chosen = false)
    }
}

@Composable
private fun DraftProjectRow(title: String, symbol: String, chosen: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (chosen) Modifier.background(colors.secondaryContainer, ComposerShape) else Modifier)
            .padding(start = 17.dp, end = 16.dp)
            .clearAndSetSemantics {
                role = Role.Button
                disabled()
                selected = chosen
                contentDescription = title
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
            OcIcon(symbol, tint = if (chosen) colors.onSecondaryContainer else colors.onSurfaceVariant)
        }
        Text(
            title,
            style = OpenCodeTextStyles.body.copy(fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal),
            color = if (chosen) colors.onSecondaryContainer else colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (chosen) OcIcon("check", size = 16.dp, tint = colors.onSecondaryContainer)
    }
}

@Composable
private fun WatchDock() {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OcIcon("computer", size = 16.dp)
            Text("Watching · PC has control", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        DockAction("Take control", Modifier.align(Alignment.End))
    }
}

@Composable
private fun OfflineDock() {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).background(colors.errorContainer, ComposerShape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Offline · Last update", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        Text("Delivery not confirmed", style = MaterialTheme.typography.labelLarge, color = colors.onErrorContainer)
        Text("Your draft is kept. It won’t be sent again automatically.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
        Column {
            Text("Retained draft", style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
            Text(Draft, style = OpenCodeTextStyles.body, color = colors.onSurface)
        }
        DockAction("Reconnect", Modifier.align(Alignment.End))
    }
}

@Composable
private fun DockAction(label: String, modifier: Modifier = Modifier, filled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .then(if (filled) Modifier.background(colors.primary, ComposerShape) else Modifier)
            .fixtureButton(label)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (filled) colors.onPrimary else colors.onSurface)
    }
}

// Fixture faces show placement and meaning, not an action that pretends to succeed.
private fun Modifier.fixtureButton(label: String, value: String? = null): Modifier = clearAndSetSemantics {
    contentDescription = label
    role = Role.Button
    disabled()
    if (value != null) stateDescription = value
}
