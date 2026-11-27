package com.orbitfiles.app.domain.engine

import com.orbitfiles.app.domain.model.CustomRule
import com.orbitfiles.app.domain.model.DateOperator
import com.orbitfiles.app.domain.model.FilenameOperator
import com.orbitfiles.app.domain.model.RuleCondition
import com.orbitfiles.app.domain.model.RuleLogic
import com.orbitfiles.app.domain.model.ScannedFile
import com.orbitfiles.app.domain.model.SizeOperator
import java.time.Instant
import java.time.ZoneId

object RuleEvaluator {

    fun matches(
        rule: CustomRule,
        file: ScannedFile,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (!rule.enabled || rule.conditions.isEmpty()) return false
        return when (rule.logic) {
            RuleLogic.AND -> rule.conditions.all { evaluateCondition(it, file, zoneId) }
            RuleLogic.OR -> rule.conditions.any { evaluateCondition(it, file, zoneId) }
        }
    }

    fun evaluateCondition(
        condition: RuleCondition,
        file: ScannedFile,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        return when (condition) {
            is RuleCondition.FileTypeCondition -> {
                val categoryMatches = condition.categories.isNotEmpty() && file.category in condition.categories
                val normalizedExts = condition.extensions
                    .map { it.trim().trimStart('.').lowercase() }
                    .filter { it.isNotEmpty() }
                    .toSet()
                val extMatches = normalizedExts.isNotEmpty() &&
                    (file.extension.lowercase() in normalizedExts ||
                        file.name.substringAfterLast('.', "").lowercase() in normalizedExts)

                when {
                    condition.categories.isEmpty() && normalizedExts.isEmpty() -> false
                    condition.categories.isNotEmpty() && normalizedExts.isNotEmpty() -> categoryMatches || extMatches
                    condition.categories.isNotEmpty() -> categoryMatches
                    else -> extMatches
                }
            }

            is RuleCondition.FilenameCondition -> {
                val pattern = condition.pattern
                if (pattern.isEmpty()) return false
                val target = file.name
                when (condition.operator) {
                    FilenameOperator.CONTAINS -> target.contains(pattern, ignoreCase = condition.ignoreCase)
                    FilenameOperator.STARTS_WITH -> target.startsWith(pattern, ignoreCase = condition.ignoreCase)
                    FilenameOperator.ENDS_WITH -> target.endsWith(pattern, ignoreCase = condition.ignoreCase)
                    FilenameOperator.REGEX -> {
                        runCatching {
                            val options = if (condition.ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
                            Regex(pattern, options).containsMatchIn(target)
                        }.getOrDefault(false)
                    }
                }
            }

            is RuleCondition.FileSizeCondition -> {
                val size = file.sizeBytes
                when (condition.operator) {
                    SizeOperator.GREATER_THAN -> condition.minBytes?.let { size > it } ?: false
                    SizeOperator.LESS_THAN -> condition.maxBytes?.let { size < it } ?: false
                    SizeOperator.BETWEEN -> {
                        val min = condition.minBytes ?: return false
                        val max = condition.maxBytes ?: return false
                        size in min..max
                    }
                }
            }

            is RuleCondition.CreatedDateCondition -> {
                val ts = file.createdTimestampMillis
                when (condition.operator) {
                    DateOperator.BEFORE -> condition.endEpochMillis?.let { ts < it } ?: false
                    DateOperator.AFTER -> condition.startEpochMillis?.let { ts > it } ?: false
                    DateOperator.BETWEEN_DATES -> {
                        val start = condition.startEpochMillis ?: return false
                        val end = condition.endEpochMillis ?: return false
                        ts in start..end
                    }
                    DateOperator.TIME_OF_DAY_WINDOW -> {
                        val startMin = condition.startMinuteOfDay ?: return false
                        val endMin = condition.endMinuteOfDay ?: return false
                        val localTime = Instant.ofEpochMilli(ts).atZone(zoneId).toLocalTime()
                        val minuteOfDay = localTime.hour * 60 + localTime.minute
                        if (startMin <= endMin) {
                            minuteOfDay in startMin..endMin
                        } else {
                            // Midnight wrap-around window, e.g. 22:00 (1320) -> 06:00 (360)
                            minuteOfDay >= startMin || minuteOfDay <= endMin
                        }
                    }
                }
            }
        }
    }
}
