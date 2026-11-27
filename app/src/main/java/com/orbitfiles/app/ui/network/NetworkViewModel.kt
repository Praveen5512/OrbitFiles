package com.orbitfiles.app.ui.network

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.orbitfiles.app.data.server.FileServerController
import com.orbitfiles.app.data.server.RemoteServerClient
import com.orbitfiles.app.domain.model.DiscoveredServer
import com.orbitfiles.app.domain.model.RemoteFileEntry
import com.orbitfiles.app.domain.model.RemoteShare
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NetworkUiState(
    val discoveredServers: List<DiscoveredServer> = emptyList(),
    val isScanning: Boolean = false,
    val activeServer: DiscoveredServer? = null,
    val shares: List<RemoteShare> = emptyList(),
    val selectedShare: RemoteShare? = null,
    val currentPath: String = "",
    val entries: List<RemoteFileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val statusMessage: String? = null
) {
    val canNavigateUp: Boolean
        get() = activeServer != null
}

class NetworkViewModel(
    private val controller: FileServerController,
    private val remoteClient: RemoteServerClient
) : ViewModel() {

    private val _uiState = MutableStateFlow(NetworkUiState())
    val uiState: StateFlow<NetworkUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            controller.discoveredServers.collect { servers ->
                _uiState.update { it.copy(discoveredServers = servers) }
            }
        }
    }

    fun startDiscovery() {
        _uiState.update { it.copy(isScanning = true) }
        controller.startLanDiscovery()
    }

    fun stopDiscovery() {
        _uiState.update { it.copy(isScanning = false) }
        controller.stopLanDiscovery()
    }

    fun refreshDiscovery() {
        controller.stopLanDiscovery()
        _uiState.update { it.copy(isScanning = true) }
        controller.startLanDiscovery()
    }

    fun openServer(server: DiscoveredServer) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeServer = server,
                    shares = emptyList(),
                    selectedShare = null,
                    currentPath = "",
                    entries = emptyList(),
                    isLoading = true,
                    error = null
                )
            }
            val res = remoteClient.fetchShares(server.url)
            res.fold(
                onSuccess = { shares ->
                    _uiState.update { it.copy(shares = shares, isLoading = false) }
                    if (shares.size == 1) {
                        openDirectory(shares.first(), "")
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = e.message ?: "Could not connect to ${server.serviceName}"
                        )
                    }
                }
            )
        }
    }

    fun openDirectory(share: RemoteShare, path: String) {
        val server = _uiState.value.activeServer ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedShare = share,
                    currentPath = path,
                    isLoading = true,
                    error = null
                )
            }
            val res = remoteClient.browseDirectory(server.url, share.id, path)
            res.fold(
                onSuccess = { entries ->
                    _uiState.update { it.copy(entries = entries, isLoading = false) }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = e.message ?: "Browse failed"
                        )
                    }
                }
            )
        }
    }

    fun showSharesList() {
        _uiState.update {
            it.copy(
                selectedShare = null,
                currentPath = "",
                entries = emptyList(),
                error = null
            )
        }
    }

    fun navigateUp(): Boolean {
        val state = _uiState.value
        val server = state.activeServer ?: return false
        val share = state.selectedShare
        when {
            share == null -> closeServer()
            state.currentPath.isNotEmpty() -> {
                val parent = state.currentPath.substringBeforeLast('/', "")
                openDirectory(share, parent)
            }
            state.shares.size > 1 -> showSharesList()
            else -> {
                // Only one share on this server: go back to discovered servers list
                val _unused = server
                closeServer()
            }
        }
        return true
    }

    fun retryCurrent() {
        val state = _uiState.value
        val server = state.activeServer ?: return
        val share = state.selectedShare
        if (share == null) {
            openServer(server)
        } else {
            openDirectory(share, state.currentPath)
        }
    }

    fun closeServer() {
        _uiState.update {
            it.copy(
                activeServer = null,
                shares = emptyList(),
                selectedShare = null,
                currentPath = "",
                entries = emptyList(),
                isLoading = false,
                error = null
            )
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val controller: FileServerController,
        private val remoteClient: RemoteServerClient
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NetworkViewModel(controller, remoteClient) as T
        }
    }
}
