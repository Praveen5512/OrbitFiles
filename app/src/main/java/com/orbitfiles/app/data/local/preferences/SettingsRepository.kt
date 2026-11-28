package com.orbitfiles.app.data.local.preferences

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.orbitfiles.app.domain.model.AppSettings
import com.orbitfiles.app.domain.model.AutoGroupType
import com.orbitfiles.app.domain.model.ConflictPolicy
import com.orbitfiles.app.domain.model.ServerMode
import com.orbitfiles.app.domain.model.SharedFolder
import com.orbitfiles.app.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.orbitSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "orbit_settings"
)

class SettingsRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val CONFLICT_POLICY = stringPreferencesKey("conflict_policy")
        val PROMPT_CUSTOM_VS_AUTO = booleanPreferencesKey("prompt_custom_vs_auto")
        val MESS_FILE_THRESHOLD = intPreferencesKey("mess_file_threshold")
        val MESS_CATEGORY_THRESHOLD = intPreferencesKey("mess_category_threshold")
        val MESS_INTERVAL_HOURS = intPreferencesKey("mess_interval_hours")
        val MESS_MONITORING_ENABLED = booleanPreferencesKey("mess_monitoring_enabled")
        val DISABLED_AUTO_GROUPS = stringSetPreferencesKey("disabled_auto_groups")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHARED_FOLDERS_JSON = stringPreferencesKey("shared_folders_json")
        val SERVER_PORT = intPreferencesKey("server_port")
        val SERVER_NAME = stringPreferencesKey("server_name")
        val TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        val SERVER_MODE = stringPreferencesKey("server_mode")
        val MAX_SERVER_PROFILES = intPreferencesKey("max_server_profiles")
    }

    private val defaultServerName: String by lazy {
        val cleanModel = Build.MODEL.orEmpty()
            .replace(Regex("[^A-Za-z0-9_-]"), "")
            .take(18)
            .ifBlank { "Device" }
        "OrbitFiles-$cleanModel"
    }

    val settingsFlow: Flow<AppSettings> = context.orbitSettingsDataStore.data.map { prefs ->
        val policyName = prefs[Keys.CONFLICT_POLICY] ?: ConflictPolicy.RENAME.name
        val policy = runCatching { ConflictPolicy.valueOf(policyName) }.getOrDefault(ConflictPolicy.RENAME)
        val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val themeMode = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.SYSTEM)
        val serverModeName = prefs[Keys.SERVER_MODE] ?: ServerMode.FILE_SERVER.name
        val serverMode = runCatching { ServerMode.valueOf(serverModeName) }.getOrDefault(ServerMode.FILE_SERVER)
        val maxServerProfiles = (prefs[Keys.MAX_SERVER_PROFILES] ?: 4).coerceIn(1, 10)
        val disabledNames = prefs[Keys.DISABLED_AUTO_GROUPS].orEmpty()
        val enabledGroups = AutoGroupType.entries
            .filter { it.name !in disabledNames }
            .toSet()

        AppSettings(
            conflictPolicy = policy,
            promptOnCustomVsAutoConflict = prefs[Keys.PROMPT_CUSTOM_VS_AUTO] ?: false,
            messFileThreshold = (prefs[Keys.MESS_FILE_THRESHOLD] ?: 10).coerceAtLeast(1),
            messCategoryThreshold = (prefs[Keys.MESS_CATEGORY_THRESHOLD] ?: 2).coerceAtLeast(1),
            messCheckIntervalHours = (prefs[Keys.MESS_INTERVAL_HOURS] ?: 6).coerceIn(1, 24),
            messMonitoringEnabled = prefs[Keys.MESS_MONITORING_ENABLED] ?: true,
            enabledAutoGroups = enabledGroups,
            themeMode = themeMode,
            serverMode = serverMode,
            maxServerProfiles = maxServerProfiles
        )
    }

    val sharedFoldersFlow: Flow<List<SharedFolder>> = context.orbitSettingsDataStore.data.map { prefs ->
        val raw = prefs[Keys.SHARED_FOLDERS_JSON].orEmpty()
        if (raw.isBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<SharedFolder>>(raw) }.getOrDefault(emptyList())
        }
    }

    val serverPortFlow: Flow<Int> = context.orbitSettingsDataStore.data.map { prefs ->
        (prefs[Keys.SERVER_PORT] ?: 8080).coerceIn(1024, 65535)
    }

    val serverNameFlow: Flow<String> = context.orbitSettingsDataStore.data.map { prefs ->
        prefs[Keys.SERVER_NAME]?.takeIf { it.isNotBlank() } ?: defaultServerName
    }

    val tmdbApiKeyFlow: Flow<String> = context.orbitSettingsDataStore.data.map { prefs ->
        prefs[Keys.TMDB_API_KEY]?.trim().orEmpty()
    }

    val serverModeFlow: Flow<ServerMode> = context.orbitSettingsDataStore.data.map { prefs ->
        val raw = prefs[Keys.SERVER_MODE] ?: ServerMode.FILE_SERVER.name
        runCatching { ServerMode.valueOf(raw) }.getOrDefault(ServerMode.FILE_SERVER)
    }

    val maxServerProfilesFlow: Flow<Int> = context.orbitSettingsDataStore.data.map { prefs ->
        (prefs[Keys.MAX_SERVER_PROFILES] ?: 4).coerceIn(1, 10)
    }

    suspend fun getCurrent(): AppSettings = settingsFlow.first()

    suspend fun setConflictPolicy(policy: ConflictPolicy) {
        context.orbitSettingsDataStore.edit { it[Keys.CONFLICT_POLICY] = policy.name }
    }

    suspend fun setPromptOnCustomVsAutoConflict(enabled: Boolean) {
        context.orbitSettingsDataStore.edit { it[Keys.PROMPT_CUSTOM_VS_AUTO] = enabled }
    }

    suspend fun setMessThresholds(fileThreshold: Int, categoryThreshold: Int) {
        context.orbitSettingsDataStore.edit {
            it[Keys.MESS_FILE_THRESHOLD] = fileThreshold.coerceAtLeast(1)
            it[Keys.MESS_CATEGORY_THRESHOLD] = categoryThreshold.coerceAtLeast(1)
        }
    }

    suspend fun setMessMonitoring(enabled: Boolean, intervalHours: Int) {
        context.orbitSettingsDataStore.edit {
            it[Keys.MESS_MONITORING_ENABLED] = enabled
            it[Keys.MESS_INTERVAL_HOURS] = intervalHours.coerceIn(1, 24)
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.orbitSettingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAutoGroupEnabled(groupType: AutoGroupType, enabled: Boolean) {
        context.orbitSettingsDataStore.edit { prefs ->
            val currentDisabled = prefs[Keys.DISABLED_AUTO_GROUPS]?.toMutableSet() ?: mutableSetOf()
            if (enabled) {
                currentDisabled.remove(groupType.name)
            } else {
                currentDisabled.add(groupType.name)
            }
            prefs[Keys.DISABLED_AUTO_GROUPS] = currentDisabled
        }
    }

    suspend fun addSharedFolder(folder: SharedFolder) {
        context.orbitSettingsDataStore.edit { prefs ->
            val raw = prefs[Keys.SHARED_FOLDERS_JSON].orEmpty()
            val current = if (raw.isBlank()) emptyList() else {
                runCatching { json.decodeFromString<List<SharedFolder>>(raw) }.getOrDefault(emptyList())
            }
            val updated = current.filterNot { it.uriString == folder.uriString } + folder
            prefs[Keys.SHARED_FOLDERS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun removeSharedFolder(shareId: String) {
        context.orbitSettingsDataStore.edit { prefs ->
            val raw = prefs[Keys.SHARED_FOLDERS_JSON].orEmpty()
            val current = if (raw.isBlank()) emptyList() else {
                runCatching { json.decodeFromString<List<SharedFolder>>(raw) }.getOrDefault(emptyList())
            }
            val updated = current.filterNot { it.id == shareId }
            prefs[Keys.SHARED_FOLDERS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun setServerPort(port: Int) {
        context.orbitSettingsDataStore.edit {
            it[Keys.SERVER_PORT] = port.coerceIn(1024, 65535)
        }
    }

    suspend fun setServerName(name: String) {
        val sanitized = name.trim()
            .replace(Regex("[^A-Za-z0-9 _-]"), "")
            .take(32)
            .ifBlank { defaultServerName }
        context.orbitSettingsDataStore.edit { it[Keys.SERVER_NAME] = sanitized }
    }

    suspend fun setTmdbApiKey(apiKey: String) {
        context.orbitSettingsDataStore.edit {
            val cleaned = apiKey.trim()
            if (cleaned.isEmpty()) {
                it.remove(Keys.TMDB_API_KEY)
            } else {
                it[Keys.TMDB_API_KEY] = cleaned
            }
        }
    }

    suspend fun setServerMode(mode: ServerMode) {
        context.orbitSettingsDataStore.edit {
            it[Keys.SERVER_MODE] = mode.name
        }
    }

    suspend fun setMaxServerProfiles(limit: Int) {
        context.orbitSettingsDataStore.edit {
            it[Keys.MAX_SERVER_PROFILES] = limit.coerceIn(1, 10)
        }
    }
}
