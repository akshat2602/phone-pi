package dev.remotepi

import java.io.InputStream
import java.util.Base64

internal fun readImage(input: InputStream): Attachment {
    val bytes = ByteArray(4 * 1024 * 1024)
    var size = 0
    while (size < bytes.size) {
        val count = input.read(bytes, size, bytes.size - size)
        if (count < 0) break
        require(count > 0)
        size += count
    }
    require(size < bytes.size || input.read() == -1)
    val mimeType = when {
        bytes[0] == 0x89.toByte() && bytes.decodeToString(1, 8) == "PNG\r\n\u001a\n" -> "image/png"
        bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte() -> "image/jpeg"
        else -> throw IllegalArgumentException("Unsupported image")
    }
    return Attachment(mimeType, Base64.getEncoder().encodeToString(bytes.copyOf(size)))
}
