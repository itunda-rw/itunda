package rw.itunda.maps

/**
 * The ways an address someone typed or pasted can be read: the number with its street or village, and then what it
 * is said to be in. "No. 12, Amahoro village, Remera" is how the map itself writes one, so it must read it back.
 */
object AddressText {
    /** [within] names areas; when they are only a guess at where the address ends, [must] they be right. */
    data class Reading(val main: String, val within: List<String>, val must: Boolean)

    private val FILLER = Regex("(?i)\\b(no\\.?|number|nimero|umudugudu wa|umudugudu)(?=\\s|\\d|$)")
    private val NUMBER = Regex("\\d+(-\\d+)?")
    private val GENERIC = setOf("village", "cell", "sector", "district", "umurenge", "akagari", "akarere", "wa", "ka", "rwanda")

    fun readings(query: String): List<Reading> {
        // After the dot is what the card says about the number, not part of it.
        var parts = query.substringBefore('·').split(',').map { FILLER.replace(it, " ").trim() }.filter { it.isNotEmpty() }
        if (parts.size > 1 && NUMBER.matches(parts[0])) parts = listOf(parts[0] + " " + parts[1]) + parts.drop(2)
        val main = parts.firstOrNull() ?: return emptyList()
        val whole = Reading(main, parts.drop(1), false)
        if (parts.size > 1) return listOf(whole)
        // With no commas, the last words may be the sector or district: the longest address first.
        val said = main.split(Regex("\\s+"))
        return listOf(whole) + (said.size - 1 downTo 2).map { Reading(said.take(it).joinToString(" "), said.drop(it), true) }
    }

    /** Whether every area named is one of those in [address], a place's full address. */
    fun isWithin(address: String, within: List<String>): Boolean {
        val areas = words(address).joinToString(" ", " ", " ")
        val named = within.map { part -> words(part).filter { it !in GENERIC }.joinToString(" ") }.filter { it.isNotEmpty() }
        return named.all { " $it " in areas }
    }
}
