package com.orbitfiles.app.domain.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopGuardTest {

    @Test
    fun `skips active destination directories and circular symlinks`() {
        val destinations = setOf("content://com.android.externalstorage/tree/primary%3ADownloads%2FPDFs")
        val visited = mutableSetOf("primary:Downloads")

        // Active destination for the same source tree must be skipped
        assertTrue(
            LoopGuard.shouldSkipDirectory(
                candidateUri = "content://com.android.externalstorage/tree/primary%3ADownloads%2FPDFs/",
                candidateIdentifier = "primary:Downloads/PDFs",
                activeDestinationUris = destinations,
                visitedIdentifiers = visited
            )
        )

        // New normal subdirectory is allowed once
        assertFalse(
            LoopGuard.shouldSkipDirectory(
                candidateUri = "content://com.android.externalstorage/tree/primary%3ADownloads%2FTemp",
                candidateIdentifier = "primary:Downloads/Temp",
                activeDestinationUris = destinations,
                visitedIdentifiers = visited
            )
        )

        // Visiting the same documentId again (symlink loop) must be skipped
        assertTrue(
            LoopGuard.shouldSkipDirectory(
                candidateUri = "content://com.android.externalstorage/tree/primary%3ADownloads%2FSymlinkToTemp",
                candidateIdentifier = "primary:Downloads/Temp",
                activeDestinationUris = destinations,
                visitedIdentifiers = visited
            )
        )
    }
}
