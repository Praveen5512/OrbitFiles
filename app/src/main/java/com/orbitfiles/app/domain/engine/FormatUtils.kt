package com.orbitfiles.app.domain.engine

import java.text.DecimalFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object FormatUtils {

    private val sizeDecimalFormat = DecimalFormat("0.##")
    private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
    private val dateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    private val fullDateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "${sizeDecimalFormat.format(kb)} KB"
        val mb = kb / 1024.0
        if (mb < 1024.0) return "${sizeDecimalFormat.format(mb)} MB"
        val gb = mb / 1024.0
        return "${sizeDecimalFormat.format(gb)} GB"
    }

    fun formatRelativeDate(epochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (epochMillis <= 0L) return "Unknown"
        val zone = ZoneId.systemDefault()
        val dateTime = Instant.ofEpochMilli(epochMillis).atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val targetDate: LocalDate = dateTime.toLocalDate()

        return when (targetDate) {
            today -> "Today ${dateTime.format(timeFormatter)}"
            today.minusDays(1) -> "Yesterday ${dateTime.format(timeFormatter)}"
            else -> dateTime.format(dateFormatter)
        }
    }

    fun formatFullDateTime(epochMillis: Long): String {
        if (epochMillis <= 0L) return "Unknown"
        return Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .format(fullDateTimeFormatter)
    }

    fun formatRelativeDaysAgo(epochMillis: Long?, nowMillis: Long = System.currentTimeMillis()): String {
        if (epochMillis == null || epochMillis <= 0L) return "never"
        val diff = (nowMillis - epochMillis).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L
        return when {
            minutes < 2 -> "just now"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days == 1L -> "1 day ago"
            else -> "$days days ago"
        }
    }
}
