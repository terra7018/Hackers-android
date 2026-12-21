package com.terra7018.hackers

private val ageWhitespace = Regex("\\s+")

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
