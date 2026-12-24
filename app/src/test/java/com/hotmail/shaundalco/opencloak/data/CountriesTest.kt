package com.hotmail.shaundalco.opencloak.data

import java.awt.geom.Path2D
import java.io.File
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
    fun placesCountriesOnTheirOutlines() {
        val outlines = File("src/main/assets/world.txt").readLines().associate { line ->
            line.substringBefore('|') to line.split('|').drop(1).map(::readRing)
        }
        listOf("JP", "KR", "US", "SE", "RU", "BR", "AU", "ZA").forEach { code ->
            val (x, y) = project(countryPosition(code)!!)
            assertTrue(code, outlines.getValue(code).any { it.contains(x.toDouble(), y.toDouble()) })
        }
    }

    private fun readRing(text: String): Path2D {
        val steps = text.split(' ').map { it.toInt() / 10.0 }
        var x = 0.0
        var y = 0.0
        return Path2D.Double().apply {
            steps.chunked(2).forEachIndexed { i, (dx, dy) ->
                x += dx
                y += dy
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            closePath()
        }
    }
}
