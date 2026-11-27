package com.orbitfiles.app.domain.engine

import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.ScannedFile
import com.orbitfiles.app.domain.model.TimestampSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessDetectorEngineTest {

    private fun file(name: String, cat: FileCategory, size: Long = 100L) = ScannedFile(
        uriString = "content://$name",
        parentUriString = "content://root",
        documentId = name,
        relativePath = name,
        name = name,
        extension = FileClassifier.extractExtension(name),
        mimeType = "application/octet-stream",
        category = cat,
        sizeBytes = size,
        createdTimestampMillis = 1000L,
        timestampSource = TimestampSource.LAST_MODIFIED,
        lastModifiedMillis = 1000L
    )

    @Test
    fun `triggers notification once for messy folder and suppresses repeats for unchanged hash`() {
        val files = listOf(
            file("a.pdf", FileCategory.DOCUMENTS_PDF),
            file("b.pdf", FileCategory.DOCUMENTS_PDF),
            file("c.jpg", FileCategory.IMAGES),
            file("d.apk", FileCategory.APKS)
        )

        val first = MessDetectorEngine.analyze(
            sourceFolderId = 1L,
            scannedFiles = files,
            fileThreshold = 4,
            categoryThreshold = 2,
            previousNotifiedStateHash = null
        )
        assertTrue(first.isMessy)
        assertTrue(first.shouldNotify)
        assertEquals(3, first.distinctCategoryCount)

        // Same unchanged folder state -> anti-spam suppresses duplicate notification
        val second = MessDetectorEngine.analyze(
            sourceFolderId = 1L,
            scannedFiles = files,
            fileThreshold = 4,
            categoryThreshold = 2,
            previousNotifiedStateHash = first.stateHash
        )
        assertTrue(second.isMessy)
        assertFalse(second.shouldNotify)

        // New file arrives -> hash changes -> notifies again
        val third = MessDetectorEngine.analyze(
            sourceFolderId = 1L,
            scannedFiles = files + file("e.zip", FileCategory.ARCHIVES),
            fileThreshold = 4,
            categoryThreshold = 2,
            previousNotifiedStateHash = first.stateHash
        )
        assertTrue(third.shouldNotify)
    }

    @Test
    fun `does not flag messy when below category threshold`() {
        val sameCategory = listOf(
            file("1.pdf", FileCategory.DOCUMENTS_PDF),
            file("2.pdf", FileCategory.DOCUMENTS_PDF),
            file("3.pdf", FileCategory.DOCUMENTS_PDF),
            file("4.pdf", FileCategory.DOCUMENTS_PDF)
        )
        val res = MessDetectorEngine.analyze(
            sourceFolderId = 1L,
            scannedFiles = sameCategory,
            fileThreshold = 3,
            categoryThreshold = 2,
            previousNotifiedStateHash = null
        )
        assertFalse(res.isMessy)
        assertFalse(res.shouldNotify)
    }
}
