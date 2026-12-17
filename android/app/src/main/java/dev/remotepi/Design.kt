package dev.remotepi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

@OptIn(ExperimentalTextApi::class)
private val InterfaceFont = FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
    Font(R.font.adwaita_sans, weight = it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
})

internal val CodeStyle = TextStyle(fontFamily = FontFamily(Font(R.font.jetbrains_mono_nl)), fontSize = 12.sp, lineHeight = 17.sp)
private val Body = TextStyle(fontFamily = InterfaceFont, fontSize = 13.sp, lineHeight = 18.sp)
private val Metadata = Body.copy(fontSize = 12.sp, lineHeight = 16.sp)
private val Heading = Body.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
internal val AppTypography = Typography(
    headlineSmall = Heading,
    titleLarge = Heading,
    titleMedium = Heading.copy(fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = Body.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = Body, bodyMedium = Body, bodySmall = Metadata,
    labelLarge = Body.copy(fontWeight = FontWeight.Medium),
    labelMedium = Metadata.copy(fontWeight = FontWeight.Medium), labelSmall = Metadata,
)

private val Ink = Color(0xFF282A36)
private val Paper = Color(0xFFF8F8F2)
private val Amber = Color(0xFFFFB86C)
private val Cream = Color(0xFFFFFBEB)
private val TextInk = Color(0xFF1F1F1F)

internal val Day = lightColorScheme(
    primary = Color(0xFF644AC9), onPrimary = Color.White,
    primaryContainer = Color(0xFFECE7FC), onPrimaryContainer = Ink,
    secondary = Color(0xFF036A96), secondaryContainer = Color(0xFFE2EEF4), onSecondaryContainer = Ink,
    tertiary = Color(0xFFA34D14), tertiaryContainer = Color(0xFFFFE7CB), onTertiaryContainer = TextInk,
    error = Color(0xFFCB3A2A), background = Cream, onBackground = TextInk, surface = Cream, onSurface = TextInk,
    surfaceVariant = Color(0xFFF3EFDF), onSurfaceVariant = Color(0xFF6C664B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFAF6E7),
    surfaceContainer = Color(0xFFF3EFDF), surfaceContainerHigh = Color(0xFFEEEADA),
    surfaceContainerHighest = Color(0xFFEAE6D6), surfaceTint = Color.Transparent,
    outline = Color(0xFF6C664B), outlineVariant = Color(0xFFCFCFDE), inverseSurface = Ink, inverseOnSurface = Paper,
)
internal val Night = darkColorScheme(
    primary = Color(0xFFBD93F9), onPrimary = Ink,
    primaryContainer = Color(0xFF44475A), onPrimaryContainer = Paper,
    secondary = Color(0xFF8BE9FD), secondaryContainer = Color(0xFF343D54), onSecondaryContainer = Paper,
    tertiary = Amber, tertiaryContainer = Color(0xFF593F36), onTertiaryContainer = Paper,
    error = Color(0xFFFF9494), background = Ink, onBackground = Paper, surface = Ink, onSurface = Paper,
    surfaceVariant = Color(0xFF44475A), onSurfaceVariant = Color(0xFFC1C4DA),
    surfaceContainerLowest = Color(0xFF21222C), surfaceContainerLow = Color(0xFF303240),
    surfaceContainer = Color(0xFF343746), surfaceContainerHigh = Color(0xFF383B4D),
    surfaceContainerHighest = Color(0xFF44475A), surfaceTint = Color.Transparent,
    outline = Color(0xFFA3A8C3), outlineVariant = Color(0xFF55596F), inverseSurface = Paper, inverseOnSurface = Ink,
)

@Composable
internal fun PiMark(size: Dp = 30.dp) {
    Canvas(Modifier.size(size)) {
        val u = this.size.width / 32
        drawRoundRect(Ink, cornerRadius = CornerRadius(10 * u))
        drawLine(Paper, Offset(8 * u, 10 * u), Offset(14 * u, 16 * u), 2.6f * u, StrokeCap.Round)
        drawLine(Paper, Offset(14 * u, 16 * u), Offset(8 * u, 22 * u), 2.6f * u, StrokeCap.Round)
        drawLine(Amber, Offset(17 * u, 22 * u), Offset(24 * u, 22 * u), 2.6f * u, StrokeCap.Round)
    }
}

@Composable
internal fun PairIllustration() {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(196.dp)) {
        val factor = minOf(size.width / 312, size.height / 196)
        withTransform({
            translate((size.width - 312 * factor) / 2, (size.height - 196 * factor) / 2)
            scale(factor, factor, Offset.Zero)
        }) {
            for (x in 0..18) for (y in 0..10) {
                drawCircle(colors.outlineVariant, 1.25f, Offset(12f + x * 16, 18f + y * 16))
            }
            fun frame(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Color) {
                drawRoundRect(fill, Offset(x, y), Size(w, h), CornerRadius(r))
                drawRoundRect(colors.onSurface, Offset(x, y), Size(w, h), CornerRadius(r), Stroke(3f))
            }
            drawCircle(colors.primaryContainer, 76f, Offset(112f, 94f))
            frame(21f, 48f, 143f, 94f, 9f, colors.surface)
            frame(10f, 139f, 165f, 9f, 4f, colors.surface)
            drawRoundRect(Ink, Offset(28f, 55f), Size(129f, 77f), CornerRadius(4f))
            drawLine(Paper, Offset(43f, 73f), Offset(51f, 81f), 3f, StrokeCap.Round)
            drawLine(Paper, Offset(51f, 81f), Offset(43f, 89f), 3f, StrokeCap.Round)
            drawLine(Amber, Offset(57f, 89f), Offset(70f, 89f), 3f, StrokeCap.Round)
            frame(230f, 39f, 65f, 119f, 13f, colors.surface)
            drawRoundRect(colors.primaryContainer, Offset(237f, 47f), Size(51f, 101f), CornerRadius(8f))
            drawLine(colors.onSurface, Offset(256f, 53f), Offset(269f, 53f), 3f, StrokeCap.Round)
            for (i in 0..7) drawCircle(Amber, 2.6f, Offset(120f + 18 * i, 99f))
            drawCircle(Amber, 16f, Offset(262f, 99f))
            drawLine(Ink, Offset(255f, 99f), Offset(260f, 104f), 3f, StrokeCap.Round)
            drawLine(Ink, Offset(260f, 104f), Offset(270f, 94f), 3f, StrokeCap.Round)
        }
    }
}

@Composable
internal fun ControlLine(state: UiState, session: Session, hasControl: Boolean, onModels: () -> Unit, dispatch: (Action) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val available = state.connected && session.live
    val tint = when {
        !available -> colors.outline
        hasControl -> colors.primary
        else -> colors.tertiary
    }
    val status = when {
        !state.connected -> "Read only · Offline"
        !session.live -> "Read only · Session ended"
        !hasControl && session.owner == "pc" -> "Read only · PC has control"
        !hasControl -> "Read only"
        !state.ready -> "Pi is not ready. Check the PC."
        else -> null
    }
    Column {
        if (available && (session.busy || session.compacting)) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(3.dp).semantics {
                    contentDescription = if (session.compacting) "Compacting history" else "Pi is working"
                },
                color = colors.secondary,
            )
        }
        if (status != null) {
            Text(status, Modifier.padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelLarge, color = if (available) tint else colors.onSurfaceVariant)
        } else if (state.options != null && !state.dialogOpen) {
            ModelSelector(state.options, onModels, enabled = !session.busy && !session.compacting)
        }
        if (available && !hasControl) {
            Button(onClick = { dispatch(Action.Take) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Take control")
            }
        }
    }
}

@Composable
private fun ModelSelector(options: ModelOptions, onModels: () -> Unit, enabled: Boolean) {
    TextButton(onClick = onModels, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(2.dp)) {
        Text(options.model.substringAfterLast('/') + " · " + options.thinking + if (enabled) " ▾" else "",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics {
                contentDescription = "Model: ${options.model}. Thinking: ${options.thinking}"
            })
    }
}
