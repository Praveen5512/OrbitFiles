package com.orbitfiles.app.ui.share

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.orbitfiles.app.data.local.preferences.SettingsRepository
import com.orbitfiles.app.data.server.FileServerController
import com.orbitfiles.app.data.storage.StorageUriHelper
import com.orbitfiles.app.domain.model.FileServerState
import com.orbitfiles.app.domain.model.SharedFolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ShareUiState(
    val serverState: FileServerState = FileServerState(),
    val sharedFolders: List<SharedFolder> = emptyList(),
    val serverName: String = "",
    val serverPort: Int = 8080,
    val statusMessage: String? = null
)

class ShareViewModel(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val controller: FileServerController
) : ViewModel() {

    private val _uiState = MutableStateFlow(ShareUiState())
    val uiState: StateFlow<ShareUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                controller.serverState,
                settingsRepository.sharedFoldersFlow,
                settingsRepository.serverNameFlow,
                settingsRepository.serverPortFlow
            ) { srvState, shares, name, port ->
                ServerSnapshot(srvState, shares, name, port)
            }.collect { snap ->
                _uiState.update { current ->
                    current.copy(
                        serverState = snap.serverState,
                        sharedFolders = snap.sharedFolders,
                        serverName = snap.serverName,
                        serverPort = snap.serverPort
                    )
                }
            }
        }
    }

    private data class ServerSnapshot(
        val serverState: FileServerState,
        val sharedFolders: List<SharedFolder>,
        val serverName: String,
        val serverPort: Int
    )

    fun toggleServer() {
        if (_uiState.value.serverState.isRunning) {
            controller.stopServer()
        } else {
            controller.startServer()
        }
    }

    fun addSharedFolder(uri: Uri) {
        viewModelScope.launch {
            val name = StorageUriHelper.formatDisplayName(context, uri)
            val path = StorageUriHelper.formatDisplayPath(context, uri)
            val folder = SharedFolder(
                id = UUID.randomUUID().toString().take(8),
                name = name,
                uriString = uri.toString(),
                displayPath = path
            )
            settingsRepository.addSharedFolder(folder)
            _uiState.update { it.copy(statusMessage = "Shared \"$name\"") }
        }
    }

    fun removeSharedFolder(shareId: String) {
        viewModelScope.launch {
            settingsRepository.removeSharedFolder(shareId)
        }
    }

    fun updateServerConfig(name: String, port: Int) {
        viewModelScope.launch {
            settingsRepository.setServerName(name)
            settingsRepository.setServerPort(port)
            if (_uiState.value.serverState.isRunning) {
                controller.stopServer()
                controller.startServer()
            }
            _uiState.update { it.copy(statusMessage = "Updated server settings") }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val context: Context,
        private val settingsRepository: SettingsRepository,
        private val controller: FileServerController
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ShareViewModel(context, settingsRepository, controller) as T
        }
    }
}
