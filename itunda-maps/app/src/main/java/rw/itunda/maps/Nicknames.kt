package rw.itunda.maps

/*
 * What a spot is called in the street, which is often not what is signed. "Kwa" means "at so-and-so's place".
 * The list is from walking interviews in central Kigali: Ngabonziza and Rosendal, "Reclaimed narratives"
 * (2026), https://doi.org/10.1177/17506980261433393
 */
internal object Nicknames {
    private val KNOWN = mapOf(
        "peyaje" to "KN 3 Road",
        "kuri mirongwine" to "KN 2 Avenue",
        "umuhanda wo kwa rubangura" to "KN 2 Street",
        "umuhanda wo kwa makuza" to "KN 48 Street",
        "kwa makuza" to "KN 48 Street",
        "umuhanda wo kwa ibingira" to "KN 22 Street",
        "kwa kanti" to "Kandt House Museum",
        "diplomate" to "Kigali Serena Hotel",
        "dipolomate" to "Kigali Serena Hotel",
        "disenkejwiye" to "Marriott",
    )

    private val AT = listOf("kwa ", "chez ", "kuri ", "ku ")

    private fun tidy(typed: String) = typed.lowercase().trim().replace(Regex("\\s+"), " ")

    /** The signed name of what was typed, when it is one of the nicknames on record. */
    fun official(typed: String): String? = KNOWN[tidy(typed)]

    /** "kwa Lando" or "ku Sonatubes" without the word for "at": the map may know the spot by the name alone. */
    fun bare(typed: String): String? {
        val said = tidy(typed)
        return AT.firstOrNull { said.startsWith(it) }?.let { said.removePrefix(it) }?.takeIf { it.length >= 3 }
    }
}
