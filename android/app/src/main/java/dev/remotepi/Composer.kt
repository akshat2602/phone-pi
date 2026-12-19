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

 * Adapted from OpenCode Mobile Android at 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e:
 * android/feature/session/src/main/kotlin/ai/opencode/feature/session/ComposerViews.kt,
 * SessionViewComposer.kt, SessionViewComposerControls.kt and DictationViews.kt;
 * android/feature/composer/src/main/kotlin/ai/opencode/feature/composer/ComposerTextInput.kt
 * and modelpicker/OnePickerChip.kt. See assets/licenses/OpenCode.txt.
 */
package dev.remotepi

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.window.PopupProperties
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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
    const val faceDiameter = 40f
    const val trailingSpacing = 4f
    const val leadingSpacing = 9f
}

@Composable
internal fun SessionDock(
    state: UiState,
    session: Session,
    compact: Boolean,
    onModels: () -> Unit,
    dispatch: (Action) -> Unit,
    question: Dialog?,
    modifier: Modifier = Modifier,
) {
    val view = session.draftKey(state.epoch)
    val sameView = state.draftKey == null || state.draftKey == view
    val draft = state.draft?.takeIf { sameView && it.first == session.id }?.second.orEmpty()
    val image = state.image.takeIf { sameView }
    val uncertain = sameView && state.uncertainSession == (session.id to session.piId)
    val canEdit = state.connected && !state.restoring && session.live && state.ready && state.control &&
        !state.opening && !session.compacting && !state.dialogOpen && state.pendingPrompt == null && !state.readingImage
    // The picker must stay registered when the editor is replaced by a status or question dock.
    val attachmentPicker = rememberComposerAttachmentPicker(
        view, canLaunch = canEdit && !session.busy && image == null && isRegularComposerText(draft), dispatch = dispatch,
    )
    if (question != null) {
        key(question.id, state.epoch) {
            QuestionDock(question, state.epoch, dispatch, modifier = modifier)
        }
        return
    }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    key(view) {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val tight = compact || maxHeight < 132.dp
            val margin = if (keyboard || tight) ComposerTunables.keyboardHorizontalMargin else ComposerTunables.horizontalMargin
            // The conversation host already applies system and IME insets and reserves the transcript.
            val dock = Modifier.fillMaxWidth().padding(
                start = margin.dp, end = margin.dp,
                top = if (tight) 0.dp else 6.dp,
                bottom = if (keyboard && !tight) ComposerTunables.keyboardGap.dp else 0.dp,
            )
            val status = when {
                !state.connected -> "Offline · Last update"
                state.restoring -> "Checking session…"
                !session.live -> "Session ended"
                !state.ready -> "Waiting for Pi. Check the PC for prompts."
                !state.control -> when (session.owner) {
                    "pc" -> "Watching · PC has control"
                    "phone" -> "Watching · Another connection has control"
                    "" -> "Watching · No controller"
                    else -> "Watching"
                }
                else -> null
            }
            if (status != null) {
                val take = state.connected && !state.restoring && session.live && !state.control
                StatusDock(
                    status = status,
                    offline = !state.connected,
                    watching = take && state.ready,
                    uncertain = uncertain,
                    draft = draft,
                    image = image,
                    canRemove = state.pendingPrompt == null,
                    action = when {
                        !state.connected -> "Reconnect"
                        take -> "Take control"
                        else -> null
                    },
                    actionEnabled = !state.connected || !state.opening,
                    onAction = { dispatch(if (state.connected) Action.Take else Action.Retry) },
                    onRemove = { dispatch(Action.RemoveImage) },
                    modifier = dock,
                )
            } else {
                Composer(state, session, draft, image, uncertain, tight, keyboard, canEdit, attachmentPicker, onModels, dispatch, dock)
            }
        }
    }
}

@Composable
private fun Composer(
    state: UiState,
    session: Session,
    draft: String,
    image: Attachment?,
    uncertain: Boolean,
    compact: Boolean,
    keyboard: Boolean,
    canEdit: Boolean,
    attachmentPicker: ComposerAttachmentPicker?,
    onModels: () -> Unit,
    dispatch: (Action) -> Unit,
    modifier: Modifier,
) {
    val busy = session.busy || session.compacting
    val regular = isRegularComposerText(draft)
    val textOnly = regular && draft.isNotBlank() && image == null
    val canBrowse = !busy && image == null && canEdit
    val canIntervene = session.busy && !session.compacting && textOnly
    val hasUrgentStatus = uncertain || image != null || state.pendingPrompt != null || state.readingImage
    val slash = commandPrefix(draft)
    var commandPanel by remember(state.epoch, canBrowse, slash != null) { mutableStateOf<Boolean?>(null) }
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    BoxWithConstraints(
        modifier.clip(ComposerShape).background(colors.surface)
            .border(if (focused) 3.dp else 1.dp, if (focused) colors.primary else colors.outline, ComposerShape),
    ) composerBounds@{
        val fontScale = LocalDensity.current.fontScale
        val expandedControls = !compact && fontScale <= 1.4f && maxWidth >= 288.dp
        val expanded = !compact && (focused || keyboard || draft.isNotEmpty() || commandPanel == true)
        val canShowInlineCommands = maxHeight >= (if (expanded) 184.dp else 120.dp)
        val innerVertical = if (maxHeight < ComposerTunables.barHeight.dp) 0.dp else ComposerTunables.innerVertical.dp
        val compactChoicesHeight = maxOf(48.dp, with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() } * 2)
        val compactBusyHeight = 48.dp + ComposerTunables.expandedRowGap.dp + compactChoicesHeight + innerVertical * 2
        // The two choice targets can each wrap to two lines beside Stop without taking the editor's line.
        val inlineIntervention = compact && keyboard && canIntervene && maxWidth >= 280.dp && maxHeight >= compactBusyHeight
        val reservedEditorAndControlsHeight = when {
            inlineIntervention -> compactBusyHeight
            expanded -> 128.dp
            else -> 64.dp
        }
        ComposerWithStatus(reservedEditorAndControlsHeight, hasUrgentStatus, status = {
            if (uncertain) DeliveryWarning(false)
            if (state.pendingPrompt != null) DockStatus("Waiting for confirmation…")
            if (state.readingImage) DockStatus("Reading image…")
            if (image != null) ComposerImage(image, state.pendingPrompt == null, onRemove = { dispatch(Action.RemoveImage) })
        }) { statusFits, extrasRemaining ->
            val canDeliver = canEdit && statusFits
            val canSend = canDeliver && draft.isNotBlank() && draft.trim() != "/" && (image == null || regular)
            val inlineCommands = canShowInlineCommands && (!hasUrgentStatus || extrasRemaining >= 56.dp)
            val commandsAvailable = canBrowse && (inlineCommands || !hasUrgentStatus)
            val showCommands = commandsAvailable && (commandPanel ?: (slash != null && inlineCommands))
            val matches = remember(state.commands, slash, showCommands) {
                if (showCommands) state.commands.filter { slash == null || it.name.startsWith(slash, ignoreCase = true) }
                    .distinctBy { it.name } else emptyList()
            }
            val choose: (Command) -> Unit = {
                if (showCommands && it in matches) {
                    commandPanel = false
                    dispatch(Action.Edit(insertComposerCommand(it.name, draft)))
                }
            }
            BackHandler(enabled = showCommands && inlineCommands && !keyboard) { commandPanel = false }
            if (showCommands && inlineCommands) {
                CommandRows(matches, choose, Modifier.heightIn(max = minOf(248.dp, extrasRemaining)))
            } else if (canDeliver && textOnly && extrasRemaining >= 48.dp && !(compact && keyboard)) {
                DockAction("Start subtask", { dispatch(Action.Child(draft)) }, Modifier.padding(horizontal = 12.dp), filled = false)
            }
            Box(
                Modifier.fillMaxWidth().padding(horizontal = ComposerTunables.innerHorizontal.dp)
                    .padding(top = if (expanded) 0.dp else innerVertical, bottom = innerVertical),
            ) {
                ComposerLayout(
                    separateRows = expanded || inlineIntervention,
                    input = {
                        ComposerInput(
                            draft = draft,
                            placeholder = when {
                                session.compacting -> "Compacting history"
                                state.dialogOpen -> "Answer the question first"
                                busy -> "Steer or queue"
                                else -> "Message Pi"
                            },
                            expanded = expanded,
                            maxLines = if (compact) 1 else if (busy) 2 else 6,
                            editable = canEdit,
                            focusOnReady = !busy && canEdit && draft.isEmpty() && image == null &&
                                state.messages.isEmpty() && state.delta.isEmpty() && state.tools.isEmpty(),
                            onEdit = { if (canEdit) dispatch(Action.Edit(it)) },
                            onFocusedChange = { focused = it },
                        )
                    },
                    leading = {
                        if (!busy) {
                            val options = state.options.takeIf { expanded && expandedControls && !state.dialogOpen }
                            val picker = attachmentPicker.takeUnless { showCommands }
                            if (picker != null || options != null) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(ComposerTunables.leadingSpacing.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (picker != null) key(state.epoch) { AttachmentPicker(picker) }
                                    if (options != null) {
                                        ComposerModelPicker(options, enabled = canEdit, onModels = onModels,
                                            allowPiLabel = this@composerBounds.maxWidth >= 320.dp && fontScale <= 1.2f,
                                            modifier = Modifier.weight(1f, fill = false))
                                    }
                                }
                            }
                        }
                    },
                    trailing = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(ComposerTunables.trailingSpacing.dp),
                            verticalAlignment = if (inlineIntervention) Alignment.Bottom else Alignment.CenterVertically,
                        ) {
                            if (busy) {
                                val stopLabel = if (session.compacting) "Stop compaction" else "Stop reply"
                                if (expandedControls && (canIntervene || session.compacting)) {
                                    DockAction(stopLabel, { dispatch(Action.Abort) }, enabled = !state.opening, filled = false)
                                } else {
                                    TrailingButton(stopLabel, stop = true, enabled = !state.opening) { dispatch(Action.Abort) }
                                }
                                if (canIntervene) {
                                    // IME-first Back closes the choices when it changes the keyboard inset.
                                    var deliveryMenu by remember(state.epoch, canDeliver, draft, keyboard, inlineIntervention) {
                                        mutableStateOf(false)
                                    }
                                    val select: (Boolean) -> Unit = { steer ->
                                        if (deliveryMenu && canDeliver) {
                                            deliveryMenu = false
                                            dispatch(if (steer) Action.Steer(draft) else Action.Queue(draft))
                                        }
                                    }
                                    if (inlineIntervention && deliveryMenu && canDeliver) {
                                        DockAction("Steer now", { select(true) }, Modifier.weight(1f), narrow = true)
                                        DockAction("Queue next", { select(false) }, Modifier.weight(1f), narrow = true)
                                    } else {
                                        if (inlineIntervention) Spacer(Modifier.weight(1f))
                                        Box {
                                            DockAction("Intervene", { deliveryMenu = true }, enabled = canDeliver, narrow = !expandedControls)
                                            if (!inlineIntervention) {
                                                DeliveryMenu(deliveryMenu && canDeliver, keyboard, { deliveryMenu = false }, onSelect = select)
                                            }
                                        }
                                    }
                                }
                            } else {
                                Box {
                                    SlashCommandButton(commandsAvailable) { commandPanel = !showCommands }
                                    if (!inlineCommands) {
                                        DropdownMenu(
                                            expanded = showCommands,
                                            onDismissRequest = { commandPanel = false },
                                            modifier = Modifier.heightIn(max = 248.dp),
                                            shape = ComposerShape,
                                            containerColor = colors.surface,
                                            shadowElevation = 0.dp,
                                            border = BorderStroke(1.dp, colors.outline),
                                        ) {
                                            if (matches.isEmpty()) Text("No matching commands", Modifier.padding(12.dp))
                                            for (command in matches) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text("/${command.name}", style = OpenCodeTextStyles.subheadline, fontFamily = OcMono)
                                                            Text(command.sourceLabel(), style = OpenCodeTextStyles.subheadline)
                                                        }
                                                    },
                                                    onClick = { choose(command) },
                                                )
                                            }
                                        }
                                    }
                                }
                                TrailingButton("Send", stop = false, enabled = canSend) {
                                    if (canSend) dispatch(Action.Send(draft))
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ComposerWithStatus(
    reservedEditorAndControlsHeight: Dp,
    hasStatus: Boolean,
    status: @Composable () -> Unit,
    content: @Composable (statusFits: Boolean, extrasRemaining: Dp) -> Unit,
) {
    val scroll = rememberScrollState()
    SubcomposeLayout(Modifier.fillMaxWidth()) { constraints ->
        val optionalExtrasCap = 296.dp.roundToPx()
        // Required status may use spare height beyond the optional-controls cap.
        val statusMaxHeight = if (constraints.hasBoundedHeight) {
            (constraints.maxHeight - reservedEditorAndControlsHeight.roundToPx()).coerceAtLeast(0)
        } else optionalExtrasCap
        val statusPlaceable = if (hasStatus && statusMaxHeight >= 24.dp.roundToPx()) {
            subcompose("status") {
                Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 12.dp)) { status() }
            }.single().measure(constraints.copy(minHeight = 0, maxHeight = statusMaxHeight))
        } else null
        val statusHeight = statusPlaceable?.height ?: 0
        // Scroll measures the full status before the delivery controls are composed.
        val statusFits = !hasStatus || statusPlaceable != null && scroll.maxValue == 0
        val extrasRemaining = (minOf(statusMaxHeight, optionalExtrasCap) - statusHeight).coerceAtLeast(0).toDp()
        val body = subcompose("body") {
            Column(Modifier.fillMaxWidth()) { content(statusFits, extrasRemaining) }
        }.single().measure(constraints.offset(vertical = -statusHeight))
        layout(body.width, statusHeight + body.height) {
            statusPlaceable?.placeRelative(0, 0)
            body.placeRelative(0, statusHeight)
        }
    }
}

// ComposerViews.kt:188–193, 213–217, 240–315; the same three slots in both dock positions.
@Composable
private fun ComposerLayout(
    separateRows: Boolean,
    input: @Composable () -> Unit,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Layout(contents = listOf(input, leading, trailing)) { (inputs, leadings, trailings), constraints ->
        val p = if (separateRows) 1f else 0f
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 320.dp.roundToPx()
        val px = { v: Float -> v.dp.toPx() }
        val trailingPlaceable = trailings.map { it.measure(Constraints(maxWidth = width, maxHeight = constraints.maxHeight)) }
        val trailingWidth = trailingPlaceable.maxOfOrNull { it.width } ?: 0
        val textInset = if (leadings.isEmpty()) ComposerTunables.expandedTextLeading else ComposerTunables.textLeading
        val inputX = px(textInset + (ComposerTunables.expandedTextLeading - textInset) * p)
        val collapsedWidth = width - px(textInset + 4f) - trailingWidth
        val expandedWidth = width - inputX - px(ComposerTunables.expandedTextLeading)
        val inputWidth = (collapsedWidth + (expandedWidth - collapsedWidth) * p).roundToInt().coerceAtLeast(0)
        val leadingWidth = (width - trailingWidth - px(4f)).roundToInt().coerceAtLeast(0)
        val leadingPlaceable = leadings.map { it.measure(Constraints(maxWidth = leadingWidth, maxHeight = constraints.maxHeight)) }
        val controls = maxOf(
            px(ComposerTunables.barHeight - 2 * ComposerTunables.innerVertical).roundToInt(),
            leadingPlaceable.maxOfOrNull { it.height } ?: 0,
            trailingPlaceable.maxOfOrNull { it.height } ?: 0,
        )
        val gap = if (separateRows) px(ComposerTunables.expandedRowGap).roundToInt() else 0
        // A growing draft scrolls before it takes height from the controls.
        val inputMax = if (constraints.hasBoundedHeight && separateRows) {
            (constraints.maxHeight - gap - controls).coerceAtLeast(0)
        } else constraints.maxHeight
        val inputPlaceable = inputs.map { it.measure(Constraints(minWidth = inputWidth, maxWidth = inputWidth, maxHeight = inputMax)) }
        val inputHeight = inputPlaceable.maxOfOrNull { it.height } ?: 0
        val height = if (separateRows) inputHeight + gap + controls else max(inputHeight, controls)
        val laidOut = height.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, laidOut) {
            val controlsY = if (separateRows) laidOut - controls / 2f else laidOut / 2f
            val inputY = if (separateRows) 0 else (laidOut - inputHeight) / 2
            inputPlaceable.forEach { it.placeRelative(inputX.roundToInt(), inputY) }
            leadingPlaceable.forEach { it.placeRelative(0, (controlsY - it.height / 2f).roundToInt()) }
            trailingPlaceable.forEach { it.placeRelative(width - it.width, (controlsY - it.height / 2f).roundToInt()) }
        }
    }
}

@Composable
private fun ComposerInput(
    draft: String,
    placeholder: String,
    expanded: Boolean,
    maxLines: Int,
    editable: Boolean,
    focusOnReady: Boolean,
    onEdit: (String) -> Unit,
    onFocusedChange: (Boolean) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focusRequester) {
        if (focusOnReady) {
            withFrameNanos { }
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    // Keep selection/IME composition in memory; only the model owns the text and delivery receipts.
    var cursor by remember { mutableStateOf(TextFieldValue(draft, TextRange(draft.length))) }
    val value = if (cursor.text == draft) cursor else TextFieldValue(draft, TextRange(draft.length))
    SideEffect { if (cursor != value) cursor = value }
    val colors = MaterialTheme.colorScheme
    val top = if (expanded) ComposerTunables.expandedTopInset.dp else 0.dp
    BasicTextField(
        value = value,
        onValueChange = {
            if (editable) {
                cursor = it
                if (it.text != draft) onEdit(it.text)
            } else if (it.text == draft) cursor = it
        },
        readOnly = !editable,
        modifier = Modifier.fillMaxWidth().heightIn(min = if (expanded) 0.dp else 48.dp)
            .focusRequester(focusRequester).onFocusChanged { onFocusedChange(it.isFocused) }
            .semantics { contentDescription = "Message" },
        textStyle = OpenCodeTextStyles.body.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        maxLines = maxLines,
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().padding(top = top), contentAlignment = Alignment.CenterStart) {
                if (draft.isEmpty()) {
                    Text(placeholder, Modifier.clearAndSetSemantics {}, style = OpenCodeTextStyles.body,
                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                inner()
            }
        },
    )
}

private val ModelText get() = OpenCodeTextStyles.subheadline.copy(fontWeight = FontWeight.Medium)

@Composable
private fun ComposerModelPicker(
    options: ModelOptions, enabled: Boolean, onModels: () -> Unit, allowPiLabel: Boolean, modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Layout(modifier = modifier, content = {
        if (allowPiLabel) Text("Pi", Modifier.padding(horizontal = 8.dp), style = ModelText, color = colors.onSurface)
        OnePickerChip(options, enabled, onModels)
    }) { children, constraints ->
        val chip = children.last()
        val gap = ComposerTunables.leadingSpacing.dp.roundToPx()
        // The weighted slot already excludes Attach, Commands and Send. Give the chip first claim on it.
        val identity = if (allowPiLabel) children.first().takeIf {
            it.maxIntrinsicWidth(Constraints.Infinity) + gap + chip.maxIntrinsicWidth(Constraints.Infinity) <= constraints.maxWidth
        }?.measure(constraints) else null
        val chipX = identity?.let { it.width + gap } ?: 0
        val model = chip.measure(constraints.offset(horizontal = -chipX))
        val height = maxOf(model.height, identity?.height ?: 0)
        layout(chipX + model.width, height) {
            identity?.let { it.placeRelative(0, (height - it.height) / 2) }
            model.placeRelative(chipX, (height - model.height) / 2)
        }
    }
}

@Composable
private fun OnePickerChip(options: ModelOptions, enabled: Boolean, onModels: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val model = options.model.ifBlank { "Not reported" }
    val thinking = options.thinking.ifBlank { "Not reported" }
    Row(
        Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(ComposerShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onModels)
            .semantics { contentDescription = "Model: $model. Thinking: $thinking" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(model.substringAfterLast('/'), style = ModelText, color = colors.onSurface,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        OcIcon("down", size = 11.dp, tint = colors.onSurfaceVariant)
    }
}

@Composable
private fun SlashCommandButton(enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(ComposerShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Commands" },
        contentAlignment = Alignment.Center,
    ) {
        Text("/", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// DictationViews.kt:504–515; the material menu is anchored to the Intervene action.
@Composable
private fun DeliveryMenu(expanded: Boolean, keyboard: Boolean, onDismiss: () -> Unit, onSelect: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BackHandler(enabled = expanded && !keyboard, onBack = onDismiss)
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismiss,
        // The default focusable menu takes window focus from the editor and its IME.
        properties = PopupProperties(focusable = false, dismissOnBackPress = false, excludeFromSystemGesture = false),
        shape = ComposerShape, containerColor = colors.surface, shadowElevation = 0.dp,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        DropdownMenuItem(text = { Text("Steer now") }, leadingIcon = { OcIcon("right", size = 16.dp) },
            onClick = { onSelect(true) })
        DropdownMenuItem(text = { Text("Queue next") }, leadingIcon = { OcIcon("clock", size = 16.dp) },
            onClick = { onSelect(false) })
    }
}

@Composable
private fun TrailingButton(label: String, stop: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(48.dp).clip(ComposerShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        ComposerControlLabel(
            systemImage = if (stop) "stop" else "send",
            foreground = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
            background = if (enabled) colors.primary else colors.surfaceVariant,
        )
    }
}

@Composable
private fun ComposerControlLabel(systemImage: String, foreground: Color, background: Color) {
    val fontScale = LocalDensity.current.fontScale
    val diameter = (ComposerTunables.faceDiameter * fontScale).coerceIn(ComposerTunables.faceDiameter, 46f)
    val textScale = min(fontScale, 28f / 17f)
    Box(Modifier.size(diameter.dp).clip(ComposerShape).background(background), contentAlignment = Alignment.Center) {
        OcIcon(systemImage, size = (24f * textScale).dp, tint = foreground)
    }
}

@Composable
private fun StatusDock(
    status: String,
    offline: Boolean,
    watching: Boolean,
    uncertain: Boolean,
    draft: String,
    image: Attachment?,
    canRemove: Boolean,
    action: String?,
    actionEnabled: Boolean,
    onAction: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.padding(bottom = 8.dp).then(
            if (offline) Modifier.background(colors.errorContainer, ComposerShape).padding(12.dp) else Modifier,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (watching) OcIcon("computer", size = 16.dp)
                Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = if (offline) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface)
            }
            if (uncertain) DeliveryWarning(offline, draft.isNotEmpty() || image != null)
            if (draft.isNotEmpty() || image != null) {
                Column {
                    Text("Retained draft", style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
                    if (draft.isNotEmpty()) Text(draft, style = OpenCodeTextStyles.body, color = colors.onSurface)
                    if (image != null) ComposerImage(image, canRemove, onRemove, onErrorContainer = offline)
                }
            }
        }
        if (action != null) DockAction(action, onAction, Modifier.align(Alignment.End), enabled = actionEnabled)
    }
}

@Composable
private fun DeliveryWarning(offline: Boolean, retained: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Text("Delivery not confirmed", style = MaterialTheme.typography.labelLarge,
            color = if (offline) colors.onErrorContainer else colors.error)
        Text(
            when {
                offline && retained -> "Your draft is kept. It won’t be sent again automatically."
                offline -> "Reconnect and check the conversation. Nothing will be sent again automatically."
                else -> "Delivery unknown. Check the conversation before sending again."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun DockStatus(text: String) {
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun DockAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = true,
    narrow: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val background = if (enabled) colors.primary else colors.surfaceVariant
    val foreground = if (!enabled) colors.onSurfaceVariant else if (filled) colors.onPrimary else colors.onSurface
    Box(
        modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(ComposerShape)
            .then(if (filled) Modifier.background(background) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (narrow) 8.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = foreground)
    }
}
