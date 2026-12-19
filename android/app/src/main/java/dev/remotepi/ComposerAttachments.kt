/*
 * Adapted from OpenCode Mobile Android at 4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e:
 * android/feature/composer/src/main/kotlin/ai/opencode/feature/composer/AttachmentPicker.kt and
 * android/feature/session/src/main/kotlin/ai/opencode/feature/session/SessionView.kt,
 * SessionViewAttachments.kt and SessionPopupMenus.kt.
 * Copyright (c) 2026 Anomaly, MIT; see assets/licenses/OpenCode.txt.
 */
package dev.remotepi

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import java.nio.ByteBuffer
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val AttachmentShape = RoundedCornerShape(4.dp)
private const val MaxImageBytes = 4 * 1024 * 1024
private const val MaxImagePixels = 16_000_000L
private const val PreviewSide = 256

internal class ComposerAttachmentRequest : ViewModel() {
    private data class Pending(val registration: String, val view: DraftKey, val photo: Boolean)
    private var pending by mutableStateOf<Pending?>(null)

    fun isPending(registration: String) = pending?.registration == registration

    fun begin(registration: String, view: DraftKey, photo: Boolean): Boolean {
        if (isPending(registration)) return false
        pending = Pending(registration, view, photo)
        return true
    }

    fun finish(registration: String, view: DraftKey, photo: Boolean): DraftKey? {
        val request = pending?.takeIf { it.registration == registration && it.photo == photo } ?: return null
        pending = null
        return request.view.takeIf { it == view }
    }
}

internal class ComposerAttachmentPicker(val enabled: Boolean, val choose: (Boolean) -> Unit)

@Composable
internal fun rememberComposerAttachmentPicker(
    view: DraftKey,
    canLaunch: Boolean,
    dispatch: (Action) -> Unit,
): ComposerAttachmentPicker? {
    val owner = checkNotNull(LocalView.current.findViewTreeViewModelStoreOwner())
    val request = remember(owner) { ViewModelProvider(owner)[ComposerAttachmentRequest::class.java] }
    // Only an opaque registration token is saved. The initiating draft identity stays in memory.
    val registration = rememberSaveable { UUID.randomUUID().toString() }
    var pickerError by remember(view, canLaunch) { mutableStateOf<String?>(null) }
    val onPick: (Boolean, Uri?) -> Unit = { photo, uri ->
        val key = request.finish(registration, view, photo)
        if (key != null && uri != null) {
            if (uri.scheme == ContentResolver.SCHEME_CONTENT && !uri.authority.isNullOrBlank()) dispatch(Action.Attach(uri, key))
            else pickerError = "The picker did not return an image file."
        }
    }
    val photos = rememberLauncherForActivityResult(remember { ActivityResultContracts.PickVisualMedia() }) { onPick(true, it) }
    val files = rememberLauncherForActivityResult(remember { ActivityResultContracts.OpenDocument() }) { onPick(false, it) }
    pickerError?.let { error ->
        RemoteAlertDialog(
            onDismissRequest = { pickerError = null },
            title = { Text("Cannot choose image") },
            text = { Text(error) },
            confirmButton = { TextButton(onClick = { pickerError = null }) { Text("Close") } },
        )
    }
    return if (!canLaunch) null else ComposerAttachmentPicker(enabled = !request.isPending(registration)) { photo ->
        if (request.begin(registration, view, photo)) {
            try {
                if (photo) photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                else files.launch(arrayOf("image/png", "image/jpeg"))
            } catch (_: ActivityNotFoundException) {
                request.finish(registration, view, photo)
                pickerError = "No image picker available."
            }
        }
    }
}

@Composable
internal fun AttachmentPicker(picker: ComposerAttachmentPicker) {
    var expanded by remember { mutableStateOf(false) }
    val choose: (Boolean) -> Unit = { photo ->
        if (expanded && picker.enabled) {
            expanded = false
            picker.choose(photo)
        }
    }
    val colors = MaterialTheme.colorScheme
    Box {
        Box(
            Modifier.size(48.dp).clip(AttachmentShape)
                .clickable(enabled = picker.enabled, role = Role.Button) { expanded = true }
                .semantics { contentDescription = "Attach image" },
            contentAlignment = Alignment.Center,
        ) { OcIcon("plus") }
        DropdownMenu(
            expanded = expanded, onDismissRequest = { expanded = false },
            shape = AttachmentShape, containerColor = colors.surface, shadowElevation = 0.dp,
            border = BorderStroke(1.dp, colors.outline),
        ) {
            DropdownMenuItem(text = { Text("Choose photo") }, leadingIcon = { OcIcon("image", size = 20.dp) },
                onClick = { choose(true) })
            DropdownMenuItem(text = { Text("Choose image file") }, leadingIcon = { OcIcon("file", size = 20.dp) },
                onClick = { choose(false) })
        }
    }
}

@Composable
internal fun ComposerImage(image: Attachment, canRemove: Boolean, onRemove: () -> Unit, onErrorContainer: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val preview by produceState<ImageBitmap?>(null, image) {
        value = null
        value = withContext(Dispatchers.Default) { decodeAttachmentPreview(image) }
    }
    val color = if (onErrorContainer) colors.onErrorContainer else colors.onSurface
    Row(
        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val bitmap = preview
        if (bitmap == null) OcIcon("image", "Image attached", size = 24.dp, tint = color)
        else Image(bitmap, "Attached image preview", Modifier.size(56.dp).clip(AttachmentShape))
        TextButton(onClick = onRemove, enabled = canRemove, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Remove image · ${image.mimeType}", color = if (canRemove) color else color.copy(alpha = 0.6f))
        }
    }
}

private fun decodeAttachmentPreview(image: Attachment): ImageBitmap? = try {
    require(image.mimeType == "image/png" || image.mimeType == "image/jpeg")
    require(image.data.length <= 4 * ((MaxImageBytes + 2) / 3))
    val bytes = Base64.getDecoder().decode(image.data)
    require(bytes.size <= MaxImageBytes)
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        require(info.mimeType == image.mimeType)
        decoder.setTargetSampleSize(attachmentPreviewSampleSize(info.size.width, info.size.height))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }.asImageBitmap()
} catch (_: Exception) {
    null
}

internal fun attachmentPreviewSampleSize(width: Int, height: Int): Int {
    require(width > 0 && height > 0 && width.toLong() * height <= MaxImagePixels)
    val largest = maxOf(width, height)
    var sample = 1
    while (largest > PreviewSide * sample) sample *= 2
    return sample
}
