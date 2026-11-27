package com.orbitfiles.app.domain.engine

object ConflictNameResolver {

    private val compoundExtensions = listOf(".tar.gz", ".tar.bz2", ".tar.xz")

    fun resolveNonCollidingName(
        desiredName: String,
        existingNames: Set<String>,
        ignoreCase: Boolean = true
    ): String {
        val lookup = if (ignoreCase) existingNames.map { it.lowercase() }.toSet() else existingNames
        val targetCheck = if (ignoreCase) desiredName.lowercase() else desiredName
        if (targetCheck !in lookup) return desiredName

        val (baseName, extensionWithDot) = splitBaseAndExtension(desiredName)
        var counter = 1
        while (true) {
            val candidate = "$baseName ($counter)$extensionWithDot"
            val candidateKey = if (ignoreCase) candidate.lowercase() else candidate
            if (candidateKey !in lookup) {
                return candidate
            }
            counter++
        }
    }

    fun splitBaseAndExtension(fileName: String): Pair<String, String> {
        val lower = fileName.lowercase()
        for (compound in compoundExtensions) {
            if (lower.endsWith(compound) && fileName.length > compound.length) {
                val splitIdx = fileName.length - compound.length
                return fileName.substring(0, splitIdx) to fileName.substring(splitIdx)
            }
        }
        val dotIndex = fileName.lastIndexOf('.')
        return if (dotIndex > 0 && dotIndex < fileName.length - 1) {
            fileName.substring(0, dotIndex) to fileName.substring(dotIndex)
        } else {
            fileName to ""
        }
    }
}
