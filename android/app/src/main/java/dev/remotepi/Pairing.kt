package dev.remotepi

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
internal fun PairingScreen(state: UiState, onForget: () -> Unit, dispatch: (Action) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val viewportHeight = maxHeight
        Column(
            // Fill the safe viewport on roomy screens; let the same content scroll when it grows.
            Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PairingMark()
                Text("Remote Pi", style = OpenCodeTextStyles.headline)
            }
            Spacer(Modifier.weight(1f))
            PairingDiagram()
            Text("Pair with your PC", Modifier.semantics { heading() }, style = OpenCodeTextStyles.title1,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (state.pairing || state.verifyAccess) {
                val error = state.error
                if (error.isNullOrBlank()) {
                    Text(if (state.pairing) "Contacting the PC…" else "Checking access…",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                } else {
                    PairingError(error)
                    if (state.verifyAccess && !state.pairing) {
                        Button(onClick = { dispatch(Action.Retry) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Reconnect")
                        }
                        TextButton(onClick = onForget, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Forget PC", color = colors.error)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
            } else {
                Text("Connect both devices to Tailscale. Run this command in a private terminal on your PC.",
                    Modifier.fillMaxWidth())
                Surface(color = colors.surfaceVariant, shape = MaterialTheme.shapes.small) {
                    Text("remote-pi pair", Modifier.fillMaxWidth().padding(12.dp), color = colors.onSurface,
                        style = OpenCodeTextStyles.footnote.copy(fontFamily = OcMono))
                }
                Text("The first scan grants access. The code expires in two minutes.",
                    Modifier.fillMaxWidth(), color = colors.onSurfaceVariant, style = OpenCodeTextStyles.subheadline)
                state.error?.takeIf { it.isNotBlank() }?.let { PairingError(it) }
                Spacer(Modifier.weight(1f))
                var scanError by remember { mutableStateOf(false) }
                val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
                    val text = result.contents
                    if (text != null && runCatching { Pc.invitation(text) }.isSuccess) {
                        dispatch(Action.Pair(text))
                    } else if (text != null || result.originalIntent != null) {
                        scanError = true
                    }
                }
                Button(onClick = {
                    scanError = false
                    try {
                        scanner.launch(ScanOptions().setCaptureActivity(PairScanner::class.java)
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setBeepEnabled(false).setBarcodeImageEnabled(false)
                            .setPrompt("Scan the code on your PC"))
                    } catch (_: ActivityNotFoundException) {
                        scanError = true
                    } catch (_: SecurityException) {
                        scanError = true
                    }
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) {
                    Text("Scan QR code")
                }
                if (scanError) PairingError("Check camera access and scan a Remote Pi code.")
            }
        }
    }
}

@Composable
private fun PairingMark() {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.size(36.dp).background(colors.primary, MaterialTheme.shapes.small)) {
        val unit = size.width / 32f
        val ink = colors.onPrimary
        val stroke = 2.dp.toPx()
        drawLine(ink, Offset(8f, 10f) * unit, Offset(14f, 16f) * unit, stroke, StrokeCap.Round)
        drawLine(ink, Offset(14f, 16f) * unit, Offset(8f, 22f) * unit, stroke, StrokeCap.Round)
        drawLine(ink, Offset(17f, 22f) * unit, Offset(24f, 22f) * unit, stroke, StrokeCap.Round)
    }
}

@Composable
private fun PairingDiagram() {
    val ink = MaterialTheme.colorScheme.onSurface
    val details = remember {
        PathParser().parsePathString("M40 72L49 81L40 90 M56 90H70 M188 99H217 M209 91L217 99L209 107 M256 53H269")
            .toPath()
    }
    Canvas(Modifier.widthIn(max = 312.dp).fillMaxWidth().height(196.dp)) {
        val factor = minOf(size.width / 312f, size.height / 196f)
        if (factor == 0f) return@Canvas
        withTransform({
            translate((size.width - 312f * factor) / 2, (size.height - 196f * factor) / 2)
            scale(factor, factor, pivot = Offset.Zero)
        }) {
            val stroke = Stroke(width = 2.dp.toPx() / factor, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val corner = CornerRadius(4.dp.toPx() / factor)
            drawRoundRect(ink, Offset(21f, 48f), Size(143f, 91f), corner, style = stroke)
            drawRoundRect(ink, Offset(10f, 139f), Size(165f, 9f), corner, style = stroke)
            drawRoundRect(ink, Offset(230f, 39f), Size(65f, 119f), corner, style = stroke)
            drawPath(details, ink, style = stroke)
        }
    }
}

@Composable
internal fun ForgetDialog(dismiss: () -> Unit, dispatch: (Action) -> Unit) {
    RemoteAlertDialog(
        onDismissRequest = dismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Forget this PC?") },
        text = {
            Text("This removes the pairing from this phone. Revoke access on the PC if needed.",
                Modifier.verticalScroll(rememberScrollState()))
        },
        dismissButton = {
            TextButton(onClick = dismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(onClick = {
                dismiss()
                dispatch(Action.Forget)
            }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Forget PC", color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

@Composable
private fun PairingError(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.errorContainer, contentColor = colors.onErrorContainer, shape = MaterialTheme.shapes.small) {
        Text(text, Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite })
    }
}
