package rw.itunda.maps

/** A link any phone can open, and that this map reads back when it is pasted or shared to it. */
fun spotLink(lat: Double, lon: Double) = "https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=18/$lat/$lon"

/**
 * A place as it is sent to someone: name, number and area, landmark, how to find it, link, each said once. [line] is the
 * number's line on the card, which for a number itunda worked out ends in a note after "·".
 */
fun sharedPlace(name: String, line: String?, street: String, area: String, near: String, link: String, find: String = ""): String {
    val number = line?.substringBefore(" · ")
    val said = number?.let { if (line.contains(" · ")) it + t(" (estimated number)", " (nimero igereranyijwe)") else it }
    // The number's line names the street, or for a village number the village, so only the area follows it.
    val rest = if (number == null) listOf(street, area).filter { it.isNotEmpty() }.joinToString(", ") else area
    return listOfNotNull(name.takeIf { it != number && it != rest }, said, rest, near, findLine(find), link).filter { it.isNotEmpty() }.joinToString("\n")
}

/** What someone waiting is sent from the road: where one is going, when one expects to be there, where one is now. */
fun onTheWay(to: String, at: String, lat: Double, lon: Double): String = listOf(
    t("I'm on my way to $to.", "Ndi mu nzira ngana $to."),
    t("I should arrive about $at (Rwanda time).", "Nzahagera nko saa $at (isaha yo mu Rwanda)."),
    t("Where I am now: ", "Aho ndi ubu: ") + spotLink(lat, lon),
).joinToString("\n")
