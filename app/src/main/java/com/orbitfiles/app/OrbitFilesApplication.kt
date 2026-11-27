package com.orbitfiles.app

import android.app.Application
import com.orbitfiles.app.worker.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OrbitFilesApplication : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationHelper.ensureChannels(this)
        appScope.launch {
            container.messMonitorScheduler.syncSchedule(
                enabled = false,
                intervalHours = 6
            )
        }
    }
}
