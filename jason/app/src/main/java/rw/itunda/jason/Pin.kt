package rw.itunda.jason

import kotlin.concurrent.thread

private const val BY_A_STATION = 300.0
private const val BESIDE_IT = 150.0

/** A long-pressed spot, called after the nearest thing someone would know: a station first, then a stop or a shop. */
fun pinSpot(around: List<Spot>, lat: Double, lon: Double): Spot {
    fun away(spot: Spot) = PlaceSearch.meters(lat, lon, spot.lat, spot.lon)
    val known = around.filter { it.kind == "station" && away(it) <= BY_A_STATION }.minByOrNull(::away)
        ?: around.filter { away(it) <= BESIDE_IT }.minByOrNull(::away)
    val name = known?.let { if (it.kind == "station" && !it.name.endsWith("역")) "${it.name}역" else it.name }
    return Spot(name?.let { "$it 근처" } ?: "선택한 위치", "", "pin", lat, lon)
}

/** Opens the card for a long-pressed spot. */
internal fun MapActivity.pinned(lat: Double, lon: Double) {
    thread {
        val around = runCatching { PlaceSearch.nearest(this, lat, lon) }.getOrDefault(emptyList())
        runOnUiThread { if (!isDestroyed) select(pinSpot(around, lat, lon)) }
    }
}
