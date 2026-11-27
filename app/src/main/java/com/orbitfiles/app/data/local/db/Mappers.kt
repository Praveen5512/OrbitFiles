package com.orbitfiles.app.data.local.db

import com.orbitfiles.app.domain.model.AutoGroupMapping
import com.orbitfiles.app.domain.model.AutoGroupType
import com.orbitfiles.app.domain.model.ConflictPolicy
import com.orbitfiles.app.domain.model.CustomRule
import com.orbitfiles.app.domain.model.ExecutionItem
import com.orbitfiles.app.domain.model.ExecutionRun
import com.orbitfiles.app.domain.model.MoveItemStatus
import com.orbitfiles.app.domain.model.RuleCondition
import com.orbitfiles.app.domain.model.RuleLogic
import com.orbitfiles.app.domain.model.RunStatus
import com.orbitfiles.app.domain.model.SourceFolderConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object DbMappers {

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun SourceFolderEntity.toDomain(): SourceFolderConfig = SourceFolderConfig(
        id = id,
        treeUri = treeUri,
        displayName = displayName,
        displayPath = displayPath,
        scanRecursively = scanRecursively,
        lastAnalyzedMillis = lastAnalyzedMillis,
        lastStateHash = lastStateHash,
        lastNotifiedStateHash = lastNotifiedStateHash,
        lastMessyFileCount = lastMessyFileCount,
        lastMessyCategoryCount = lastMessyCategoryCount,
        lastMessyTotalBytes = lastMessyTotalBytes,
        lastOrganizedMillis = lastOrganizedMillis
    )

    fun AutoGroupMappingEntity.toDomain(): AutoGroupMapping? {
        val type = runCatching { AutoGroupType.valueOf(groupType) }.getOrNull() ?: return null
        return AutoGroupMapping(
            sourceFolderId = sourceFolderId,
            groupType = type,
            destinationTreeUri = destinationTreeUri,
            destinationDisplayName = destinationDisplayName,
            enabled = enabled
        )
    }

    fun AutoGroupMapping.toEntity(): AutoGroupMappingEntity = AutoGroupMappingEntity(
        sourceFolderId = sourceFolderId,
        groupType = groupType.name,
        destinationTreeUri = destinationTreeUri,
        destinationDisplayName = destinationDisplayName,
        enabled = enabled
    )

    fun CustomRuleEntity.toDomain(): CustomRule {
        val parsedLogic = runCatching { RuleLogic.valueOf(logic) }.getOrDefault(RuleLogic.AND)
        val parsedConditions = runCatching {
            json.decodeFromString<List<RuleCondition>>(conditionsJson)
        }.getOrDefault(emptyList())
        return CustomRule(
            id = id,
            name = name,
            sourceFolderId = sourceFolderId,
            priority = priority,
            logic = parsedLogic,
            conditions = parsedConditions,
            destinationTreeUri = destinationTreeUri,
            destinationDisplayName = destinationDisplayName,
            enabled = enabled,
            routedCount = routedCount,
            lastRoutedMillis = lastRoutedMillis
        )
    }

    fun CustomRule.toEntity(): CustomRuleEntity = CustomRuleEntity(
        id = id,
        name = name,
        sourceFolderId = sourceFolderId,
        priority = priority,
        logic = logic.name,
        conditionsJson = json.encodeToString(conditions),
        destinationTreeUri = destinationTreeUri,
        destinationDisplayName = destinationDisplayName,
        enabled = enabled,
        routedCount = routedCount,
        lastRoutedMillis = lastRoutedMillis
    )

    fun ExecutionItemEntity.toDomain(): ExecutionItem = ExecutionItem(
        id = id,
        runId = runId,
        originalUri = originalUri,
        originalParentUri = originalParentUri,
        originalName = originalName,
        destinationUri = destinationUri,
        destinationParentUri = destinationParentUri,
        destinationName = destinationName,
        destinationDisplayPath = destinationDisplayPath,
        ruleLabel = ruleLabel,
        sizeBytes = sizeBytes,
        sha256Checksum = sha256Checksum,
        status = runCatching { MoveItemStatus.valueOf(status) }.getOrDefault(MoveItemStatus.VERIFIED),
        errorMessage = errorMessage,
        timestamp = timestamp
    )

    fun ExecutionRunWithItems.toDomain(): ExecutionRun = ExecutionRun(
        id = run.id,
        title = run.title,
        sourceFolderId = run.sourceFolderId,
        sourceDisplayPath = run.sourceDisplayPath,
        timestamp = run.timestamp,
        status = runCatching { RunStatus.valueOf(run.status) }.getOrDefault(RunStatus.SUCCESS),
        conflictPolicy = runCatching { ConflictPolicy.valueOf(run.conflictPolicy) }.getOrDefault(ConflictPolicy.RENAME),
        totalFiles = run.totalFiles,
        movedCount = run.movedCount,
        skippedCount = run.skippedCount,
        failedCount = run.failedCount,
        totalBytesMoved = run.totalBytesMoved,
        items = items.map { it.toDomain() }
    )
}
