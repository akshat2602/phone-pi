package dev.remotepi

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ImageTest {
    private val jpeg = "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIs" +
        "IxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/wAALCAABAAEBAREA/8QAFAABAAAAAAAAAAAAAAAAAAAACP/EABQQAQAAAAAAAAAAAAAAAAAAAAD/2gAIAQEAAD8AP7//2Q=="

    @Test fun readImagePreservesJpegBytesAndAcceptsExactlyFourMiB() {
        val bytes = Base64.getDecoder().decode(jpeg)
        assertEquals(Attachment("image/jpeg", jpeg), readImage(bytes.inputStream()))
        val atLimit = bytes.copyOf(4 * 1024 * 1024)
        val expected = Attachment("image/jpeg", Base64.getEncoder().encodeToString(atLimit))
        assertEquals(expected, readImage(atLimit.inputStream()))
        assertThrows(IllegalArgumentException::class.java) { readImage(atLimit.copyOf(atLimit.size + 1).inputStream()) }
    }

    @Test fun readImageRejectsGifAndIncompletePngAndJpegSignatures() {
        val gif = Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7")
        val partialPng = byteArrayOf(0x89.toByte()) + "PNG\r\n\u001a".encodeToByteArray()
        val partialJpeg = Base64.getDecoder().decode(jpeg).copyOf(2)
        for (bytes in listOf(gif, partialPng, partialJpeg)) {
            assertThrows(IllegalArgumentException::class.java) { readImage(bytes.inputStream()) }
        }
    }
}
