package dev.remotepi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectsTest {
    @Test fun pcPathIsAbsoluteLinuxPath() {
        assertTrue(isAbsolutePcPath("/"))
        assertTrue(isAbsolutePcPath("/work/My project "))
        assertFalse(isAbsolutePcPath(""))
        assertFalse(isAbsolutePcPath("work/project"))
        assertFalse(isAbsolutePcPath("~/project"))
        assertFalse(isAbsolutePcPath("C:\\project"))
        assertFalse(isAbsolutePcPath(" /work/project"))
        assertFalse(isAbsolutePcPath("/work/\u0000"))
    }
}
