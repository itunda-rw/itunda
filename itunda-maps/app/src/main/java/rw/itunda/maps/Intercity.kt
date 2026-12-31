package rw.itunda.maps

import android.content.Context

/** A bus between towns, as far as it can be told without a list of the lines: where to board, and about what it costs. */
data class Intercity(val from: Spot?, val to: Spot?, val meters: Double, val fare: Int)

/** Shorter than this and it is a town ride, not a journey between towns. */
private const val JOURNEY = 15_000.0

/** A bus park farther off than this is no help. */
private const val REACH = 30_000.0

/** Null for a short way, one inside Kigali, or one no road leads to. Call off the main thread. */
fun intercity(context: Context, start: Pair<Double, Double>, end: Spot): Intercity? {
    if (Fares.inKigali(start.first, start.second) && Fares.inKigali(end.lat, end.lon)) return null
    if (PlaceSearch.meters(start.first, start.second, end.lat, end.lon) < JOURNEY) return null
    val road = MapStore.router(context)?.route(start.first, start.second, end.lat, end.lon, By.Drive) ?: return null
    val parks = PlaceSearch.terminals(context)
    fun park(lat: Double, lon: Double) = parks.minByOrNull { PlaceSearch.meters(lat, lon, it.lat, it.lon) }
        ?.takeIf { PlaceSearch.meters(lat, lon, it.lat, it.lon) <= REACH }
    return Intercity(park(start.first, start.second), park(end.lat, end.lon), road.meters, Fares.intercityBus(road.meters))
}
