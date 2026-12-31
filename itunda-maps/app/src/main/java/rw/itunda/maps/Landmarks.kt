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

/** Within this of a house, a landmark still helps someone find it. */
private const val BY_THE_HOUSE = 150.0

/** What to tell a moto driver a spot is near: the best known thing standing by it, and how far. */
internal fun nearby(around: List<Spot>, lat: Double, lon: Double): Pair<String, Double>? =
    around.filter { it.kind in LANDMARKS && it.name != kindName(it.kind) }
        .map { it to PlaceSearch.meters(lat, lon, it.lat, it.lon) }.filter { it.second in 5.0..BY_THE_HOUSE }
        // Every step down the list is worth forty metres: a petrol station a little farther beats a small hotel.
        .minByOrNull { it.second + 40 * LANDMARKS.indexOf(it.first.kind) }
        ?.let { it.first.name to it.second }

/** "Near Kimironko Market (80 m)"; empty where nothing well known stands close. Off the main thread. */
fun nearWords(context: Context, lat: Double, lon: Double): String = runCatching {
    nearby(PlaceSearch.surveyed(context, lat, lon, 0.0015), lat, lon)?.let { (name, far) ->
        t("Near $name", "Hafi ya $name") + " (${distance(far)})"
    }
}.getOrNull().orEmpty()

/**
 * The same way with its corners named. Only places mapped in OpenStreetMap are used: a listing that is off by
 * a street would send someone the wrong way. Call off the main thread.
 */
fun Way.withLandmarks(context: Context): Way = Way(
    meters, seconds, line,
    turns.map { turn -> turn.copy(by = runCatching { landmark(PlaceSearch.surveyed(context, turn.lat, turn.lon), turn.lat, turn.lon) }.getOrDefault("")) },
    unpaved, onFoot,
)
