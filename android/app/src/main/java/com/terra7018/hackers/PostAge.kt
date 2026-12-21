package com.terra7018.hackers

import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeParseException

private val ageWhitespace = Regex("\\s+")
private val relativeAgeUnits = listOf(
    31_536_000L to "year", 2_592_000L to "month", 604_800L to "week", 86_400L to "day",
    3_600L to "hour", 60L to "minute",
)

internal fun relativePostAge(timestamp: String?, now: Instant): String? {
    if (timestamp == null) return null
    val created = try {
        Instant.parse(timestamp)
    } catch (_: DateTimeParseException) {
        return null
    }
    val elapsed = Duration.between(created, now).seconds.coerceAtLeast(0)
    val (seconds, unit) = relativeAgeUnits.firstOrNull { elapsed >= it.first } ?: (1L to "second")
    val amount = elapsed / seconds
    return "$amount $unit${if (amount == 1L) "" else "s"} ago"
}

internal fun abbreviatedPostAge(age: String?): String? {
    val label = age?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val parts = label.split(ageWhitespace, limit = 3)
    val amount = parts.first().toIntOrNull() ?: return label
    val suffix = when (parts.getOrNull(1)?.lowercase()) {
        "second", "seconds" -> "s"
        "minute", "minutes" -> "m"
        "hour", "hours" -> "h"
        "day", "days" -> "d"
        "week", "weeks" -> "w"
        "month", "months" -> "mo"
        "year", "years" -> "y"
        else -> return label
    }
    return "$amount$suffix"
}
