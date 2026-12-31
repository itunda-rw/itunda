package rw.itunda.maps

import android.content.Context

/** What people here give directions by, the easiest to see first. */
private val LANDMARKS = listOf(
    "fuel", "marketplace", "hospital", "bank", "police", "place_of_worship", "university", "school", "mall", "supermarket", "government", "hotel",
)

/** A corner is only named after something this close to it, in metres. */
private const val AT_THE_CORNER = 45.0

/** The name to give a junction, from what stands around it; empty when nothing there is worth saying. */
internal fun landmark(around: List<Spot>, lat: Double, lon: Double): String =
    around.filter { it.kind in LANDMARKS && PlaceSearch.meters(lat, lon, it.lat, it.lon) <= AT_THE_CORNER }
        .minWithOrNull(compareBy<Spot> { LANDMARKS.indexOf(it.kind) }.thenBy { PlaceSearch.meters(lat, lon, it.lat, it.lon) })
        ?.name.orEmpty()

/**
 * The same way with its corners named. Only places mapped in OpenStreetMap are used: a listing that is off by
 * a street would send someone the wrong way. Call off the main thread.
 */
fun Way.withLandmarks(context: Context): Way = Way(
    meters, seconds, line,
    turns.map { turn -> turn.copy(by = runCatching { landmark(PlaceSearch.surveyed(context, turn.lat, turn.lon), turn.lat, turn.lon) }.getOrDefault("")) },
    unpaved, onFoot,
)
