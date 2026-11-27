package com.orbitfiles.app.data.local.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class ExecutionRunWithItems(
    @Embedded val run: ExecutionRunEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "runId"
    )
    val items: List<ExecutionItemEntity>
)

@Dao
interface SourceFolderDao {
    @Query("SELECT * FROM source_folders ORDER BY id ASC")
    fun observeAll(): Flow<List<SourceFolderEntity>>

    @Query("SELECT * FROM source_folders ORDER BY id ASC")
    suspend fun getAll(): List<SourceFolderEntity>

    @Query("SELECT * FROM source_folders WHERE id = :id")
    suspend fun getById(id: Long): SourceFolderEntity?

    @Query("SELECT * FROM source_folders WHERE treeUri = :treeUri LIMIT 1")
    suspend fun getByTreeUri(treeUri: String): SourceFolderEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: SourceFolderEntity): Long

    @Update
    suspend fun update(entity: SourceFolderEntity)

    @Query("DELETE FROM source_folders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE source_folders SET scanRecursively = :scanRecursively WHERE id = :id")
    suspend fun updateScanRecursively(id: Long, scanRecursively: Boolean)

    @Query(
        """
        UPDATE source_folders SET
            lastAnalyzedMillis = :analyzedMillis,
            lastStateHash = :stateHash,
            lastMessyFileCount = :fileCount,
            lastMessyCategoryCount = :categoryCount,
            lastMessyTotalBytes = :totalBytes
        WHERE id = :id
        """
    )
    suspend fun updateMessAnalysis(
        id: Long,
        analyzedMillis: Long,
        stateHash: String,
        fileCount: Int,
        categoryCount: Int,
        totalBytes: Long
    )

    @Query("UPDATE source_folders SET lastNotifiedStateHash = :stateHash WHERE id = :id")
    suspend fun updateLastNotifiedHash(id: Long, stateHash: String)

    @Query("UPDATE source_folders SET lastOrganizedMillis = :organizedMillis WHERE id = :id")
    suspend fun updateLastOrganized(id: Long, organizedMillis: Long)
}

@Dao
interface AutoGroupMappingDao {
    @Query("SELECT * FROM auto_group_mappings WHERE sourceFolderId = :sourceFolderId")
    fun observeForSource(sourceFolderId: Long): Flow<List<AutoGroupMappingEntity>>

    @Query("SELECT * FROM auto_group_mappings WHERE sourceFolderId = :sourceFolderId")
    suspend fun getForSource(sourceFolderId: Long): List<AutoGroupMappingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AutoGroupMappingEntity)

    @Query("DELETE FROM auto_group_mappings WHERE sourceFolderId = :sourceFolderId AND groupType = :groupType")
    suspend fun delete(sourceFolderId: Long, groupType: String)
}

@Dao
interface CustomRuleDao {
    @Query("SELECT * FROM custom_rules ORDER BY priority ASC, id ASC")
    fun observeAll(): Flow<List<CustomRuleEntity>>

    @Query("SELECT * FROM custom_rules ORDER BY priority ASC, id ASC")
    suspend fun getAll(): List<CustomRuleEntity>

    @Query("SELECT * FROM custom_rules WHERE id = :id")
    suspend fun getById(id: Long): CustomRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CustomRuleEntity): Long

    @Update
    suspend fun update(entity: CustomRuleEntity)

    @Query("DELETE FROM custom_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE custom_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE custom_rules SET routedCount = routedCount + :delta, lastRoutedMillis = :timestamp WHERE id = :id")
    suspend fun incrementRoutedCount(id: Long, delta: Int, timestamp: Long)

    @Transaction
    suspend fun updatePriorities(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id ->
            updatePriority(id, index)
        }
    }

    @Query("UPDATE custom_rules SET priority = :priority WHERE id = :id")
    suspend fun updatePriority(id: Long, priority: Int)
}

@Dao
interface ExecutionHistoryDao {
    @Transaction
    @Query("SELECT * FROM execution_runs ORDER BY timestamp DESC")
    fun observeRunsWithItems(): Flow<List<ExecutionRunWithItems>>

    @Transaction
    @Query("SELECT * FROM execution_runs WHERE id = :runId")
    suspend fun getRunWithItems(runId: Long): ExecutionRunWithItems?

    @Insert
    suspend fun insertRun(run: ExecutionRunEntity): Long

    @Update
    suspend fun updateRun(run: ExecutionRunEntity)

    @Insert
    suspend fun insertItem(item: ExecutionItemEntity): Long

    @Query("UPDATE execution_items SET status = :status, errorMessage = :errorMessage WHERE id = :itemId")
    suspend fun updateItemStatus(itemId: Long, status: String, errorMessage: String? = null)

    @Query("UPDATE execution_runs SET status = :status WHERE id = :runId")
    suspend fun updateRunStatus(runId: Long, status: String)
}
