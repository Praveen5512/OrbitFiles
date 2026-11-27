package com.orbitfiles.app.domain.model

enum class ConflictPolicy(val label: String, val description: String) {
    RENAME("Rename", "Keep both by appending (1), (2), etc."),
    SKIP("Skip", "Leave file in source if destination already exists"),
    REPLACE("Replace", "Verify new copy, then replace existing target")
}

enum class MoveItemStatus(val label: String) {
    VERIFIED("Verified"),
    SKIPPED("Skipped"),
    FAILED("Failed"),
    REVERTED("Reverted")
}

enum class RunStatus(val label: String) {
    SUCCESS("Success"),
    PARTIAL("Partial"),
    FAILED("Failed"),
    REVERTED("Reverted")
}

data class ExecutionProgress(
    val currentIndex: Int,
    val totalCount: Int,
    val currentFileName: String,
    val completedCount: Int,
    val skippedCount: Int,
    val failedCount: Int
)

data class ExecutionItem(
    val id: Long = 0L,
    val runId: Long = 0L,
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
    val status: MoveItemStatus,
    val errorMessage: String? = null,
    val timestamp: Long
)

data class ExecutionRun(
    val id: Long = 0L,
    val title: String,
    val sourceFolderId: Long,
    val sourceDisplayPath: String,
    val timestamp: Long,
    val status: RunStatus,
    val conflictPolicy: ConflictPolicy,
    val totalFiles: Int,
    val movedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val totalBytesMoved: Long,
    val items: List<ExecutionItem> = emptyList()
)

data class UndoResult(
    val runId: Long,
    val restoredCount: Int,
    val failedCount: Int,
    val message: String
)
