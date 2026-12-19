/*
 * Copyright (c) 2026 Anomaly. MIT; see assets/licenses/OpenCode.txt.
 * Upstream: android/core/src/main/kotlin/ai/opencode/core/ui/OpenCodeTextField.kt
 * and android/feature/composer/src/main/kotlin/ai/opencode/feature/composer/modelpicker/OnePickerSurface.kt
 * Revision: 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e
 */
package dev.remotepi

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
// The drawn surface catches taps in its whitespace instead of dismissing through to the scrim.
internal fun Modifier.panelSurface(): Modifier = pointerInput(Unit) { detectTapGestures {} }

@Composable
internal fun PanelSearch(
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    clearable: Boolean = false,
    textStyle: TextStyle = OpenCodeTextStyles.callout,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(4.dp)
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .border(if (focused) 3.dp else 1.dp, colors.outline, shape)
            .padding(start = 10.dp, end = if (clearable && text.isNotEmpty()) 0.dp else 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OcIcon("search", size = 18.dp, tint = colors.onSurfaceVariant)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) {
                Text(label, style = textStyle, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                singleLine = true,
                textStyle = textStyle.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.onSurface),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = label },
            )
        }
        if (clearable && text.isNotEmpty()) {
            Box(
                Modifier.size(48.dp).clickable(role = Role.Button) { onTextChange("") },
                contentAlignment = Alignment.Center,
            ) {
                OcIcon("close", "Clear search", size = 20.dp)
            }
        }
    }
}
