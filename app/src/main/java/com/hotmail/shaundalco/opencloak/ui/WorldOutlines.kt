package com.hotmail.shaundalco.opencloak.ui

import android.content.res.AssetManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType

/** One country's shape, in the units that project() returns. */
class CountryOutline(val code: String, val path: Path) {
    val bounds: Rect = path.getBounds()
}

/** Reads world.txt, whose format is described in tools/make_world_map.py. */
fun loadWorldOutlines(assets: AssetManager): List<CountryOutline> =
    assets.open("world.txt").bufferedReader().useLines { lines ->
        lines.map { line ->
            val parts = line.split('|')
            val path = Path().apply { fillType = PathFillType.EvenOdd }
            for (ring in parts.drop(1)) {
                val steps = ring.split(' ').map { it.toInt() / 10f }
                path.moveTo(steps[0], steps[1])
                for (i in 2 until steps.size step 2) path.relativeLineTo(steps[i], steps[i + 1])
                path.close()
            }
            CountryOutline(parts[0], path)
        }.toList()
    }
