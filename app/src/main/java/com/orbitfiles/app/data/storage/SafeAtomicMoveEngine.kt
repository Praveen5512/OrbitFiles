package com.orbitfiles.app.data.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.orbitfiles.app.data.local.db.CustomRuleDao
import com.orbitfiles.app.data.local.db.ExecutionHistoryDao
import com.orbitfiles.app.data.local.db.ExecutionItemEntity
import com.orbitfiles.app.data.local.db.ExecutionRunEntity
import com.orbitfiles.app.data.local.db.SourceFolderDao
import com.orbitfiles.app.domain.engine.ConflictNameResolver
import com.orbitfiles.app.domain.engine.FileClassifier
import com.orbitfiles.app.domain.model.ConflictPolicy
import com.orbitfiles.app.domain.model.ExecutionProgress
import com.orbitfiles.app.domain.model.ExecutionRun
import com.orbitfiles.app.domain.model.MoveItemStatus
import com.orbitfiles.app.domain.model.RouteTier
import com.orbitfiles.app.domain.model.RoutingPlan
import com.orbitfiles.app.domain.model.RunStatus
import com.orbitfiles.app.domain.model.SourceFolderConfig
import com.orbitfiles.app.domain.model.UndoResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID

class SafeAtomicMoveEngine(
    private val context: Context,
    private val historyDao: ExecutionHistoryDao,
    private val customRuleDao: CustomRuleDao,
    private val sourceFolderDao: SourceFolderDao
) {

    suspend fun executePlan(
        source: SourceFolderConfig,
        plan: RoutingPlan,
        conflictPolicy: ConflictPolicy,
        onProgress: (ExecutionProgress) -> Unit
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val moves = plan.plannedMoves
        val runId = historyDao.insertRun(
            ExecutionRunEntity(
                title = "${source.displayName} Tidy Run",
                sourceFolderId = source.id,
                sourceDisplayPath = source.displayPath,
                timestamp = now,
                status = RunStatus.SUCCESS.name,
                conflictPolicy = conflictPolicy.name,
                totalFiles = moves.size,
                movedCount = 0,
                skippedCount = 0,
                failedCount = 0,
                totalBytesMoved = 0L
            )
        )

        var movedCount = 0
        var skippedCount = 0
        var failedCount = 0
        var totalBytesMoved = 0L
        val ruleHitCounts = mutableMapOf<Long, Int>()

        moves.forEachIndexed { index, plannedMove ->
            val file = plannedMove.file
            onProgress(
                ExecutionProgress(
                    currentIndex = index + 1,
                    totalCount = moves.size,
                    currentFileName = file.name,
                    completedCount = movedCount,
                    skippedCount = skippedCount,
                    failedCount = failedCount
                )
            )

            val candidate = plannedMove.winningCandidate
            val destDisplayPath = candidate.destinationDisplayName

            try {
                val srcUri = Uri.parse(file.uriString)
                val srcDoc = StorageUriHelper.fromSingleFileUri(context, srcUri)
                if (srcDoc == null || !srcDoc.exists()) {
                    failedCount++
                    historyDao.insertItem(
                        ExecutionItemEntity(
                            runId = runId,
                            originalUri = file.uriString,
                            originalParentUri = file.parentUriString,
                            originalName = file.name,
                            destinationUri = "",
                            destinationParentUri = candidate.destinationTreeUri,
                            destinationName = file.name,
                            destinationDisplayPath = destDisplayPath,
                            ruleLabel = candidate.label,
                            sizeBytes = file.sizeBytes,
                            sha256Checksum = "",
                            status = MoveItemStatus.FAILED.name,
                            errorMessage = "Source file missing",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    return@forEachIndexed
                }

                // Active write re-check right before move
                val currentModified = srcDoc.lastModified()
                val currentSize = srcDoc.length()
                if (FileClassifier.isProbablyActiveWrite(file.name, currentSize, currentModified)) {
                    skippedCount++
                    historyDao.insertItem(
                        ExecutionItemEntity(
                            runId = runId,
                            originalUri = file.uriString,
                            originalParentUri = file.parentUriString,
                            originalName = file.name,
                            destinationUri = "",
                            destinationParentUri = candidate.destinationTreeUri,
                            destinationName = file.name,
                            destinationDisplayPath = destDisplayPath,
                            ruleLabel = candidate.label,
                            sizeBytes = currentSize,
                            sha256Checksum = "",
                            status = MoveItemStatus.SKIPPED.name,
                            errorMessage = "Skipped: active write detected",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    return@forEachIndexed
                }

                val destDirUri = Uri.parse(candidate.destinationTreeUri)
                val destDirDoc = StorageUriHelper.fromDirectoryUri(context, destDirUri)
                    ?: error("Destination permission revoked or folder unreachable")
                check(destDirDoc.exists() && destDirDoc.isDirectory) { "Destination folder does not exist" }

                val existingChildren = destDirDoc.listFiles()
                val existingNames = existingChildren.mapNotNull { it.name }.toSet()
                val existingMatch = existingChildren.firstOrNull {
                    it.name.equals(file.name, ignoreCase = true)
                }

                if (existingMatch != null && conflictPolicy == ConflictPolicy.SKIP) {
                    skippedCount++
                    historyDao.insertItem(
                        ExecutionItemEntity(
                            runId = runId,
                            originalUri = file.uriString,
                            originalParentUri = file.parentUriString,
                            originalName = file.name,
                            destinationUri = existingMatch.uri.toString(),
                            destinationParentUri = candidate.destinationTreeUri,
                            destinationName = existingMatch.name ?: file.name,
                            destinationDisplayPath = destDisplayPath,
                            ruleLabel = candidate.label,
                            sizeBytes = currentSize,
                            sha256Checksum = "",
                            status = MoveItemStatus.SKIPPED.name,
                            errorMessage = "Skipped: destination file already exists",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    return@forEachIndexed
                }

                val finalName = when (conflictPolicy) {
                    ConflictPolicy.RENAME -> ConflictNameResolver.resolveNonCollidingName(file.name, existingNames)
                    ConflictPolicy.REPLACE -> file.name
                    ConflictPolicy.SKIP -> file.name
                }

                // Atomic move: copy to temp or final name -> verify size & SHA-256 -> replace if needed -> unlink source
                val moveResult = copyVerifyAndFinalize(
                    srcDoc = srcDoc,
                    destDirDoc = destDirDoc,
                    destDirUri = destDirUri,
                    finalName = finalName,
                    existingConflictDoc = if (conflictPolicy == ConflictPolicy.REPLACE) existingMatch else null,
                    expectedSize = currentSize
                )

                check(srcDoc.delete()) {
                    "Verified destination copy, but failed to unlink source file"
                }

                movedCount++
                totalBytesMoved += moveResult.verifiedSize
                if (candidate.tier == RouteTier.CUSTOM_RULE) {
                    val ruleId = candidate.routeId.removePrefix("rule:").toLongOrNull()
                    if (ruleId != null) {
                        ruleHitCounts[ruleId] = (ruleHitCounts[ruleId] ?: 0) + 1
                    }
                }

                historyDao.insertItem(
                    ExecutionItemEntity(
                        runId = runId,
                        originalUri = file.uriString,
                        originalParentUri = file.parentUriString,
                        originalName = file.name,
                        destinationUri = moveResult.destUri.toString(),
                        destinationParentUri = candidate.destinationTreeUri,
                        destinationName = moveResult.actualName,
                        destinationDisplayPath = destDisplayPath,
                        ruleLabel = candidate.label,
                        sizeBytes = moveResult.verifiedSize,
                        sha256Checksum = moveResult.sha256,
                        status = MoveItemStatus.VERIFIED.name,
                        errorMessage = null,
                        timestamp = System.currentTimeMillis()
                    )
                )
            } catch (t: Throwable) {
                failedCount++
                historyDao.insertItem(
                    ExecutionItemEntity(
                        runId = runId,
                        originalUri = file.uriString,
                        originalParentUri = file.parentUriString,
                        originalName = file.name,
                        destinationUri = "",
                        destinationParentUri = candidate.destinationTreeUri,
                        destinationName = file.name,
                        destinationDisplayPath = destDisplayPath,
                        ruleLabel = candidate.label,
                        sizeBytes = file.sizeBytes,
                        sha256Checksum = "",
                        status = MoveItemStatus.FAILED.name,
                        errorMessage = t.message ?: "Unexpected I/O failure",
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }

        val finalStatus = when {
            failedCount == 0 -> RunStatus.SUCCESS
            movedCount > 0 -> RunStatus.PARTIAL
            else -> RunStatus.FAILED
        }

        historyDao.updateRun(
            ExecutionRunEntity(
                id = runId,
                title = "${source.displayName} Tidy Run",
                sourceFolderId = source.id,
                sourceDisplayPath = source.displayPath,
                timestamp = now,
                status = finalStatus.name,
                conflictPolicy = conflictPolicy.name,
                totalFiles = moves.size,
                movedCount = movedCount,
                skippedCount = skippedCount,
                failedCount = failedCount,
                totalBytesMoved = totalBytesMoved
            )
        )

        val finishTime = System.currentTimeMillis()
        ruleHitCounts.forEach { (ruleId, delta) ->
            customRuleDao.incrementRoutedCount(ruleId, delta, finishTime)
        }
        sourceFolderDao.updateLastOrganized(source.id, finishTime)

        onProgress(
            ExecutionProgress(
                currentIndex = moves.size,
                totalCount = moves.size,
                currentFileName = "Completed",
                completedCount = movedCount,
                skippedCount = skippedCount,
                failedCount = failedCount
            )
        )

        runId
    }

    suspend fun undoRun(run: ExecutionRun): UndoResult = withContext(Dispatchers.IO) {
        val verifiedItems = run.items.filter { it.status == MoveItemStatus.VERIFIED }
        if (verifiedItems.isEmpty()) {
            return@withContext UndoResult(
                runId = run.id,
                restoredCount = 0,
                failedCount = 0,
                message = "No reversible moves in this run."
            )
        }

        var restored = 0
        var failed = 0

        for (item in verifiedItems) {
            try {
                val destDoc = StorageUriHelper.fromSingleFileUri(context, Uri.parse(item.destinationUri))
                if (destDoc == null || !destDoc.exists()) {
                    failed++
                    historyDao.updateItemStatus(item.id, MoveItemStatus.FAILED.name, "Destination file no longer exists")
                    continue
                }

                val originalParentUri = Uri.parse(item.originalParentUri)
                val parentDoc = StorageUriHelper.fromDirectoryUri(context, originalParentUri)
                    ?: error("Original parent directory unavailable")
                check(parentDoc.exists() && parentDoc.isDirectory) { "Original parent directory unavailable" }

                val existingNames = runCatching {
                    parentDoc.listFiles().mapNotNull { it.name }.toSet()
                }.getOrDefault(emptySet())
                val restoreName = ConflictNameResolver.resolveNonCollidingName(item.originalName, existingNames)
                val currentSize = destDoc.length()

                copyVerifyAndFinalize(
                    srcDoc = destDoc,
                    destDirDoc = parentDoc,
                    destDirUri = originalParentUri,
                    finalName = restoreName,
                    existingConflictDoc = null,
                    expectedSize = currentSize
                )

                check(destDoc.delete()) { "Restored file to source, but could not remove moved copy" }
                restored++
                historyDao.updateItemStatus(item.id, MoveItemStatus.REVERTED.name, null)
            } catch (t: Throwable) {
                failed++
                historyDao.updateItemStatus(
                    item.id,
                    item.status.name,
                    "Undo failed: ${t.message ?: "I/O error"}"
                )
            }
        }

        if (restored > 0 && failed == 0) {
            historyDao.updateRunStatus(run.id, RunStatus.REVERTED.name)
        }

        val msg = when {
            failed == 0 -> "Restored $restored file(s) to ${run.sourceDisplayPath}"
            restored > 0 -> "Restored $restored file(s); $failed failed"
            else -> "Rollback failed for all $failed file(s)"
        }

        UndoResult(
            runId = run.id,
            restoredCount = restored,
            failedCount = failed,
            message = msg
        )
    }

    private data class VerifiedCopyResult(
        val destUri: Uri,
        val actualName: String,
        val verifiedSize: Long,
        val sha256: String
    )

    private fun copyVerifyAndFinalize(
        srcDoc: DocumentFile,
        destDirDoc: DocumentFile,
        destDirUri: Uri,
        finalName: String,
        existingConflictDoc: DocumentFile?,
        expectedSize: Long
    ): VerifiedCopyResult {
        val tempName = if (existingConflictDoc != null) {
            ".orbit_tmp_${UUID.randomUUID().toString().take(8)}_$finalName"
        } else {
            finalName
        }

        var targetDoc = StorageUriHelper.createFileInDirectory(destDirDoc, destDirUri, tempName)
            ?: error("Could not create destination file $tempName")

        try {
            val sourceHash = copyStreamWithSha256(srcDoc.uri, targetDoc.uri)

            // Verify byte size and destination SHA-256 before any destructive step
            val destSize = targetDoc.length()
            if (expectedSize >= 0L && destSize != expectedSize) {
                error("Size verification mismatch: expected $expectedSize bytes, got $destSize bytes")
            }
            val destHash = computeUriSha256(targetDoc.uri)
            if (destHash != sourceHash) {
                error("Checksum verification mismatch after copy")
            }

            if (existingConflictDoc != null) {
                check(existingConflictDoc.delete()) { "Could not replace existing target file" }
                targetDoc = StorageUriHelper.renameDocument(targetDoc, finalName)
                    ?: error("Verified copy written, but rename to $finalName failed")
            }

            return VerifiedCopyResult(
                destUri = targetDoc.uri,
                actualName = targetDoc.name ?: finalName,
                verifiedSize = destSize,
                sha256 = destHash
            )
        } catch (t: Throwable) {
            runCatching { targetDoc.delete() }
            throw t
        }
    }

    private fun copyStreamWithSha256(srcUri: Uri, destUri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = StorageUriHelper.openInputStream(context, srcUri)
            ?: error("Unable to open source stream")
        val output = StorageUriHelper.openOutputStream(context, destUri)
            ?: run {
                input.close()
                error("Unable to open destination stream")
            }
        input.use { inStream ->
            output.use { outStream ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = inStream.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    outStream.write(buffer, 0, read)
                }
                outStream.flush()
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun computeUriSha256(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = StorageUriHelper.openInputStream(context, uri)
            ?: error("Unable to re-open destination stream for checksum verification")
        input.use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
