package dev.remotepi.ocpreview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun OcIcon(
    name: String,
    label: String? = null,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 24.dp,
) {
    val path = remember(name) { PathParser().parsePathString(iconPath(name)).toPath() }
    val description = if (label == null) Modifier else Modifier.semantics { contentDescription = label }
    Canvas(modifier.size(size).then(description)) {
        val factor = this.size.minDimension / 24f
        if (factor == 0f) return@Canvas
        val offset = this.size.center - Offset(12f, 12f) * factor
        withTransform({
            translate(offset.x, offset.y)
            scale(factor, factor, pivot = Offset.Zero)
        }) {
            drawPath(path, tint, style = Stroke(width = 2.dp.toPx() / factor, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private fun iconPath(name: String): String = when (name) {
    "menu" -> "M4 6H20 M4 12H20 M4 18H20"
    "more" -> "M5 12h.1 M12 12h.1 M19 12h.1"
    "plus" -> "M5 12H19 M12 5V19"
    "send" -> "M12 20V4 M5 11L12 4L19 11"
    "stop" -> "M6 6H18V18H6Z"
    "commands" -> "M4 5H20V19H4Z M7 9L10 12L7 15 M13 15H17"
    "folder" -> "M3 6Q3 5 4 5H9L11 7H20Q21 7 21 8V18Q21 19 20 19H4Q3 19 3 18Z"
    "search" -> "M17 10.5A6.5 6.5 0 1 1 4 10.5A6.5 6.5 0 1 1 17 10.5 M15.1 15.1L20 20"
    "close" -> "M6 6L18 18 M18 6L6 18"
    "check" -> "M5 12L10 17L19 7"
    "copy" -> "M8 8H20V21H8Z M16 8V3H4V17H8"
    "down" -> "M6 9L12 15L18 9"
    "right" -> "M9 6L15 12L9 18"
    "back" -> "M20 12H4 M11 5L4 12L11 19"
    "edit" -> "M4 20L5 15L16 4Q17 3 18 4L20 6Q21 7 20 8L9 19Z M14 6L18 10"
    "settings" -> "M9 3H15L16 6L19 6L22 11L20 13L21 16L17 20L14 19L12 21L7 19L7 16L4 15L3 10L6 8L6 5Z M15 12A3 3 0 1 1 9 12A3 3 0 1 1 15 12"
    "image" -> "M3 5H21V19H3Z M3 16L9 10L17 19 M14 15L17 12L21 16 M17 8h.1"
    "file" -> "M5 3H14L19 8V21H5Z M14 3V8H19 M8 13H16 M8 17H14"
    "code" -> "M8 7L3 12L8 17 M16 7L21 12L16 17 M14 5L10 19"
    "arrowDown" -> "M12 4V20 M5 13L12 20L19 13"
    "clock" -> "M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12 M12 6V12L16 14"
    "star" -> "M12 3L14.7 8.6L21 9.6L16.5 14L17.6 20.2L12 17.3L6.4 20.2L7.5 14L3 9.6L9.3 8.6Z"
    "attachment" -> "M9 13L15 7A2 2 0 0 1 18 10L10 18A4 4 0 0 1 4 12L13 3A5 5 0 0 1 20 10L11 19"
    "computer" -> "M3 4H21V16H3Z M12 16V21 M8 21H16"
    else -> error("Unknown preview icon: $name")
}
