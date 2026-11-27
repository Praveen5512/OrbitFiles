package com.orbitfiles.app.server

import com.orbitfiles.app.domain.engine.PathSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PathSanitizerTest {

    @Test
    fun `rejects directory traversal, null bytes, and control chars`() {
        assertNull(PathSanitizer.sanitizeRelativePath("../secret.txt"))
        assertNull(PathSanitizer.sanitizeRelativePath("movies/../../etc/passwd"))
        assertNull(PathSanitizer.sanitizeRelativePath("..\\..\\windows"))
        assertNull(PathSanitizer.sanitizeRelativePath("file.mp4\u0000.txt"))
        assertNull(PathSanitizer.sanitizeRelativePath("bad\u0007name.mp4"))
    }

    @Test
    fun `normalizes valid paths cleanly`() {
        assertEquals("", PathSanitizer.sanitizeRelativePath(null))
        assertEquals("", PathSanitizer.sanitizeRelativePath("/"))
        assertEquals("Movies/2026/Clip.mp4", PathSanitizer.sanitizeRelativePath("/Movies\\2026//Clip.mp4/"))
    }
}
