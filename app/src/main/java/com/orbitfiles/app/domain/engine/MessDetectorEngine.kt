package com.orbitfiles.app.domain.engine

import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.MessAnalysisResult
import com.orbitfiles.app.domain.model.ScannedFile
import java.security.MessageDigest

object MessDetectorEngine {

    fun analyze(
        sourceFolderId: Long,
        scannedFiles: List<ScannedFile>,
        fileThreshold: Int,
        categoryThreshold: Int,
        previousNotifiedStateHash: String?
    ): MessAnalysisResult {
        val eligibleFiles = scannedFiles.filterNot { it.isProbablyBeingWritten }
        val categoryCounts = mutableMapOf<FileCategory, Int>()
        for (file in eligibleFiles) {
            categoryCounts[file.category] = (categoryCounts[file.category] ?: 0) + 1
        }

        val totalFiles = eligibleFiles.size
        val totalBytes = eligibleFiles.sumOf { it.sizeBytes }
        val distinctCategories = categoryCounts.keys.size
        val stateHash = computeStateHash(eligibleFiles)

        val isMessy = totalFiles >= fileThreshold && distinctCategories >= categoryThreshold
        val shouldNotify = isMessy && stateHash != previousNotifiedStateHash

        return MessAnalysisResult(
            sourceFolderId = sourceFolderId,
            totalUnorganizedFiles = totalFiles,
            totalBytes = totalBytes,
            distinctCategoryCount = distinctCategories,
            categoryCounts = categoryCounts,
            stateHash = stateHash,
            isMessy = isMessy,
            shouldNotify = shouldNotify
        )
    }

    fun computeStateHash(files: List<ScannedFile>): String {
        if (files.isEmpty()) return "empty"
        val digest = MessageDigest.getInstance("SHA-256")
        val sorted = files.sortedBy { it.relativePath.ifBlank { it.name } }
        for (file in sorted) {
            val line = "${file.relativePath}|${file.sizeBytes}|${file.lastModifiedMillis}\n"
            digest.update(line.toByteArray(Charsets.UTF_8))
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
