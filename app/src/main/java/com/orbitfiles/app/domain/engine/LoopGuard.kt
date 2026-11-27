package com.orbitfiles.app.domain.engine

object LoopGuard {

    /**
     * Prevents infinite recursion on circular symlinks and forbids scanning inside
     * any folder that is configured as an active destination for the current source tree.
     */
    fun shouldSkipDirectory(
        candidateUri: String,
        candidateIdentifier: String?,
        activeDestinationUris: Set<String>,
        visitedIdentifiers: MutableSet<String>
    ): Boolean {
        val normalizedUri = normalizeUri(candidateUri)
        if (activeDestinationUris.any { normalizeUri(it) == normalizedUri }) {
            return true
        }
        val key = candidateIdentifier?.takeIf { it.isNotBlank() } ?: normalizedUri
        return !visitedIdentifiers.add(key)
    }

    fun normalizeUri(uri: String): String = uri.trim().trimEnd('/')
}
