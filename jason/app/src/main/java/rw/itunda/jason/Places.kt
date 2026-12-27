package rw.itunda.jason

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** How long it takes to get somewhere, and what to take there. */
data class Place(val name: String, val travel: Int? = null, val items: List<String> = emptyList())

private val SPACES = Regex("\\s|\\b(the|my)\\b")
private fun compact(text: String) = text.lowercase().replace(SPACES, "")

/** The place an event is about, going by its title or location. The longest name that fits wins. */
fun placeFor(places: List<Place>, title: String, location: String? = null): Place? {
    val said = compact(title + " " + location.orEmpty())
    return places.filter { compact(it.name).length > 1 && compact(it.name) in said }.maxByOrNull { compact(it.name).length }
}

private val MINUTES = Regex("(?:약 |한 |about )?(?:(\\d{1,2}) ?(?:시간|hours?))? ?(?:(\\d{1,3}) ?(?:분|minutes?|mins?))?(?: ?(?:정도|쯤))?(?: ?(?:걸려|걸려요|걸림|야|이야))?")

/** An answer to "how long does it take?", such as "40분" or "about 1 hour". */
fun minutesIn(text: String): Int? {
    val match = MINUTES.matchEntire(text.trim().lowercase().trimEnd('.', '!')) ?: return null
    val total = (match.groupValues[1].toIntOrNull() ?: 0) * 60 + (match.groupValues[2].toIntOrNull() ?: 0)
    return total.takeIf { it in 1..600 }
}

/** What the person has taught Jason about the places they go. Stays on the phone. */
class Places(context: Context) {
    private val prefs = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    val all: List<Place>
        get() {
            val saved = JSONObject(prefs.getString("places", "{}")!!)
            return saved.keys().asSequence().map { name ->
                val p = saved.getJSONObject(name)
                val items = p.optJSONArray("items") ?: JSONArray()
                Place(name, if (p.has("travel")) p.getInt("travel") else null, List(items.length()) { items.getString(it) })
            }.toList()
        }

    fun forEvent(event: Event): Place? = placeFor(all, event.title, event.place)

    fun find(name: String): Place? = all.firstOrNull { compact(it.name) == compact(name) } ?: placeFor(all, name)

    private fun save(place: Place) {
        val saved = JSONObject(prefs.getString("places", "{}")!!)
        val p = JSONObject().put("items", JSONArray(place.items))
        place.travel?.let { p.put("travel", it) }
        saved.put(place.name, p)
        prefs.edit().putString("places", saved.toString()).commit()
    }

    private fun named(name: String) = all.firstOrNull { compact(it.name) == compact(name) } ?: Place(name.trim())

    fun travel(name: String, minutes: Int) = save(named(name).copy(travel = minutes.coerceIn(1, 600)))

    fun bring(name: String, item: String) {
        val place = named(name)
        if (item !in place.items) save(place.copy(items = (place.items + item).takeLast(10)))
    }

    fun clearItems(name: String) = save(named(name).copy(items = emptyList()))

    /** Does what was asked and says so. */
    fun handle(ask: PlaceAsk, korean: Boolean): String = when (ask) {
        is PlaceAsk.Travel -> {
            travel(ask.place, ask.minutes)
            if (korean) "알겠어, ${ask.place}까지 ${ask.minutes}분. 출발 시간 챙길게."
            else "Okay, ${ask.minutes} minutes to ${ask.place}. I'll tell you when to leave."
        }
        is PlaceAsk.Bring -> {
            bring(ask.place, ask.item)
            if (korean) "알겠어, ${ask.place} 갈 때 ${ask.item} 챙기라고 할게." else "Okay, I'll remind you to bring ${ask.item} to ${ask.place}."
        }
        is PlaceAsk.Items -> {
            val items = find(ask.place)?.items.orEmpty()
            if (items.isEmpty()) if (korean) "${ask.place} 준비물은 아직 없어." else "Nothing to bring to ${ask.place} yet."
            else (if (korean) "${ask.place} 준비물: " else "For ${ask.place}: ") + items.joinToString(", ")
        }
        is PlaceAsk.Clear -> {
            clearItems(ask.place)
            if (korean) "알겠어, ${ask.place} 준비물은 지웠어." else "Okay, I cleared what to bring to ${ask.place}."
        }
    }

    /** Added under an event in a briefing: when to leave and what to take. */
    fun note(event: Event, korean: Boolean): String {
        val place = forEvent(event) ?: return ""
        val leave = place.travel?.takeIf { !event.allDay }?.let { event.start.toLocalTime().minusMinutes(it.toLong()) }
        val parts = listOfNotNull(
            leave?.let { if (korean) "${koTime(it)} 출발" else "leave at ${clockText(it)}" },
            place.items.takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { if (korean) "챙길 것: $it" else "bring $it" },
        )
        return if (parts.isEmpty()) "" else " (${parts.joinToString(", ")})"
    }
}
