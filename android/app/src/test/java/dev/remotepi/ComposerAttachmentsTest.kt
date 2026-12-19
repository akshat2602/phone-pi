package dev.remotepi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposerAttachmentsTest {
    private val session = Session(id = "live", piId = "pi", cwd = "/test", live = true, busy = false, viewId = "branch")

    @Test fun sameViewPickSurvivesAnEpochChangeAndIsConsumedOnce() {
        val request = ComposerAttachmentRequest()
        val launch = session.draftKey(8)
        assertTrue(request.begin("registration", launch, photo = true))
        assertFalse(request.begin("registration", launch, photo = false))
        assertEquals(launch, request.finish("registration", session.draftKey(9), photo = true))
        assertNull(request.finish("registration", session.draftKey(9), photo = true))
    }

    @Test fun legacyEpochAndChangesToAnyViewIdentityDiscardTheResult() {
        val request = ComposerAttachmentRequest()
        val differentSessions = listOf(session.copy(id = "other"), session.copy(piId = "other"), session.copy(viewId = "other"))
        for (changed in differentSessions) {
            assertTrue(request.begin("registration", session.draftKey(8), photo = false))
            assertNull(request.finish("registration", changed.draftKey(8), photo = false))
        }
        val legacy = session.copy(viewId = "")
        assertTrue(request.begin("registration", legacy.draftKey(8), photo = false))
        assertNull(request.finish("registration", legacy.draftKey(9), photo = false))
    }

    @Test fun staleRegistrationsAndOtherPickerRoutesDoNotConsumeThePendingResult() {
        val request = ComposerAttachmentRequest()
        val view = session.draftKey(8)
        assertTrue(request.begin("old", view, photo = true))
        assertTrue(request.begin("registration", view, photo = false))
        assertNull(request.finish("old", view, photo = true))
        assertNull(request.finish("registration", view, photo = true))
        assertEquals(view, request.finish("registration", view, photo = false))
    }

    @Test fun previewSamplesTheLongestSideToAtMost256Pixels() {
        assertEquals(1, attachmentPreviewSampleSize(64, 256))
        assertEquals(2, attachmentPreviewSampleSize(257, 128))
        assertEquals(16, attachmentPreviewSampleSize(4000, 4000))
        assertEquals(32, attachmentPreviewSampleSize(200, 4097))
    }

    @Test fun previewRejectsInvalidAndOversizedDimensionsBeforeDecode() {
        assertThrows(IllegalArgumentException::class.java) { attachmentPreviewSampleSize(0, 256) }
        assertThrows(IllegalArgumentException::class.java) { attachmentPreviewSampleSize(4001, 4000) }
        assertThrows(IllegalArgumentException::class.java) { attachmentPreviewSampleSize(Int.MAX_VALUE, Int.MAX_VALUE) }
    }
}
