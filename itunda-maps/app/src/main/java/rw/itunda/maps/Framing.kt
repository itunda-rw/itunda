package rw.itunda.maps

import android.graphics.PointF
import android.view.View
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

/**
 * The map moved so that [bounds] stands inside these margins. The camera keeps the margins of the last fit, and new
 * ones are added to them: left there, the two together can leave no room and the map does not move at all.
 */
internal fun MapLibreMap.frame(bounds: LatLngBounds, left: Int, top: Int, right: Int, bottom: Int) {
    moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(cameraPosition).padding(0.0, 0.0, 0.0, 0.0).build()))
    animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, left, top, right, bottom), 300)
}
