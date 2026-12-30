package com.hotmail.shaundalco.opencloak.data

import java.util.Locale
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.tan

data class GeoPoint(val latitude: Double, val longitude: Double)

/** Size of the world map, in the units [project] returns. The left and right edges meet. */
const val MAP_WIDTH = 1020f
const val MAP_HEIGHT = 520f

/** The map's edge runs through the Bering Strait, where it doesn't cut any country in two. */
private const val WEST_EDGE = -169.0
private const val NORTH_EDGE = 84.0

/** Places a point on the map, using a Miller projection. tools/make_world_map.py does the same. */
fun project(point: GeoPoint): Pair<Float, Float> {
    val x = (point.longitude - WEST_EDGE).mod(360.0) * MAP_WIDTH / 360
    val y = millerHeight(NORTH_EDGE) - millerHeight(point.latitude)
    return x.toFloat() to y.toFloat()
}

private fun millerHeight(latitude: Double) =
    1.25 * MAP_WIDTH / (2 * PI) * ln(tan(PI / 4 + 0.4 * latitude * PI / 180))

fun countryName(code: String): String? =
    Locale.Builder().setRegion(code).build().displayCountry.takeIf { it.isNotBlank() && it != code }

fun countryPosition(code: String): GeoPoint? = positions[code]

private val positions: Map<String, GeoPoint> = """
    AE 24 54|AL 41 20|AM 40 45|AR -35 -65|AT 47.5 14|AU -25 134|AZ 40.5 47.5|BA 44 18|BD 24 90
    BE 50.6 4.6|BG 42.7 25|BO -17 -65|BR -10 -52|BY 53.5 28|CA 56 -106|CH 46.8 8.2|CL -33 -71
    CN 35 103|CO 4 -73|CR 10 -84|CY 35 33|CZ 49.8 15.5|DE 51 10|DK 56 9.5|DO 19 -70.5|DZ 28 3
    EC -1.5 -78.5|EE 58.7 25.5|EG 27 30|ES 40 -4|FI 63 26|FR 46.5 2.5|GB 53 -1.5|GE 42 43.5
    GD 12.1 -61.7|GR 39 22|GT 15.5 -90|HK 22.3 114.2|HR 45.2 16|HU 47 19.5|ID -2 113|IE 53 -8|IL 31.5 35
    IN 21 78|IQ 33 44|IR 32 53|IS 65 -18|IT 42.8 12.5|JO 31 36|JP 36 138|KE 0.5 38|KG 41.5 75
    KH 12.5 105|KR 36.5 128|KW 29.3 47.7|KZ 48 68|LA 19 103|LK 7.5 80.7|LT 55.3 24|LU 49.8 6.1
    LV 57 25|MA 32 -6|MD 47 28.5|MK 41.6 21.7|MM 21 96|MN 46.5 104|MO 22.2 113.5|MX 23 -102
    MY 4 102|NG 9.5 8|NL 52.3 5.5|NO 61 9|NP 28 84|NZ -42 172|OM 21 57|PA 8.7 -80|PE -10 -76
    PH 13 122|PK 30 70|PL 52 19|PR 18.2 -66.4|PT 39.5 -8|PY -23 -58|QA 25.3 51.2|RO 46 25
    RS 44 21|RU 60 90|SA 24 45|SE 62 15|SG 1.3 103.8|SI 46 15|SK 48.7 19.5|TH 15 101|TN 34 9
    TR 39 35|TW 23.7 121|UA 49 32|US 39 -98|UY -33 -56|UZ 41 64|VE 7 -66|VN 16 108|ZA -30 24
""".trim().split('|', '\n').associate { entry ->
    val (code, latitude, longitude) = entry.trim().split(' ')
    code to GeoPoint(latitude.toDouble(), longitude.toDouble())
}
