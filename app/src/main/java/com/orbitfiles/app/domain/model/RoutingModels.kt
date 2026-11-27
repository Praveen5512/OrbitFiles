package com.orbitfiles.app.domain.model

enum class RouteTier {
    CUSTOM_RULE,
    AUTO_GROUP
}

data class AutoGroupMapping(
    val sourceFolderId: Long,
    val groupType: AutoGroupType,
    val destinationTreeUri: String?,
    val destinationDisplayName: String?,
    val enabled: Boolean = true
)

data class RouteCandidate(
    val tier: RouteTier,
    val routeId: String,
    val label: String,
    val destinationTreeUri: String,
    val destinationDisplayName: String
)

data class RoutingCollision(
    val file: ScannedFile,
    val candidates: List<RouteCandidate>,
    val signatureKey: String
)

data class PlannedMove(
    val file: ScannedFile,
    val winningCandidate: RouteCandidate,
    val matchedRuleLabels: List<String>
)

data class DetectedGroupSummary(
    val groupType: AutoGroupType,
    val files: List<ScannedFile>,
    val totalBytes: Long,
    val mapping: AutoGroupMapping?,
    val isSelected: Boolean
)

data class DetectedCustomRuleSummary(
    val rule: CustomRule,
    val files: List<ScannedFile>,
    val totalBytes: Long,
    val isSelected: Boolean
)

data class RoutingPlan(
    val sourceFolderId: Long,
    val totalScannedFiles: Int,
    val plannedMoves: List<PlannedMove>,
    val collisions: List<RoutingCollision>,
    val skippedActiveWriteFiles: List<ScannedFile>,
    val unmappedFiles: List<ScannedFile>,
    val groupSummaries: List<DetectedGroupSummary>,
    val customRuleSummaries: List<DetectedCustomRuleSummary>
)
