package com.orbitfiles.app.domain.engine

import com.orbitfiles.app.domain.model.AutoGroupType
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.ScannedFile
import com.orbitfiles.app.domain.model.TimestampSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileClassifierTest {

    @Test
    fun `extracts compound and simple extensions accurately`() {
        assertEquals("tar.gz", FileClassifier.extractExtension("dataset_backup.tar.gz"))
        assertEquals("pdf", FileClassifier.extractExtension("Invoice_Q3.PDF"))
        assertEquals("", FileClassifier.extractExtension("README"))
        assertEquals("", FileClassifier.extractExtension(".hidden"))
    }

    @Test
    fun `classifies categories by extension and mime type`() {
        assertEquals(FileCategory.DOCUMENTS_PDF, FileClassifier.classifyCategory("Invoice.pdf"))
        assertEquals(FileCategory.IMAGES, FileClassifier.classifyCategory("IMG_001.heic"))
        assertEquals(FileCategory.VIDEOS, FileClassifier.classifyCategory("clip.mkv"))
        assertEquals(FileCategory.AUDIO, FileClassifier.classifyCategory("meeting.m4a"))
        assertEquals(FileCategory.ARCHIVES, FileClassifier.classifyCategory("backup.tar.gz"))
        assertEquals(FileCategory.APKS, FileClassifier.classifyCategory("Slack_v12.4.apk"))
        assertEquals(FileCategory.IMAGES, FileClassifier.classifyCategory("blob", "image/webp"))
    }

    @Test
    fun `detects active downloads and recent writes`() {
        val now = 1_000_000L
        assertTrue(FileClassifier.isProbablyActiveWrite("movie.mp4.crdownload", 1024L, now - 60_000L, now))
        assertTrue(FileClassifier.isProbablyActiveWrite("installer.part", 5000L, now - 60_000L, now))
        assertTrue(FileClassifier.isProbablyActiveWrite("report.pdf", 2048L, now - 2_000L, now))
        assertTrue(FileClassifier.isProbablyActiveWrite("empty.bin", 0L, now - 30_000L, now))
        assertFalse(FileClassifier.isProbablyActiveWrite("report.pdf", 2048L, now - 20_000L, now))
    }

    @Test
    fun `matches both category group and large files group when over 100MB`() {
        val bigArchive = ScannedFile(
            uriString = "content://doc/1",
            parentUriString = "content://tree/1",
            documentId = "1",
            relativePath = "backup.zip",
            name = "backup.zip",
            extension = "zip",
            mimeType = "application/zip",
            category = FileCategory.ARCHIVES,
            sizeBytes = 250L * 1024L * 1024L,
            createdTimestampMillis = 1000L,
            timestampSource = TimestampSource.LAST_MODIFIED,
            lastModifiedMillis = 1000L
        )
        val groups = FileClassifier.matchingAutoGroups(bigArchive)
        assertTrue(AutoGroupType.ARCHIVES in groups)
        assertTrue(AutoGroupType.LARGE_FILES in groups)
    }
}
