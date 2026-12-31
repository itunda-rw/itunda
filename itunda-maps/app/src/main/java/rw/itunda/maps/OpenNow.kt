package rw.itunda.maps

private val DAYS = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
private val SPAN = Regex("""(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})""")
private val RULE = Regex("""^((?:Mo|Tu|We|Th|Fr|Sa|Su)(?:\s*[-,]\s*(?:Mo|Tu|We|Th|Fr|Sa|Su))*)?\s*(.+)$""")

/** "Mo-Fr,Su" as the set of days, Monday being 0. */
private fun days(words: String): Set<Int> = words.split(',').flatMap { part ->
    val ends = part.split('-').map { DAYS.indexOf(it.trim()) }
    val first = ends.first()
    val last = ends.last()
    if (first <= last) (first..last).toList() else (first..6) + (0..last)
}.toSet()

/**
 * Whether a place with OpenStreetMap's [hours] is open on [day] (0 is Monday) at [minute] of it. Null when the
 * hours are written in a way this does not read (holidays, months, sunset): better to say nothing than to guess.
 */
fun openNow(hours: String, day: Int, minute: Int): Boolean? {
    if (hours.trim() == "24/7") return true
    val week = arrayOfNulls<List<IntRange>>(7)
    for (rule in hours.split(';').map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("PH") }) {
        val (which, rest) = RULE.matchEntire(rule)?.destructured ?: return null
        val spans = if (rest == "off" || rest == "closed") {
            emptyList()
        } else {
            rest.split(',').map { piece ->
                val (h1, m1, h2, m2) = SPAN.matchEntire(piece.trim())?.destructured ?: return null
                val from = h1.toInt() * 60 + m1.toInt()
                var to = h2.toInt() * 60 + m2.toInt()
                if (to <= from) to += 24 * 60 // past midnight
                from until to
            }
        }
        (if (which.isEmpty()) (0..6).toSet() else days(which)).forEach { week[it] = spans }
    }
    if (week.all { it == null }) return null
    // A night that began yesterday may still be going on.
    return week[day].orEmpty().any { minute in it } || week[(day + 6) % 7].orEmpty().any { minute + 24 * 60 in it }
}
