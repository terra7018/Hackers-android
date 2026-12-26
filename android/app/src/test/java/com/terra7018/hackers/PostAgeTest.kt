package com.terra7018.hackers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class PostAgeTest {
    @Test
    fun convertsAlgoliaTimestampsToRelativeAgesBeforeAbbreviating() {
        val now = Instant.parse("2026-01-01T12:00:00Z")
        assertEquals("0s", abbreviatedPostAge(relativePostAge("2026-01-01T12:00:05Z", now)))
        assertEquals("1m", abbreviatedPostAge(relativePostAge("2026-01-01T11:58:59Z", now)))
        assertEquals("2w", abbreviatedPostAge(relativePostAge("2025-12-18T11:00:00Z", now)))
        assertEquals("3M", abbreviatedPostAge(relativePostAge("2025-10-01T12:00:00Z", now)))
        assertEquals("1y", abbreviatedPostAge(relativePostAge("2025-01-01T12:00:00Z", now)))
        assertNull(relativePostAge("invalid", now))
    }

    @Test
    fun abbreviatesSingularAndPluralUnits() {
        val units = listOf(
            "second" to "s",
            "minute" to "m",
            "hour" to "h",
            "day" to "d",
            "week" to "w",
            "month" to "M",
            "year" to "y",
        )
        for ((unit, suffix) in units) {
            assertEquals("1$suffix", abbreviatedPostAge("1 $unit ago"))
            assertEquals("12$suffix", abbreviatedPostAge("12 ${unit}s ago"))
        }
    }

    @Test
    fun handlesMissingAndUnrecognizedAges() {
        assertNull(abbreviatedPostAge(null))
        assertNull(abbreviatedPostAge("  "))
        assertEquals("just now", abbreviatedPostAge("just now"))
        assertEquals("3 decades ago", abbreviatedPostAge("3 decades ago"))
        assertEquals("5m", abbreviatedPostAge(" 5  Minutes ago "))
    }
}
