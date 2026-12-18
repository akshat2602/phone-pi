package dev.remotepi.ocpreview

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val corner = RoundedCornerShape(4.dp)
private val previewShapes = Shapes(corner, corner, corner, corner, corner)

private fun previewColors(dark: Boolean): ColorScheme {
    val page = if (dark) Color(0xFF171E2A) else Color(0xFFFAF4E8)
    val ink = if (dark) Color(0xFFEEF4FF) else Color(0xFF18202B)
    val muted = if (dark) Color(0xFF939EAE) else Color(0xFF736C61)
    val selected = if (dark) Color(0xFF556277) else Color(0xFFBFB19C)
    val code = if (dark) Color(0xFF354155) else Color(0xFFEEE6D7)
    val outline = if (dark) Color(0xFF8995A8) else Color(0xFF736C61)
    val validation = if (dark) Color(0xFFFFB4AB) else Color(0xFF943B54)
    val failure = if (dark) Color(0xFF492F39) else Color(0xFFFBE5E7)
    val failureTitle = if (dark) Color(0xFFFFB4AE) else validation
    val success = if (dark) Color(0xFF89E5BF) else Color(0xFF14674B)
    val scheme = if (dark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
        background = page, onBackground = ink,
        surface = page, onSurface = ink,
        primary = ink, onPrimary = page, primaryContainer = selected, onPrimaryContainer = ink,
        secondary = ink, onSecondary = page, secondaryContainer = selected, onSecondaryContainer = ink,
        tertiary = success, onTertiary = page, tertiaryContainer = page, onTertiaryContainer = success,
        onSurfaceVariant = muted, surfaceVariant = code,
        outline = outline, outlineVariant = ink.copy(alpha = if (dark) 0.40f else 0.50f),
        error = validation, onError = page, errorContainer = failure, onErrorContainer = failureTitle,
        inverseSurface = ink, inverseOnSurface = page, inversePrimary = page,
        surfaceTint = Color.Transparent,
        surfaceBright = page, surfaceDim = page,
        surfaceContainerLowest = page, surfaceContainerLow = page, surfaceContainer = page,
        surfaceContainerHigh = page, surfaceContainerHighest = page,
    )
}

@Composable
internal fun OcTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = remember(dark) { previewColors(dark) }
    MaterialTheme(colorScheme = colors, typography = OpenCodeTypography, shapes = previewShapes) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface, content = content)
    }
}
