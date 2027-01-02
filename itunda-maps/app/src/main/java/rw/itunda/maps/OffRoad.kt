package rw.itunda.maps

import java.util.WeakHashMap
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/** Ways whose last piece leaves the road: it is walked, so it is drawn and guided differently. */
internal object OffRoad {
    private val ways = WeakHashMap<DoubleArray, Boolean>()

    @Synchronized fun mark(line: DoubleArray) { ways[line] = true }
    @Synchronized fun ends(line: DoubleArray) = line.size >= 4 && line in ways

    /** The line from one point to another as short strokes, lat, lon pairs each. */
    fun dashes(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): List<DoubleArray> {
        val pieces = (PlaceSearch.meters(fromLat, fromLon, toLat, toLon) / 8).toInt().coerceIn(2, 40) * 2 - 1
        fun lat(i: Int) = fromLat + (toLat - fromLat) * i / pieces
        fun lon(i: Int) = fromLon + (toLon - fromLon) * i / pieces
        return (0 until pieces step 2).map { doubleArrayOf(lat(it), lon(it), lat(it + 1), lon(it + 1)) }
    }
}

/** The way taken: solid along the roads, dashed from the roadside to the door. Gives back its points. */
internal fun MapLibreMap.way(line: DoubleArray, colour: Int): List<LatLng> {
    val points = (0 until line.size / 2).map { LatLng(line[it * 2], line[it * 2 + 1]) }
    val road = if (OffRoad.ends(line)) points.dropLast(1) else points
    val edge = 0xFF3B35A8.toInt()
    addPolyline(PolylineOptions().addAll(road).color(edge).width(10f))
    addPolyline(PolylineOptions().addAll(road).color(colour).width(7f))
    if (road.size < points.size) OffRoad.dashes(road.last().latitude, road.last().longitude, points.last().latitude, points.last().longitude).forEach {
        addPolyline(PolylineOptions().add(LatLng(it[0], it[1]), LatLng(it[2], it[3])).color(edge).width(5f))
    }
    return points
}

/** "north-east": which way to set off on foot, where there is no road to name. */
internal fun towards(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, rw: Boolean): String {
    fun at(lat: Double, lon: Double) = (lat * 1e6).toInt() to (lon * 1e6).toInt()
    val eighth = ((bearing(at(fromLat, fromLon), at(toLat, toLon)) + 360 + 22.5) % 360 / 45).toInt()
    return if (rw) {
        listOf("mu majyaruguru", "mu majyaruguru y'uburasirazuba", "mu burasirazuba", "mu majyepfo y'uburasirazuba", "mu majyepfo", "mu majyepfo y'uburengerazuba", "mu burengerazuba", "mu majyaruguru y'uburengerazuba")[eighth]
    } else listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")[eighth]
}
