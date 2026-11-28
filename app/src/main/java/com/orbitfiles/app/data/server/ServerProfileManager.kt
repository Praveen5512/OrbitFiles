package com.orbitfiles.app.data.server

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class VideoProgressEntry(
    val fileId: String,
    val itemId: String = fileId,
    val shareId: String = "",
    val relativePath: String = "",
    val title: String = "",
    val episodeTitle: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class MusicPlaylistEntry(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList()
)

@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val isGuest: Boolean = false,
    val color: String = "#0284c7",
    val emoji: String = "🎬",
    val createdAt: Long = System.currentTimeMillis(),
    val videoProgress: Map<String, VideoProgressEntry> = emptyMap(),
    val videoMyList: List<String> = emptyList(),
    val musicLikes: List<String> = emptyList(),
    val musicRecent: List<String> = emptyList(),
    val musicPlaylists: List<MusicPlaylistEntry> = emptyList(),
    val musicEqPreset: String = "Flat",
    val musicEqBands: List<Int> = listOf(0, 0, 0, 0, 0),
    val musicLastTrackId: String? = null,
    val musicLastPosSec: Double = 0.0
)

@Serializable
data class ProfilesResponseDto(
    val maxProfiles: Int,
    val profiles: List<ServerProfile>
)

@Serializable
data class CreateProfileRequestDto(
    val name: String,
    val color: String = "#0284c7",
    val emoji: String = "🎬"
)

@Serializable
data class UpdateProfileStateRequestDto(
    val profileId: String,
    val upsertVideoProgress: VideoProgressEntry? = null,
    val removeVideoProgressKey: String? = null,
    val videoMyList: List<String>? = null,
    val musicLikes: List<String>? = null,
    val musicRecent: List<String>? = null,
    val musicPlaylists: List<MusicPlaylistEntry>? = null,
    val musicEqPreset: String? = null,
    val musicEqBands: List<Int>? = null,
    val musicLastTrackId: String? = null,
    val musicLastPosSec: Double? = null
)

@Serializable
private data class ProfileStoreSnapshot(
    val profiles: List<ServerProfile> = emptyList()
)

sealed class CreateProfileResult {
    data class Created(val profile: ServerProfile) : CreateProfileResult()
    data class LimitReached(val maxProfiles: Int) : CreateProfileResult()
    data class Invalid(val reason: String) : CreateProfileResult()
}

interface ServerProfileProvider {
    fun listProfiles(): ProfilesResponseDto
    fun createProfile(request: CreateProfileRequestDto): CreateProfileResult
    fun deleteProfile(profileId: String): Boolean
    fun updateProfileState(request: UpdateProfileStateRequestDto): ServerProfile?
}

/**
 * Lightweight, server-side profile & cross-device playback cache persisted cleanly as JSON.
 * Always keeps the default `guest` profile available and enforces `maxProfilesProvider`.
 */
class FileServerProfileStore(
    private val storageFile: File,
    private val maxProfilesProvider: () -> Int = { 4 }
) : ServerProfileProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private val profiles = mutableListOf<ServerProfile>()

    init {
        synchronized(lock) {
            loadFromDiskLocked()
            if (ensureGuestLocked()) {
                persistLocked()
            }
        }
    }

    override fun listProfiles(): ProfilesResponseDto = synchronized(lock) {
        ensureGuestLocked()
        val limit = maxProfilesProvider().coerceIn(1, 10)
        ProfilesResponseDto(
            maxProfiles = limit,
            profiles = profiles.toList()
        )
    }

    override fun createProfile(request: CreateProfileRequestDto): CreateProfileResult = synchronized(lock) {
        ensureGuestLocked()
        val cleanedName = request.name.trim().replace(Regex("\\s+"), " ").take(24)
        if (cleanedName.isEmpty()) {
            return CreateProfileResult.Invalid("Profile name cannot be empty")
        }
        val limit = maxProfilesProvider().coerceIn(1, 10)
        if (profiles.size >= limit) {
            return CreateProfileResult.LimitReached(limit)
        }
        if (profiles.any { it.name.equals(cleanedName, ignoreCase = true) }) {
            return CreateProfileResult.Invalid("A profile named \"$cleanedName\" already exists")
        }

        val slug = cleanedName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(16)
            .ifBlank { "user" }
        val id = "$slug-${UUID.randomUUID().toString().take(6)}"
        val safeColor = request.color.trim().takeIf { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) } ?: "#0284c7"
        val safeEmoji = request.emoji.trim().take(4).ifBlank { "🎬" }

        val created = ServerProfile(
            id = id,
            name = cleanedName,
            isGuest = false,
            color = safeColor,
            emoji = safeEmoji,
            createdAt = System.currentTimeMillis()
        )
        profiles.add(created)
        persistLocked()
        CreateProfileResult.Created(created)
    }

    override fun deleteProfile(profileId: String): Boolean = synchronized(lock) {
        val target = profiles.firstOrNull { it.id == profileId } ?: return false
        if (target.isGuest || target.id == GUEST_ID) return false
        val removed = profiles.remove(target)
        if (removed) persistLocked()
        removed
    }

    override fun updateProfileState(request: UpdateProfileStateRequestDto): ServerProfile? = synchronized(lock) {
        ensureGuestLocked()
        val idx = profiles.indexOfFirst { it.id == request.profileId }
        if (idx < 0) return null

        var updated = profiles[idx]

        if (request.upsertVideoProgress != null || !request.removeVideoProgressKey.isNullOrBlank()) {
            val map = updated.videoProgress.toMutableMap()
            request.removeVideoProgressKey?.takeIf { it.isNotBlank() }?.let { map.remove(it) }
            request.upsertVideoProgress?.let { entry ->
                val key = entry.fileId.ifBlank { entry.itemId }
                if (key.isNotBlank()) {
                    map[key] = entry.copy(
                        fileId = key,
                        updatedAt = if (entry.updatedAt > 0L) entry.updatedAt else System.currentTimeMillis()
                    )
                }
            }
            val pruned = map.entries
                .sortedByDescending { it.value.updatedAt }
                .take(MAX_PROGRESS_ENTRIES)
                .associate { it.key to it.value }
            updated = updated.copy(videoProgress = pruned)
        }

        request.videoMyList?.let { list ->
            updated = updated.copy(videoMyList = list.distinct().take(MAX_LIST_ENTRIES))
        }
        request.musicLikes?.let { likes ->
            updated = updated.copy(musicLikes = likes.distinct().take(MAX_LIST_ENTRIES))
        }
        request.musicRecent?.let { recent ->
            updated = updated.copy(musicRecent = recent.distinct().take(40))
        }
        request.musicPlaylists?.let { pls ->
            updated = updated.copy(
                musicPlaylists = pls.take(30).map { pl ->
                    pl.copy(
                        name = pl.name.trim().take(40).ifBlank { "Playlist" },
                        trackIds = pl.trackIds.distinct().take(500)
                    )
                }
            )
        }
        request.musicEqPreset?.let { preset ->
            updated = updated.copy(musicEqPreset = preset.take(32).ifBlank { "Flat" })
        }
        request.musicEqBands?.let { bands ->
            if (bands.size == 5) {
                updated = updated.copy(musicEqBands = bands.map { it.coerceIn(-12, 12) })
            }
        }
        if (request.musicLastTrackId != null) {
            updated = updated.copy(musicLastTrackId = request.musicLastTrackId)
        }
        if (request.musicLastPosSec != null) {
            updated = updated.copy(musicLastPosSec = request.musicLastPosSec.coerceAtLeast(0.0))
        }

        profiles[idx] = updated
        persistLocked()
        updated
    }

    private fun ensureGuestLocked(): Boolean {
        val guestIdx = profiles.indexOfFirst { it.id == GUEST_ID || it.isGuest }
        if (guestIdx == 0 && profiles[0].id == GUEST_ID && profiles[0].isGuest) {
            return false
        }
        val guest = if (guestIdx >= 0) {
            profiles.removeAt(guestIdx).copy(id = GUEST_ID, isGuest = true)
        } else {
            ServerProfile(
                id = GUEST_ID,
                name = "Guest",
                isGuest = true,
                color = "#475569",
                emoji = "👤",
                createdAt = 0L
            )
        }
        profiles.add(0, guest)
        return true
    }

    private fun loadFromDiskLocked() {
        profiles.clear()
        if (!storageFile.exists()) return
        val raw = runCatching { storageFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
        if (raw.isBlank()) return
        val decoded = runCatching { json.decodeFromString<ProfileStoreSnapshot>(raw) }.getOrNull() ?: return
        profiles.addAll(decoded.profiles)
    }

    private fun persistLocked() {
        runCatching {
            storageFile.parentFile?.mkdirs()
            val payload = json.encodeToString(ProfileStoreSnapshot(profiles = profiles.toList()))
            val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(storageFile)) {
                storageFile.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val GUEST_ID = "guest"
        private const val MAX_PROGRESS_ENTRIES = 60
        private const val MAX_LIST_ENTRIES = 250
    }
}
