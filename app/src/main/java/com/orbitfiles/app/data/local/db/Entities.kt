package com.orbitfiles.app.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "source_folders",
    indices = [Index(value = ["treeUri"], unique = true)]
)
data class SourceFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val treeUri: String,
    val displayName: String,
    val displayPath: String,
    val scanRecursively: Boolean = true,
    val lastAnalyzedMillis: Long? = null,
    val lastStateHash: String? = null,
    val lastNotifiedStateHash: String? = null,
    val lastMessyFileCount: Int = 0,
    val lastMessyCategoryCount: Int = 0,
    val lastMessyTotalBytes: Long = 0L,
    val lastOrganizedMillis: Long? = null
)

@Entity(
    tableName = "auto_group_mappings",
    primaryKeys = ["sourceFolderId", "groupType"],
    foreignKeys = [
        ForeignKey(
            entity = SourceFolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceFolderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sourceFolderId"])]
)
data class AutoGroupMappingEntity(
    val sourceFolderId: Long,
    val groupType: String,
    val destinationTreeUri: String?,
    val destinationDisplayName: String?,
    val enabled: Boolean = true
)

@Entity(
    tableName = "custom_rules",
    indices = [Index(value = ["priority"]), Index(value = ["sourceFolderId"])]
)
data class CustomRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val sourceFolderId: Long? = null,
    val priority: Int = 0,
    val logic: String,
    val conditionsJson: String,
    val destinationTreeUri: String?,
    val destinationDisplayName: String?,
    val enabled: Boolean = true,
    val routedCount: Int = 0,
    val lastRoutedMillis: Long? = null
)

@Entity(tableName = "execution_runs")
data class ExecutionRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val sourceFolderId: Long,
    val sourceDisplayPath: String,
    val timestamp: Long,
    val status: String,
    val conflictPolicy: String,
    val totalFiles: Int,
    val movedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val totalBytesMoved: Long
)

@Entity(
    tableName = "execution_items",
    foreignKeys = [
        ForeignKey(
            entity = ExecutionRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["runId"])]
)
data class ExecutionItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val runId: Long,
    val originalUri: String,
    val originalParentUri: String,
    val originalName: String,
    val destinationUri: String,
    val destinationParentUri: String,
    val destinationName: String,
    val destinationDisplayPath: String,
    val ruleLabel: String,
    val sizeBytes: Long,
    val sha256Checksum: String,
    val status: String,
    val errorMessage: String? = null,
    val timestamp: Long
)
