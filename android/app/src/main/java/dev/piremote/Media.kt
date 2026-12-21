package dev.piremote

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.AtomicFile
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val maxAttachments = 4
private const val photoEdge = 1600
private val previewDownloads = Semaphore(2)

class MediaActions internal constructor(
    private val dictate: () -> Unit,
    private val pick: (Boolean) -> Unit,
) {
    fun voice() = dictate()
    fun images(fromEditor: Boolean = false) = pick(fromEditor)
}

@Composable
fun rememberMedia(ui: RemoteUi): MediaActions {
    val context = LocalContext.current.applicationContext
    val currentUi by rememberUpdatedState(ui)
    val scope = rememberCoroutineScope()
    var dictation by remember { mutableStateOf(false) }
    var pickerId by rememberSaveable { mutableStateOf<String?>(null) }
    var returnToEditor by rememberSaveable { mutableStateOf(false) }
    var selected by remember(ui.id) { mutableStateOf(emptyList<Uri>()) }
    var failure by remember(ui.id) { mutableStateOf("") }
    var upload by remember(ui.id) { mutableStateOf<Job?>(null) }
    fun accept(uris: List<Uri>) {
        val target = pickerId
        pickerId = null
        if (target == currentUi.id && uris.isNotEmpty()) {
            val remaining = (maxAttachments - currentUi.attachments.size).coerceAtLeast(0)
            val unique = uris.distinct()
            selected = unique.take(remaining)
            failure = ""
            if (unique.size > remaining) currentUi.toast("You can attach up to $maxAttachments images.")
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxAttachments), ::accept)
    val singlePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { accept(listOfNotNull(it)) }

    if (dictation) key(ui.id) { Dictation(ui, dismiss = { dictation = false }) }
    if (selected.isNotEmpty()) {
        val target = ui.id
        fun close() {
            upload?.cancel()
            selected = emptyList()
        }
        DisposableEffect(target) {
            onDispose { upload?.cancel() }
        }
        Sheet("Attach images", ::close) {
            val busy = upload != null
            val count = selected.size
            val overLimit = ui.attachments.size + count > maxAttachments
            val button = when {
                busy -> "Uploading…"
                count == 1 -> "Attach 1 image"
                else -> "Attach $count images"
            }
            Label(
                failure.ifEmpty {
                    if (overLimit) "Remove images to stay within the $maxAttachments-image limit."
                    else "Selected photos · Uploads to ${ui.host}"
                },
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (failure.isEmpty()) pi.sub else pi.validation, size = 14.0,
            )
            Column(
                Modifier.padding(vertical = 22.dp).heightIn(max = 310.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                for (row in selected.chunked(2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        for (uri in row) key(uri) {
                            val index = selected.indexOf(uri) + 1
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                                    .background(pi.positive)
                                    .border(2.dp, pi.green, RoundedCornerShape(18.dp))
                                    .press("Remove selected image $index", enabled = !busy) {
                                        selected = selected.filterNot { it == uri }
                                    }.padding(5.dp),
                            ) {
                                val bitmap by produceState<Bitmap?>(null, uri) {
                                    value = withContext(Dispatchers.IO) {
                                        try { decodePhoto(context, uri, 400) } catch (_: Exception) { null }
                                    }
                                }
                                Photo(bitmap, Modifier.fillMaxWidth().aspectRatio(320f / 308f), 15)
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Label("Image $index", size = 14.0, weight = 540)
                                    Box(Modifier.size(18.dp).background(pi.green, CircleShape), contentAlignment = Alignment.Center) {
                                        Glyph("check", 12, pi.paper)
                                    }
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Wide(button, enabled = !busy && ui.online && !overLimit) {
                val batch = selected
                failure = ""
                upload = scope.launch {
                    var failed = 0
                    var uncached = false
                    try {
                        for (uri in batch) {
                            if (currentUi.id != target || currentUi.attachments.size >= maxAttachments) break
                            try {
                                val bytes = withContext(Dispatchers.IO) { encodePhoto(context, uri) }
                                val id = currentUi.upload(bytes, "image/jpeg")
                                try {
                                    withContext(Dispatchers.IO) { cachePhoto(context, id, bytes) }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: IOException) {
                                    uncached = true
                                }
                                if (currentUi.id != target || currentUi.attachments.size >= maxAttachments) break
                                currentUi.attach(currentUi.attachments + id)
                                selected = selected.filterNot { it == uri }
                                if (selected.isEmpty() && returnToEditor) currentUi.focusDraft = true
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                failed++
                            }
                        }
                        if (failed != 0) failure =
                            if (failed == 1) "Couldn't attach 1 image. Retry or remove it."
                            else "Couldn't attach $failed images. Retry or remove them."
                        if (uncached) currentUi.toast("An image was attached, but its local preview couldn't be saved.")
                    } finally {
                        upload = null
                    }
                }
            }
            if (!ui.online) {
                Label("Reconnect to attach images.", Modifier.padding(top = 10.dp), size = 14.0, color = pi.sub)
            }
        }
    }
    return MediaActions(
        dictate = { dictation = true },
        pick = { fromEditor ->
            val remaining = maxAttachments - ui.attachments.size
            if (remaining <= 0) {
                ui.toast("You can attach up to $maxAttachments images.")
            } else {
                pickerId = ui.id
                returnToEditor = fromEditor
                try {
                    val images = ActivityResultContracts.PickVisualMedia.ImageOnly
                    if (remaining == 1) singlePicker.launch(PickVisualMediaRequest(images))
                    else picker.launch(PickVisualMediaRequest(images, maxItems = remaining))
                } catch (_: Exception) {
                    pickerId = null
                    ui.toast("Couldn't open the Android photo picker.")
                }
            }
        },
    )
}

private enum class DictationPhase { Permission, Starting, Listening, Processing, Ready, Failed }

private val voiceOffsets = IntArray(51) { it * 93 }
private val voiceBars = FloatArray(51) { i ->
    val envelope = sin(PI * i / 50).pow(.7)
    (5 + envelope * (13 + 43 * sin(i * .47).pow(2) + 14 * cos(i * 1.73).pow(2))).roundToInt().toFloat()
}

@Composable
private fun Dictation(ui: RemoteUi, dismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var phase by remember { mutableStateOf(DictationPhase.Permission) }
    var transcript by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var attempt by remember { mutableStateOf(0) }
    var allowed by remember { mutableStateOf(false) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var seconds by remember { mutableStateOf(0L) }
    var amplitude by remember { mutableStateOf(1f) }
    val onDevice = remember(context) {
        Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    }
    fun fail(message: String) {
        error = message
        phase = DictationPhase.Failed
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        if (!granted) fail("Allow microphone access to dictate. You can also enable it in Android Settings.")
    }
    LaunchedEffect(attempt) {
        if (!onDevice && !SpeechRecognizer.isRecognitionAvailable(context)) {
            fail("Speech recognition isn't available on this device.")
        } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            allowed = true
        } else {
            try {
                permission.launch(Manifest.permission.RECORD_AUDIO)
            } catch (_: IllegalStateException) {
                fail("Couldn't request microphone access. Try again.")
            }
        }
    }
    LaunchedEffect(phase) {
        if (phase == DictationPhase.Listening) {
            val start = SystemClock.elapsedRealtime()
            while (true) {
                seconds = (SystemClock.elapsedRealtime() - start) / 1000
                delay(250)
            }
        }
    }
    // Destroying and immediately rebinding on Retry can disconnect the new session.
    DisposableEffect(Unit) {
        onDispose { recognizer?.destroy() }
    }
    DisposableEffect(attempt, allowed, lifecycle) {
        var active = true
        var speech: SpeechRecognizer? = null
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && active) {
                active = false
                speech?.cancel()
                fail("Recording stopped when you left the app.")
            }
        }
        if (allowed) {
            phase = DictationPhase.Starting
            try {
                val engine = recognizer ?: if (Build.VERSION.SDK_INT >= 31 && onDevice) {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                } else SpeechRecognizer.createSpeechRecognizer(context)
                speech = engine
                recognizer = engine
                engine.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (active && phase == DictationPhase.Starting) phase = DictationPhase.Listening
                    }
                    override fun onRmsChanged(rmsdB: Float) {
                        if (active && phase == DictationPhase.Listening && rmsdB.isFinite()) {
                            amplitude = .65f + .35f * (rmsdB / 12f).coerceIn(0f, 1f)
                        }
                    }
                    override fun onEndOfSpeech() {
                        if (active && phase == DictationPhase.Listening) phase = DictationPhase.Processing
                    }
                    override fun onPartialResults(partial: Bundle?) {
                        if (active) partial.speechText()?.let { transcript = it }
                    }
                    override fun onResults(results: Bundle?) {
                        if (!active) return
                        active = false
                        results.speechText()?.let { transcript = it }
                        if (transcript.isBlank()) fail("No speech recognized. Try again.")
                        else phase = DictationPhase.Ready
                    }
                    override fun onError(code: Int) {
                        if (!active) return
                        active = false
                        if (code == SpeechRecognizer.ERROR_SERVER_DISCONNECTED) {
                            engine.destroy()
                            recognizer = null
                        }
                        fail(when (code) {
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone access was denied."
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech recognized. Try again."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition lost its connection. Try again."
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Speech recognition isn't available for this language."
                            else -> "Couldn't transcribe speech. Try again."
                        })
                    }
                    override fun onBeginningOfSpeech() = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                lifecycle.addObserver(observer)
                engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
            } catch (_: Exception) {
                active = false
                fail("Couldn't start speech recognition. Try again.")
            }
        }
        onDispose {
            if (active) speech?.cancel()
            active = false
            lifecycle.removeObserver(observer)
        }
    }
    Sheet("Dictate a message", dismiss) {
        val editable = phase == DictationPhase.Ready || phase == DictationPhase.Failed
        val listening = phase == DictationPhase.Starting || phase == DictationPhase.Listening
        val status = when (phase) {
            DictationPhase.Permission -> "Microphone access"
            DictationPhase.Starting -> "Starting…"
            DictationPhase.Listening -> "Listening"
            DictationPhase.Processing -> "Transcribing…"
            DictationPhase.Ready -> "Transcript ready"
            DictationPhase.Failed -> "Couldn't finish dictation"
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val accent = if (phase == DictationPhase.Failed) pi.validation else pi.green
            Row(
                Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(accent, CircleShape))
                Label(status, size = 15.0, weight = 550, color = accent)
                Label("${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}", size = 14.0, mono = true, color = pi.sub)
            }
            PulseBars(Modifier.widthIn(max = 304.dp).fillMaxWidth().height(104.dp),
                accent, voiceBars, voiceOffsets, 570, listening, amplitude)
            BasicTextField(
                value = transcript,
                onValueChange = { transcript = it },
                readOnly = !editable,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 22.dp)
                    .semantics { contentDescription = "Dictation transcript" },
                textStyle = TextStyle(color = pi.ink, fontFamily = inter, fontSize = 20.sp,
                    lineHeight = 28.4.sp, letterSpacing = (-.6).sp, textAlign = TextAlign.Center),
                minLines = 3,
                maxLines = 3,
                cursorBrush = SolidColor(pi.green),
            )
            Label(
                error.ifEmpty {
                    when {
                        editable -> "Edit the transcript before adding it"
                        onDevice -> "On-device speech recognition"
                        else -> "Android speech recognition · May use the network"
                    }
                },
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                size = 13.0, color = pi.sub, align = TextAlign.Center,
            )
            Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Wide("Cancel", modifier = Modifier.weight(1f), secondary = true) {
                    dismiss()
                    ui.focusDraft = true
                }
                Wide("Retry", "rotate-ccw", Modifier.weight(1f), secondary = true,
                    enabled = phase != DictationPhase.Permission) {
                    allowed = false
                    transcript = ""
                    error = ""
                    seconds = 0
                    amplitude = 1f
                    phase = DictationPhase.Permission
                    attempt++
                }
                Wide("Finish", modifier = Modifier.weight(1.25f),
                    enabled = (listening && recognizer != null) || (editable && transcript.isNotBlank())) {
                    if (listening) {
                        phase = DictationPhase.Processing
                        try {
                            recognizer?.stopListening()
                        } catch (_: Exception) {
                            fail("Couldn't finish recording. Try again.")
                        }
                    } else if (editable && transcript.isNotBlank()) {
                        val draft = ui.draft
                        ui.edit(draft + (if (draft.lastOrNull()?.isWhitespace() == false) " " else "") + transcript.trim())
                        dismiss()
                        ui.focusDraft = true
                    }
                }
            }
        }
    }
}

private fun Bundle?.speechText() =
    this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

@Composable
fun Attachments(ui: RemoteUi) {
    if (ui.attachments.isEmpty()) return
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ui.attachments.forEachIndexed { index, id ->
            Box(Modifier.size(79.dp, 70.dp)) {
                StoredPhoto(ui, id, index, Modifier.align(Alignment.BottomStart).size(68.dp, 65.dp), 160)
                Box(
                    Modifier.align(Alignment.TopEnd).size(40.dp).clip(CircleShape)
                        .semantics { contentDescription = "Remove image ${index + 1}" }
                        .press("Remove image ${index + 1}") {
                            ui.attach(ui.attachments.filterIndexed { i, _ -> i != index })
                        },
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Box(
                        Modifier.size(23.dp).background(pi.ink, CircleShape).border(2.dp, pi.paper, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Glyph("x", 14, pi.paper) }
                }
            }
        }
    }
}

@Composable
fun SentImages(ui: RemoteUi, ids: List<String>) {
    if (ids.isEmpty()) return
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ids.forEachIndexed { index, id ->
            StoredPhoto(ui, id, index, Modifier.size(128.dp, 123.dp), 320)
        }
    }
}

@Composable
private fun StoredPhoto(ui: RemoteUi, id: String, index: Int, modifier: Modifier, edge: Int) = key(id, edge) {
    val online = ui.online
    val context = LocalContext.current.applicationContext
    val keyboard = LocalSoftwareKeyboardController.current
    var open by remember { mutableStateOf(false) }
    val title = "Image ${index + 1}"
    val thumbnail by produceState<Bitmap?>(null, online) {
        if (value == null) value = readPhoto(context, id, edge, ui, online)
    }
    Photo(thumbnail, modifier.clip(RoundedCornerShape(11.dp)).semantics { contentDescription = title }
        .press("View $title") { keyboard?.hide(); open = true }, 11)
    if (open) {
        Sheet(title, { open = false }) {
            val bitmap by produceState<Bitmap?>(null, online) {
                if (value == null) value = readPhoto(context, id, photoEdge, ui, online)
            }
            val preview = bitmap ?: thumbnail
            if (preview == null) Label("Preview unavailable on this device.", color = pi.sub)
            else Photo(preview, Modifier.fillMaxWidth().heightIn(max = 480.dp)
                .aspectRatio(preview.width.toFloat() / preview.height), 15)
        }
    }
}

@Composable
private fun Photo(bitmap: Bitmap?, modifier: Modifier, radius: Int) {
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(pi.field), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Fit)
        } else {
            Glyph("image", 20, pi.sub, Modifier.semantics { contentDescription = "Image preview unavailable" })
        }
    }
}

private fun encodePhoto(context: Context, uri: Uri): ByteArray {
    val bitmap = decodePhoto(context, uri, photoEdge)
    return try {
        ByteArrayOutputStream().use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) throw IOException("Image compression failed")
            if (output.size() > maxImageBytes) throw IOException("Image exceeds 8 MiB")
            output.toByteArray()
        }
    } finally {
        bitmap.recycle()
    }
}

private fun decodePhoto(context: Context, uri: Uri, edge: Int): Bitmap {
    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT >= 28) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val (width, height) = info.size.run { width to height }
            val scale = (edge.toFloat() / maxOf(width, height)).coerceAtMost(1f)
            decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    options.inSampleSize = photoSample(options, edge)
    options.inJustDecodeBounds = false
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw IOException("Unreadable image")
    // BitmapFactory doesn't apply EXIF rotation on API 26–27.
    val orientation = try {
        resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    } catch (_: IOException) {
        null
    }
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
    }
    val scale = (edge.toFloat() / maxOf(bitmap.width, bitmap.height)).coerceAtMost(1f)
    matrix.postScale(scale, scale)
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
        if (it !== bitmap) bitmap.recycle()
    }
}

private fun photoSample(options: BitmapFactory.Options, edge: Int): Int {
    val longest = maxOf(options.outWidth, options.outHeight)
    var sample = 1
    while (longest / sample > edge * 2) sample *= 2
    return sample
}

private fun photoFile(context: Context, id: String): File {
    // IDs come from the companion; a digest can't be interpreted as a path.
    val name = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
    return File(File(context.noBackupFilesDir, "media"), "$name.jpg")
}

private fun cachePhoto(context: Context, id: String, bytes: ByteArray) {
    val file = photoFile(context, id)
    val atomic = AtomicFile(file)
    val stream = atomic.startWrite()
    try {
        stream.write(bytes)
        atomic.finishWrite(stream)
    } catch (e: IOException) {
        atomic.failWrite(stream)
        throw e
    }
}

private suspend fun readPhoto(context: Context, id: String, edge: Int, ui: RemoteUi, online: Boolean): Bitmap? {
    val cached = withContext(Dispatchers.IO) {
        val file = photoFile(context, id)
        if (file.length() in 1L..maxImageBytes.toLong()) decodePreview(edge) { BitmapFactory.decodeFile(file.path, it) }
        else null
    }
    if (cached != null || !online) return cached
    // Keep only the sampled bitmap in this composition; a late download cannot recreate a forgotten pairing's cache.
    return try {
        previewDownloads.withPermit {
            val bytes = ui.repo.download(id)
            withContext(Dispatchers.IO) {
                decodePreview(edge) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        null
    }
}

private inline fun decodePreview(edge: Int, decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inSampleSize = photoSample(options, edge)
    options.inJustDecodeBounds = false
    return decode(options)
}
