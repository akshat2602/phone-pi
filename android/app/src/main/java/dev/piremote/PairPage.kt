package dev.piremote

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import com.journeyapps.barcodescanner.camera.CenterCropStrategy
import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.MessageDigest

@Composable
fun PairPage(ui: RemoteUi) {
    val context = LocalContext.current
    val activity = context.pairingActivity()
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    // The one-time QR credential stays in memory until the user confirms or cancels.
    var confirmation by remember { mutableStateOf<ScannedHost?>(null) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scanning = granted
        if (!granted) scanError = "Camera permission was denied. Allow camera access in Android Settings to scan."
    }
    fun back() {
        if (ui.state.busy) return
        if (scanning) scanning = false else activity?.finish()
    }
    BackHandler(enabled = ui.state.busy || scanning && confirmation == null) { back() }
    val visibleError = scanError ?: ui.state.error.takeIf { !scanning && confirmation == null && it.isNotBlank() }

    Column(Modifier.fillMaxSize()) {
        Bar(::back, "Pair a host")
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))
            Box(
                Modifier.size(64.dp).background(pi.soft, RoundedCornerShape(21.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Glyph("scan-qr-code", 34, pi.green)
            }
            Spacer(Modifier.height(20.dp))
            Label("Link your computer", Modifier.semantics { heading() },
                size = 30.0, weight = 630, tracking = -.05, height = 1.20, align = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Label(
                "Open Pi Remote on your computer and scan the one-time code shown in the terminal.",
                size = 14.0, color = pi.sub, tracking = -.288 / 14, height = 1.55, align = TextAlign.Center,
            )
            Spacer(Modifier.height(30.dp))
            PairScanBox(scanning, onCode = { raw ->
                if (scanning) {
                    scanning = false
                    confirmation = readScannedHost(raw)
                    if (confirmation == null) scanError = "Not a Pi Remote pairing QR. Scan the code shown on your computer."
                }
            }, onCameraError = {
                if (scanning) {
                    scanning = false
                    scanError = "Couldn’t open the camera. Close other apps using it and try again."
                }
            })
            Label(
                visibleError ?: if (scanning) "Place your computer’s QR code inside the frame" else "Camera is off until you scan",
                Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                size = 14.0, color = if (visibleError != null) pi.validation else pi.sub,
                tracking = -.288 / 14, height = 1.55, align = TextAlign.Center,
            )
        }
        Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)) {
            Wide(
                when {
                    ui.state.busy -> "Pairing…"
                    scanning -> "Cancel scan"
                    else -> "Scan pairing QR"
                },
                icon = if (scanning) null else "scan-line",
                enabled = !ui.state.busy,
                secondary = scanning,
            ) {
                if (scanning) {
                    scanning = false
                } else {
                    scanError = null
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        scanning = true
                    } else {
                        cameraPermission.launch(Manifest.permission.CAMERA)
                    }
                }
            }
        }
    }
    confirmation?.let { code ->
        Sheet("Confirm pairing", { confirmation = null }) {
            BasicText(
                buildAnnotatedString {
                    append("Check that this code matches the one on ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(code.host) }
                    append(" before pairing.")
                },
                style = TextStyle(
                    color = pi.sub, fontFamily = inter, fontSize = 14.sp,
                    lineHeight = 21.7.sp, letterSpacing = (-.288).sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                ),
            )
            Spacer(Modifier.height(16.dp))
            Label(
                code.number, Modifier.fillMaxWidth().background(pi.soft, RoundedCornerShape(18.dp)).padding(16.dp),
                size = 32.0, mono = true, tracking = .10, height = 1.50, align = TextAlign.Center,
            )
            PairSheetActions("Pair host", { confirmation = null }) {
                confirmation = null
                ui.pair(code.raw)
            }
        }
    }
}

@Composable
private fun PairScanBox(scanning: Boolean, onCode: (String) -> Unit, onCameraError: () -> Unit) {
    val green = pi.green
    val line = rememberInfiniteTransition(label = "Scan line").animateFloat(
        initialValue = .12f,
        targetValue = .88f,
        animationSpec = infiniteRepeatable(
            tween(2200, easing = CubicBezierEasing(.42f, 0f, .58f, 1f)), RepeatMode.Reverse,
        ),
        label = "Scan position",
    )
    Box(
        Modifier.fillMaxWidth().height(272.dp).clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF171E2A)).drawWithContent {
                drawContent()
                val y = size.height * line.value
                val x = size.width * .13f
                val glow = 15.dp.toPx()
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, green.copy(alpha = .24f), Color.Transparent), y - glow, y + glow),
                    topLeft = Offset(x, y - glow), size = Size(size.width * .74f, glow * 2),
                )
                drawRect(green, topLeft = Offset(x, y), size = Size(size.width * .74f, 2.dp.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        if (scanning) {
            PairCamera(Modifier.matchParentSize(), onCode, onCameraError)
        } else {
            Box(
                Modifier.size(140.dp).rotate(-5f).background(Color(0xFFFAF4E8), RoundedCornerShape(6.dp)).padding(9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Glyph("qr-code", 122, Color(0xFF18202B))
            }
        }
        Box(
            Modifier.matchParentSize().padding(horizontal = 53.dp, vertical = 26.dp)
                .border(2.dp, Color(0x70FFFFFF), RoundedCornerShape(20.dp)),
        )
    }
}

@Composable
private fun PairCamera(modifier: Modifier, onCode: (String) -> Unit, onError: () -> Unit) {
    val context = LocalContext.current
    val code by rememberUpdatedState(onCode)
    val error by rememberUpdatedState(onError)
    val insetX = with(LocalDensity.current) { 53.dp.roundToPx() }
    val insetY = with(LocalDensity.current) { 26.dp.roundToPx() }
    val preview = remember(context, insetX, insetY) {
        object : BarcodeView(context) {
            override fun calculateFramingRect(container: Rect, surface: Rect): Rect =
                Rect(container).apply {
                    if (!intersect(surface)) setEmpty()
                    else inset(insetX.coerceAtMost(width() / 4), insetY.coerceAtMost(height() / 4))
                }
        }.apply {
            setUseTextureView(true)
            previewScalingStrategy = CenterCropStrategy()
            decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE), null, Charsets.UTF_8.name(), 0)
            addStateListener(object : CameraPreview.StateListener {
                override fun cameraError(exception: Exception) = error()
                override fun previewSized() = Unit
                override fun previewStarted() = Unit
                override fun previewStopped() = Unit
                override fun cameraClosed() = Unit
            })
        }
    }
    key(preview) { AndroidView(factory = { preview }, modifier = modifier) }
    LifecycleResumeEffect(preview) {
        preview.decodeSingle { code(it.text) }
        try {
            preview.resume()
        } catch (_: RuntimeException) {
            error()
        }
        onPauseOrDispose {
            preview.stopDecoding()
            preview.pause()
        }
    }
}

@Composable
fun OfflineBanner(ui: RemoteUi) {
    if (ui.online) return
    val checking = ui.state.phase == "connecting"
    val revoked = ui.state.phase == "revoked"
    val color = pi.failureTitle
    Row(
        Modifier.fillMaxWidth().background(pi.failure).heightIn(min = 58.dp).padding(horizontal = 18.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph("wifi-off", color = color)
        Label(
            when {
                revoked -> "Pairing revoked"
                checking -> "Reconnecting…"
                else -> "Connection lost"
            },
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            size = 14.0, color = color, tracking = -.288 / 14,
        )
        val action = when {
            revoked -> "Host details"
            checking -> "Checking…"
            else -> "Reconnect"
        }
        Box(
            Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).press(action, !checking) {
                if (revoked) ui.panel("host") else ui.retry()
            },
            contentAlignment = Alignment.Center,
        ) {
            Label(action, size = 14.0, weight = 610, color = color, tracking = -.288 / 14)
        }
    }
}

@Composable
fun HostSheet(ui: RemoteUi, dismiss: () -> Unit) {
    var forgetting by remember { mutableStateOf(false) }
    var display by remember { mutableStateOf(false) }
    if (display) {
        DisplayFeedbackSheet(ui) { display = false }
        return
    }
    val checking = ui.state.phase == "connecting"
    val revoked = ui.state.phase == "revoked"
    Sheet(if (forgetting) "Forget host?" else "Remote host", { if (forgetting) forgetting = false else dismiss() }) {
        if (forgetting) {
            Label(
                "This removes the pairing and drafts from this phone. Pi sessions keep running. Before pairing again, run --unpair on your computer.",
                size = 14.0, color = pi.sub, height = 1.55,
            )
            PairSheetActions("Forget host", { forgetting = false }) {
                dismiss()
                ui.forget()
            }
        } else {
            Spacer(Modifier.height(6.dp))
            Column(Modifier.fillMaxWidth().background(pi.soft, RoundedCornerShape(18.dp)).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Glyph("laptop", 23)
                    Label(ui.host, Modifier.weight(1f), size = 15.0, weight = 700, maxLines = 2)
                    Box(Modifier.size(8.dp).background(if (ui.online) pi.green else pi.sub, CircleShape))
                    Label(
                        when {
                            ui.online -> "Connected"
                            revoked -> "Revoked"
                            checking -> "Reconnecting…"
                            else -> "Offline"
                        },
                        size = 15.0, height = 1.5,
                    )
                }
                val contact = if (ui.online || revoked) "" else lastContactAge(ui.lastOnline)
                Label(
                    when {
                        ui.online -> "Pi is running on your computer. Changes stay in its working directory."
                        contact.isNotBlank() && (ui.state.error.isBlank() || ui.state.error == CONNECTION_LOST) ->
                            "Last contact $contact. Run status is unknown. Your draft stays on this phone."
                        ui.state.error.isNotBlank() -> ui.state.error
                        else -> "The host is unreachable. Run status is unknown. Your draft stays on this phone."
                    },
                    Modifier.padding(vertical = 12.dp), size = 14.0, color = pi.sub,
                    tracking = -.288 / 14, height = 1.55,
                )
                val directory = ui.chat.chatText("directory").ifBlank {
                    ui.state.snapshot?.chatText("directory").orEmpty().ifBlank { ui.project }
                }
                if (directory.isNotBlank()) Label(directory, size = 13.5, mono = true, tracking = -.035, height = 1.6)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val branch = ui.branch.ifBlank { ui.chat.chatText("branch") }
                    val git = branch.isNotBlank()
                    Glyph(if (git) "git-branch" else "wifi", 15, pi.sub)
                    Label(if (git) branch else ui.state.ip, size = 13.0, color = pi.sub, height = 1.5)
                }
            }
            Spacer(Modifier.height(16.dp))
            if (!ui.online && !revoked) {
                Item("wifi", if (checking) "Checking…" else "Reconnect", enabled = !checking) {
                    dismiss()
                    ui.retry()
                }
            }
            if (ui.online || ui.id.isEmpty()) Item("sliders-horizontal", "Display & feedback") { display = true }
            Item("unplug", "Forget host") { forgetting = true }
        }
    }
}

@Composable
private fun DisplayFeedbackSheet(ui: RemoteUi, dismiss: () -> Unit) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    var haptics by remember(preferences) { mutableStateOf(preferences.getBoolean("haptics", false)) }
    val mode = if (ui.mode == "system") {
        if (isSystemInDarkTheme()) "dark" else "light"
    } else ui.mode
    Sheet("Display & feedback", dismiss) {
        Row(
            Modifier.fillMaxWidth().background(pi.soft, RoundedCornerShape(22.dp)).selectableGroup().padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for ((choice, label) in listOf("light" to "Light", "dark" to "Dark", "oled" to "OLED")) {
                val active = choice == mode
                val shape = RoundedCornerShape(20.dp)
                val background = if (active) Modifier.shadow(2.dp, shape).background(pi.selected, shape) else Modifier
                Box(
                    Modifier.weight(1f).heightIn(min = 42.dp).then(background).semantics {
                        role = Role.RadioButton
                        selected = active
                    }.press(label) { if (choice != ui.mode) ui.theme(choice) },
                    contentAlignment = Alignment.Center,
                ) {
                    Label(label, weight = 550, size = 14.0, color = if (active) pi.ink else pi.sub)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).press("Touch feedback") {
                haptics = !haptics
                preferences.edit().putBoolean("haptics", haptics).apply()
            }.padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Glyph("smartphone", 21)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label("Touch feedback", size = 15.0, weight = 510, tracking = -.288 / 15)
                Label("Short vibrations on supported devices", size = 13.0, color = pi.sub, tracking = -.288 / 13)
            }
            Label(if (haptics) "On" else "Off", size = 15.0, weight = 510, tracking = -.288 / 15)
        }
        Item("hand", "Gesture guide") { ui.route("gestures") }
    }
}

@Composable
private fun PairSheetActions(confirm: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Spacer(Modifier.height(22.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Wide("Cancel", modifier = Modifier.weight(169f), secondary = true, onClick = onCancel)
        Wide(confirm, modifier = Modifier.weight(189f), onClick = onConfirm)
    }
}

private tailrec fun Context.pairingActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.pairingActivity()
    else -> null
}

private class ScannedHost(val raw: String, val host: String, val number: String)

private fun readScannedHost(raw: String): ScannedHost? = try {
    val qr = JSONObject(raw)
    val host = qr.opt("host") as? String
    if (qr.opt("v") != 1 || host.isNullOrBlank() || host.any(Char::isISOControl) ||
        (qr.opt("ip") as? String).isNullOrBlank() || (qr.opt("port") as? Int) !in 1..65535 ||
        (qr.opt("ca") as? String).isNullOrBlank() || (qr.opt("code") as? String).isNullOrBlank() ||
        qr.opt("demo") !is Boolean
    ) null else ScannedHost(raw, host, pairingNumber(raw))
} catch (_: JSONException) {
    null
}

private fun pairingNumber(raw: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    val number = (ByteBuffer.wrap(bytes).int.toUInt() % 1_000_000u).toString().padStart(6, '0')
    return number.take(3) + " " + number.drop(3)
}
