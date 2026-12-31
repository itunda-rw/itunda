package rw.itunda.maps

import android.graphics.PointF
import android.view.View
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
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
