package com.orbitfiles.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class RuleLogic(val label: String) {
    AND("ALL"),
    OR("ANY")
}

@Serializable
enum class FilenameOperator(val label: String) {
    CONTAINS("Contains"),
    STARTS_WITH("Starts with"),
    ENDS_WITH("Ends with"),
    REGEX("Pattern (Regex)")
}

@Serializable
enum class SizeOperator(val label: String) {
    GREATER_THAN("Greater than"),
    LESS_THAN("Less than"),
    BETWEEN("Between")
}

@Serializable
enum class DateOperator(val label: String) {
    BEFORE("Before date"),
    AFTER("After date"),
    BETWEEN_DATES("Date range"),
    TIME_OF_DAY_WINDOW("Time-of-day window")
}

@Serializable
sealed interface RuleCondition {
    @Serializable
    data class FileTypeCondition(
        val categories: Set<FileCategory> = emptySet(),
        val extensions: Set<String> = emptySet()
    ) : RuleCondition

    @Serializable
    data class FilenameCondition(
        val operator: FilenameOperator,
        val pattern: String,
        val ignoreCase: Boolean = true
    ) : RuleCondition

    @Serializable
    data class FileSizeCondition(
        val operator: SizeOperator,
        val minBytes: Long? = null,
        val maxBytes: Long? = null
    ) : RuleCondition

    @Serializable
    data class CreatedDateCondition(
        val operator: DateOperator,
        val startEpochMillis: Long? = null,
        val endEpochMillis: Long? = null,
        val startMinuteOfDay: Int? = null,
        val endMinuteOfDay: Int? = null
    ) : RuleCondition
}

data class CustomRule(
    val id: Long = 0L,
    val name: String,
    val sourceFolderId: Long? = null,
    val priority: Int = 0,
    val logic: RuleLogic = RuleLogic.AND,
    val conditions: List<RuleCondition> = emptyList(),
    val destinationTreeUri: String? = null,
    val destinationDisplayName: String? = null,
    val enabled: Boolean = true,
    val routedCount: Int = 0,
    val lastRoutedMillis: Long? = null
)
