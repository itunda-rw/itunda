package rw.itunda.maps

import android.content.res.Resources
import android.graphics.PointF
import android.view.View
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.tan
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap

/** Where [at] is drawn and where the card's top edge is, both in the map's own pixels. */
internal fun onMap(map: MapLibreMap, view: View, card: View, at: LatLng): Pair<PointF, Int> {
    val mapAt = IntArray(2).also(view::getLocationOnScreen)
    val cardAt = IntArray(2).also(card::getLocationOnScreen)
    return map.projection.toScreenLocation(at) to cardAt[1] - mapAt[1]
}

/**
 * A card must not lie over the very place it is about. When the pin is under it, or close to its edge, the map is
 * slid so that the pin stands in the middle of what is left, below [header] pixels of search box.
 */
internal fun keepAbove(map: MapLibreMap, view: View, card: View, at: LatLng, header: Int) {
    val (pin, top) = onMap(map, view, card, at)
    if (top <= header || pin.y < top - header / 4) return
    val middle = map.projection.toScreenLocation(map.cameraPosition.target ?: return)
    val to = PointF(middle.x + pin.x - view.width / 2f, middle.y + pin.y - (header + top) / 2f)
    map.animateCamera(CameraUpdateFactory.newLatLng(map.projection.fromScreenLocation(to)), 250)
}

/**
 * Which of the first answers to write names on: at most [most], and none so close to one already named that the
 * two would be written over each other. Closeness is judged against how much ground the first answers cover.
 */
internal fun toName(spots: List<Spot>, most: Int = 3): Set<Int> {
    val shown = spots.take(8)
    val across = shown.maxOfOrNull { a -> shown.maxOf { PlaceSearch.meters(a.lat, a.lon, it.lat, it.lon) } } ?: 0.0
    val named = LinkedHashSet<Int>()
    for ((at, spot) in shown.withIndex()) {
        if (named.size == most) break
        if (named.all { PlaceSearch.meters(spot.lat, spot.lon, spots[it].lat, spots[it].lon) > across * 0.2 }) named.add(at)
    }
    return named
}

private fun mercator(lat: Double) = ln(tan(PI / 4 + Math.toRadians(lat) / 2))

/**
 * The middle and zoom at which a box from [south], [west] to [north], [east] just fits [width] by [height] pixels
 * of a screen of this [density]. The world is 512 dp across at zoom 0.
 */
internal fun fitted(south: Double, west: Double, north: Double, east: Double, width: Double, height: Double, density: Double): Triple<Double, Double, Double> {
    val world = 512 * density
    val across = (east - west) / 360 * world
    val down = (mercator(north) - mercator(south)) / (2 * PI) * world
    val scale = min(width.coerceAtLeast(40.0) / across.coerceAtLeast(1e-9), height.coerceAtLeast(40.0) / down.coerceAtLeast(1e-9))
    val lat = Math.toDegrees(2 * atan(exp((mercator(north) + mercator(south)) / 2)) - PI / 2)
    return Triple(lat, (west + east) / 2, log2(scale).coerceIn(2.0, 17.0))
}

/**
 * The map moved so that [bounds] stands inside these margins. Worked out here: the map's own fitting left it at
 * street level after a spot had been chosen, showing none of what it was asked to.
 */
internal fun MapLibreMap.frame(bounds: LatLngBounds, left: Int, top: Int, right: Int, bottom: Int) {
    val (lat, lon, zoom) = fitted(
        bounds.latitudeSouth, bounds.longitudeWest, bounds.latitudeNorth, bounds.longitudeEast,
        (width - left - right).toDouble(), (height - top - bottom).toDouble(), Resources.getSystem().displayMetrics.density.toDouble(),
    )
    val to = CameraPosition.Builder().target(LatLng(lat, lon)).zoom(zoom).bearing(0.0).tilt(0.0)
        .padding(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble()).build()
    animateCamera(CameraUpdateFactory.newCameraPosition(to), 300)
}
