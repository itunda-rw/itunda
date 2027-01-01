package rw.itunda.maps

import android.content.Context

/** The number of the building at a spot, saying whose number it is. Call off the main thread. */
object Address {
    fun line(context: Context, place: Spot): String? {
        // One that somebody has mapped, from a real sign or a resident, always wins.
        val real = PlaceSearch.nearest(context, place.lat, place.lon)
            .filter { it.street.firstOrNull()?.isDigit() == true }
            .map { it to PlaceSearch.meters(place.lat, place.lon, it.lat, it.lon) }
            .filter { it.second <= 12 }.minByOrNull { it.second }?.first
        if (real != null) return real.street
        val house = runCatching { Numbers.of(context)?.at(place.lat, place.lon) }.getOrNull() ?: return null
        return house.label() + " · " + t("itunda estimate, may differ from the number on the house", "igereranyo rya itunda, ishobora gutandukana n'iri ku nzu")
    }
}
