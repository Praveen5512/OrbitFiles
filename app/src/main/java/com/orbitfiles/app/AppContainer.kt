package com.orbitfiles.app

import android.content.Context
import com.orbitfiles.app.data.local.db.OrbitFilesDatabase
import com.orbitfiles.app.data.local.preferences.SettingsRepository
import com.orbitfiles.app.data.server.FileServerController
import com.orbitfiles.app.data.server.RemoteServerClient
import com.orbitfiles.app.data.storage.FileManagerRepository
import com.orbitfiles.app.data.storage.SafMetadataScanner
import com.orbitfiles.app.data.storage.SafeAtomicMoveEngine
import com.orbitfiles.app.domain.engine.RoutingEngine
import com.orbitfiles.app.worker.MessMonitorScheduler

class AppContainer(context: Context) {
    val database: OrbitFilesDatabase = OrbitFilesDatabase.build(context)
    val settingsRepository: SettingsRepository = SettingsRepository(context)
    val fileManagerRepository: FileManagerRepository = FileManagerRepository(context)
    val safMetadataScanner: SafMetadataScanner = SafMetadataScanner(context)
    val routingEngine: RoutingEngine = RoutingEngine()
    val safeAtomicMoveEngine: SafeAtomicMoveEngine = SafeAtomicMoveEngine(
        context = context,
        historyDao = database.executionHistoryDao(),
        customRuleDao = database.customRuleDao(),
        sourceFolderDao = database.sourceFolderDao()
    )
    val messMonitorScheduler: MessMonitorScheduler = MessMonitorScheduler(context)
    val fileServerController: FileServerController = FileServerController(context, settingsRepository)
    val remoteServerClient: RemoteServerClient = RemoteServerClient()
}
