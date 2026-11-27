package com.orbitfiles.app.domain.engine

import com.orbitfiles.app.domain.model.AutoGroupMapping
import com.orbitfiles.app.domain.model.AutoGroupType
import com.orbitfiles.app.domain.model.CustomRule
import com.orbitfiles.app.domain.model.DetectedCustomRuleSummary
import com.orbitfiles.app.domain.model.DetectedGroupSummary
import com.orbitfiles.app.domain.model.PlannedMove
import com.orbitfiles.app.domain.model.RouteCandidate
import com.orbitfiles.app.domain.model.RouteTier
import com.orbitfiles.app.domain.model.RoutingCollision
import com.orbitfiles.app.domain.model.RoutingPlan
import com.orbitfiles.app.domain.model.ScannedFile
import java.time.ZoneId

data class CollisionResolutions(
    val perFileWinningRouteId: Map<String, String> = emptyMap(),
    val signatureWinningRouteId: Map<String, String> = emptyMap()
)

class RoutingEngine {

    fun buildPlan(
        sourceFolderId: Long,
        scannedFiles: List<ScannedFile>,
        customRules: List<CustomRule>,
        autoGroupMappings: Map<AutoGroupType, AutoGroupMapping>,
        enabledAutoGroups: Set<AutoGroupType>,
        selectedAutoGroups: Set<AutoGroupType>,
        selectedCustomRuleIds: Set<Long>,
        promptOnCustomVsAutoConflict: Boolean,
        resolutions: CollisionResolutions = CollisionResolutions(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): RoutingPlan {
        val skippedActiveWrites = mutableListOf<ScannedFile>()
        val plannedMoves = mutableListOf<PlannedMove>()
        val collisions = mutableListOf<RoutingCollision>()
        val unmappedFiles = mutableListOf<ScannedFile>()

        val filesByGroup = AutoGroupType.entries.associateWith { mutableListOf<ScannedFile>() }
        val filesByRule = customRules.associate { it.id to mutableListOf<ScannedFile>() }

        val applicableCustomRules = customRules
            .filter { it.enabled && (it.sourceFolderId == null || it.sourceFolderId == sourceFolderId) }
            .sortedBy { it.priority }

        for (file in scannedFiles) {
            if (file.isProbablyBeingWritten) {
                skippedActiveWrites += file
                continue
            }

            val matchedCustomRules = applicableCustomRules.filter { RuleEvaluator.matches(it, file, zoneId) }
            matchedCustomRules.forEach { rule ->
                filesByRule[rule.id]?.add(file)
            }

            val matchedGroups = FileClassifier.matchingAutoGroups(file, enabledAutoGroups)
            matchedGroups.forEach { group ->
                filesByGroup[group]?.add(file)
            }

            // Build Tier 1 active candidates (selected + mapped to a destination)
            val tier1Candidates = matchedCustomRules
                .filter { it.id in selectedCustomRuleIds && !it.destinationTreeUri.isNullOrBlank() }
                .map { rule ->
                    RouteCandidate(
                        tier = RouteTier.CUSTOM_RULE,
                        routeId = "rule:${rule.id}",
                        label = rule.name,
                        destinationTreeUri = rule.destinationTreeUri!!,
                        destinationDisplayName = rule.destinationDisplayName ?: rule.destinationTreeUri
                    )
                }

            // Build Tier 2 active candidates (enabled + selected + mapped to a destination)
            val tier2Candidates = matchedGroups
                .filter { it in selectedAutoGroups }
                .mapNotNull { groupType ->
                    val mapping = autoGroupMappings[groupType]
                    if (mapping != null && mapping.enabled && !mapping.destinationTreeUri.isNullOrBlank()) {
                        RouteCandidate(
                            tier = RouteTier.AUTO_GROUP,
                            routeId = "group:${groupType.name}",
                            label = groupType.displayName,
                            destinationTreeUri = mapping.destinationTreeUri,
                            destinationDisplayName = mapping.destinationDisplayName ?: mapping.destinationTreeUri
                        )
                    } else {
                        null
                    }
                }

            val effectiveCandidates = selectEffectiveCandidates(
                tier1 = tier1Candidates,
                tier2 = tier2Candidates,
                promptOnCustomVsAutoConflict = promptOnCustomVsAutoConflict
            )

            if (effectiveCandidates.isEmpty()) {
                unmappedFiles += file
                continue
            }

            // Deduplicate by normalized destination URI: pointing to the same destination is NOT a collision.
            val distinctByDestination = effectiveCandidates
                .distinctBy { LoopGuard.normalizeUri(it.destinationTreeUri) }

            if (distinctByDestination.size == 1) {
                val winner = distinctByDestination.first()
                plannedMoves += PlannedMove(
                    file = file,
                    winningCandidate = winner,
                    matchedRuleLabels = effectiveCandidates.map { it.label }.distinct()
                )
            } else {
                val signatureKey = distinctByDestination
                    .map { it.routeId }
                    .sorted()
                    .joinToString(separator = "|")

                val chosenRouteId = resolutions.perFileWinningRouteId[file.uriString]
                    ?: resolutions.signatureWinningRouteId[signatureKey]

                val resolved = chosenRouteId?.let { id ->
                    distinctByDestination.firstOrNull { it.routeId == id }
                }

                if (resolved != null) {
                    plannedMoves += PlannedMove(
                        file = file,
                        winningCandidate = resolved,
                        matchedRuleLabels = distinctByDestination.map { it.label }
                    )
                } else {
                    collisions += RoutingCollision(
                        file = file,
                        candidates = distinctByDestination,
                        signatureKey = signatureKey
                    )
                }
            }
        }

        val groupSummaries = AutoGroupType.entries.mapNotNull { groupType ->
            val files = filesByGroup[groupType].orEmpty()
            if (files.isEmpty()) {
                null
            } else {
                DetectedGroupSummary(
                    groupType = groupType,
                    files = files,
                    totalBytes = files.sumOf { it.sizeBytes },
                    mapping = autoGroupMappings[groupType],
                    isSelected = groupType in selectedAutoGroups
                )
            }
        }

        val customRuleSummaries = applicableCustomRules.mapNotNull { rule ->
            val files = filesByRule[rule.id].orEmpty()
            if (files.isEmpty()) {
                null
            } else {
                DetectedCustomRuleSummary(
                    rule = rule,
                    files = files,
                    totalBytes = files.sumOf { it.sizeBytes },
                    isSelected = rule.id in selectedCustomRuleIds
                )
            }
        }

        return RoutingPlan(
            sourceFolderId = sourceFolderId,
            totalScannedFiles = scannedFiles.size,
            plannedMoves = plannedMoves,
            collisions = collisions,
            skippedActiveWriteFiles = skippedActiveWrites,
            unmappedFiles = unmappedFiles,
            groupSummaries = groupSummaries,
            customRuleSummaries = customRuleSummaries
        )
    }

    private fun selectEffectiveCandidates(
        tier1: List<RouteCandidate>,
        tier2: List<RouteCandidate>,
        promptOnCustomVsAutoConflict: Boolean
    ): List<RouteCandidate> {
        if (tier1.isEmpty()) return tier2
        if (tier2.isEmpty()) return tier1
        return if (promptOnCustomVsAutoConflict) {
            tier1 + tier2
        } else {
            // Tier 1 (Custom Rules) automatically overrides Tier 2 (Auto-Groups)
            tier1
        }
    }
}
