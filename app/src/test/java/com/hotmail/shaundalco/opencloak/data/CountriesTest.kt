package com.hotmail.shaundalco.opencloak.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CountriesTest {
    @Test
    fun placesCountriesInsideTheMap() {
        listOf("JP", "US", "NZ", "SE", "AR").forEach { code ->
            val (x, y) = project(countryPosition(code)!!)
            assertTrue(code, x in 0f..MAP_WIDTH && y in 0f..MAP_HEIGHT)
        }
    }

    @Test
    fun matchesTheArtwork() {
        val (x, y) = project(GeoPoint(36.0, 138.0))
        assertEquals(841.6f, x, 1f)
        assertEquals(247f, y, 3f)
    }
}
