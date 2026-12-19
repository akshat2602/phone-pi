// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Anomaly. See assets/licenses/OpenCode.txt.
// Adapted from OpenCode Mobile Android at 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e:
// android/feature/composer/src/main/kotlin/ai/opencode/feature/composer/{RequestDockView,RequestDockRows}.kt

package dev.remotepi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

internal fun questionAnswerError(kind: String, text: String): String? = when {
    (kind == "input" || kind == "editor") && '\u0000' in text -> "Remove the null character."
    kind == "input" && ('\n' in text || '\r' in text) -> "Enter one line."
    text.length > 65536 || text.encodeToByteArray().size > 65536 -> "Answer is too long."
    else -> null
}

@Composable
internal fun QuestionDock(
    question: Dialog,
    epoch: Long,
    dispatch: (Action) -> Unit,
    modifier: Modifier = Modifier,
) = key(question.id, epoch) {
    val colors = MaterialTheme.colorScheme
    val editor = question.kind == "editor"
    val supported = question.remote && question.kind in setOf("confirm", "select", "input", "editor")
    var input by remember { mutableStateOf(if (editor) question.message else "") }
    val error = remember(question.kind, input) { questionAnswerError(question.kind, input) }
    fun answer(value: String?) {
        if (supported && (value == null || questionAnswerError(question.kind, value) == null)) {
            dispatch(Action.Answer(question.id, epoch, value))
        }
    }
    LazyColumn(modifier.fillMaxWidth().background(colors.surface),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 8.dp)) {
        item { RequestHeader(supported, onCancel = { answer(null) }) }
        item {
            Column {
                Text(question.title.ifBlank { "Question from Pi" }, Modifier.padding(bottom = 4.dp).semantics { heading() },
                    style = OpenCodeTextStyles.body, color = colors.onSurface)
                // Only the PC decides whether the question has expired.
                if (question.deadline > 0) {
                    val time = remember(question.deadline) { DateFormat.getTimeInstance().format(Date(question.deadline)) }
                    Text("Answer before $time", style = OpenCodeTextStyles.footnote, color = colors.onSurfaceVariant)
                }
            }
        }
        if (!supported) item {
            Text("Answer this question on the PC.", style = OpenCodeTextStyles.body)
        } else when (question.kind) {
            "select" -> itemsIndexed(question.choices) { index, choice ->
                Column {
                    if (index != 0) HorizontalDivider(color = colors.outline)
                    RequestOptionRow(choice) { answer(choice) }
                }
            }
            "confirm" -> {
                if (question.message.isNotEmpty()) item { Text(question.message, style = OpenCodeTextStyles.body) }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { answer("no") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("No") }
                        TextButton(onClick = { answer("yes") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Yes") }
                    }
                }
            }
            "input", "editor" -> {
                item {
                    OutlinedTextField(
                        value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(),
                        singleLine = !editor, maxLines = if (editor) 4 else 1,
                        label = { Text("Answer") },
                        placeholder = if (!editor && question.message.isNotEmpty()) ({ Text(question.message) }) else null,
                        isError = error != null, supportingText = if (error != null) ({ Text(error) }) else null,
                    )
                }
                item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        TextButton(onClick = { answer(input) }, enabled = error == null,
                            modifier = Modifier.heightIn(min = 48.dp)) { Text("Submit") }
                    }
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun RequestHeader(supported: Boolean, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            Column {
                Text("Extension question", style = OpenCodeTextStyles.footnote.copy(fontWeight = FontWeight.Medium), color = colors.onSurface)
                if (supported) Text("You’re in control", style = OpenCodeTextStyles.footnote, color = colors.onSurfaceVariant)
            }
        }
        if (supported) TextButton(onClick = onCancel, modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp)) {
            Text("Cancel")
        }
    }
}

@Composable
private fun RequestOptionRow(title: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(22.dp).heightIn(min = 22.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(18.dp).border(1.dp, colors.outline, CircleShape))
        }
        Text(title.ifBlank { "Empty choice" }, Modifier.weight(1f), style = OpenCodeTextStyles.body,
            color = colors.onSurface)
    }
}
