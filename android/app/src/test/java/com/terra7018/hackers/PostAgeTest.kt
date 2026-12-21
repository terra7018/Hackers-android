package com.terra7018.hackers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PostAgeTest {
    @Test
    fun abbreviatesSingularAndPluralUnits() {
        val units = listOf(
            "second" to "s",
            "minute" to "m",
            "hour" to "h",
            "day" to "d",
            "week" to "w",
            "month" to "mo",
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
