package com.orbitfiles.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

class MessMonitorScheduler(private val context: Context) {

    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    fun syncSchedule(enabled: Boolean, intervalHours: Int) {
        if (!enabled) {
            workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<MessDetectorWorker>(
            intervalHours.toLong().coerceAtLeast(1L),
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun triggerImmediateCheck() {
        val request = OneTimeWorkRequestBuilder<MessDetectorWorker>().build()
        workManager.enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun observeStatusLabel(): Flow<String> {
        return workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_PERIODIC_WORK_NAME).map { infos ->
            val active = infos.firstOrNull()
            when (active?.state) {
                WorkInfo.State.RUNNING -> "Running"
                WorkInfo.State.ENQUEUED -> "Scheduled"
                WorkInfo.State.BLOCKED -> "Waiting"
                else -> "Idle"
            }
        }
    }

    companion object {
        private const val UNIQUE_PERIODIC_WORK_NAME = "orbit_mess_detector_periodic"
        private const val UNIQUE_IMMEDIATE_WORK_NAME = "orbit_mess_detector_immediate"
    }
}
