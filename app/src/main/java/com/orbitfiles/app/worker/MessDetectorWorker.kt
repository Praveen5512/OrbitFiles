package com.orbitfiles.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.orbitfiles.app.OrbitFilesApplication
import com.orbitfiles.app.data.local.db.DbMappers.toDomain
import com.orbitfiles.app.domain.engine.MessDetectorEngine

class MessDetectorWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? OrbitFilesApplication ?: return Result.failure()
        val container = app.container
        val settings = container.settingsRepository.getCurrent()
        val sources = container.database.sourceFolderDao().getAll().map { it.toDomain() }
        val customRules = container.database.customRuleDao().getAll().map { it.toDomain() }

        for (source in sources) {
            runCatching {
                val mappings = container.database.autoGroupMappingDao().getForSource(source.id)
                    .mapNotNull { it.toDomain() }
                val activeDestUris = buildSet {
                    mappings.mapNotNullTo(this) { it.destinationTreeUri?.takeIf(String::isNotBlank) }
                    customRules
                        .filter { it.enabled && (it.sourceFolderId == null || it.sourceFolderId == source.id) }
                        .mapNotNullTo(this) { it.destinationTreeUri?.takeIf(String::isNotBlank) }
                }

                val scanned = container.safMetadataScanner.scanSourceFolder(source, activeDestUris)
                val analysis = MessDetectorEngine.analyze(
                    sourceFolderId = source.id,
                    scannedFiles = scanned,
                    fileThreshold = settings.messFileThreshold,
                    categoryThreshold = settings.messCategoryThreshold,
                    previousNotifiedStateHash = source.lastNotifiedStateHash
                )

                container.database.sourceFolderDao().updateMessAnalysis(
                    id = source.id,
                    analyzedMillis = System.currentTimeMillis(),
                    stateHash = analysis.stateHash,
                    fileCount = analysis.totalUnorganizedFiles,
                    categoryCount = analysis.distinctCategoryCount,
                    totalBytes = analysis.totalBytes
                )

                // Human-in-the-loop: ONLY notify when messy and state hash changed; NEVER move files here.
                if (analysis.shouldNotify) {
                    NotificationHelper.postMessNotification(applicationContext, source, analysis)
                    container.database.sourceFolderDao().updateLastNotifiedHash(source.id, analysis.stateHash)
                }
            }
        }

        return Result.success()
    }
}
