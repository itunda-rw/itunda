package rw.itunda.maps

/*
 * What people actually type, beyond a place's exact name: a kind of place and an area ("pharmacy Kimironko",
 * "banki i Remera"), a street written short ("KN 5 Ave"), a name with its area, words in another order, and
 * spellings off by a letter. All of it works on the list of places on the phone.
 */

private val HEALTH = setOf("hospital", "clinic", "doctors")
private val MONEY = setOf("bank", "atm")
private val FOOD = setOf("restaurant", "fast_food")
private val SHOPS = setOf("supermarket", "convenience", "mall", "department_store", "shop")
private val SCHOOLS = setOf("school", "university", "college")
private val OFFICES = setOf("government", "townhall")

/** An office asked for by its level is one whose name says that level, and it may well be farther than a shop. */
private val LEVELS: Map<String, List<String>> = buildMap {
    fun level(names: List<String>, words: String) = words.split(",").forEach { put(it.trim(), names) }
    level(listOf("sector", "umurenge"), "sector office, ibiro by umurenge, umurenge office")
    level(listOf("district", "akarere"), "district office, ibiro by akarere, akarere office")
    level(listOf("cell", "akagari", "kagari"), "cell office, ibiro by akagari, akagari office")
}

/** The words for a kind of place, in English, Kinyarwanda and French, with accents left off. */
private val SAID: Map<String, Set<String>> = buildMap {
    fun say(kinds: Set<String>, words: String) = words.split(",").forEach { put(it.trim(), kinds) }
    say(setOf("pharmacy"), "pharmacy, pharmacies, farumasi, farumasiya, amafarumasi, pharmacie")
    say(HEALTH, "hospital, hospitals, ibitaro, hopital, clinic, ivuriro, amavuriro, hopitaux, dispensaire, dispanseri, poste de sante, health centre, health center, ikigo nderabuzima")
    say(MONEY, "bank, banks, banki, amabanki, banque, banques, atm")
    say(setOf("money_transfer"), "mobile money, momo, money agent")
    say(FOOD, "restaurant, restaurants, resitora, amaresitora, aho barira, food")
    say(setOf("cafe"), "cafe, cafes, coffee, kafe")
    say(setOf("bar"), "bar, bars, akabari, utubari")
    say(setOf("fuel"), "fuel, fuel station, petrol, petrol station, gas station, essence, lisansi, sitasiyo")
    say(setOf("marketplace"), "market, markets, isoko, amasoko, marche")
    say(SHOPS, "shop, shops, supermarket, iduka, amaduka, boutique")
    say(SCHOOLS, "school, schools, ishuri, amashuri, ecole, ecoles, university, kaminuza")
    say(setOf("place_of_worship"), "church, mosque, urusengero, insengero, eglises, kiliziya, umusigiti, eglise")
    say(setOf("police"), "police, polisi")
    say(setOf("hotel", "guest_house"), "hotel, hotels, hoteli, amahoteli, icumbi, amacumbi, guest house, lodge")
    say(setOf("bus_stop"), "bus stop, bus park, bus station, gare")
    say(setOf("motorcycle_taxi"), "moto, moto stand, abamotari")
    say(OFFICES, "government office, ibiro bya leta, mairie, " + LEVELS.keys.joinToString(", "))
    say(setOf("post_office"), "post office, posta, iposita, poste")
    say(setOf("diplomatic"), "embassy, embassies, ambasade, ambassade")
    say(setOf("aerodrome"), "airport, aeroport, ikibuga cy indege")
}

/** Words that only join the others: "near", "in", "hafi ya", "mu". */
private val JOINING = setOf("near", "nearby", "in", "at", "around", "of", "the", "hafi", "ya", "mu", "i", "kuri", "muri", "a", "de", "pres", "me", "wa", "ka", "rya", "cya", "bya", "za", "by")

/** Places that name an area one can search around. */
private val AREAS = setOf("suburb", "neighbourhood", "quarter", "town", "city", "sector", "village", "cell", "hamlet", "residential", "locality", "marketplace")

private val SHORT = mapOf("rd" to "road", "ave" to "avenue", "av" to "avenue", "st" to "street", "str" to "street", "blvd" to "boulevard")

private val KIGALI = -1.9500 to 30.0600

/** What was typed as separate plain words, with short street words written out. */
internal fun words(query: String): List<String> = java.text.Normalizer.normalize(query.lowercase(), java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.map { SHORT[it] ?: it }

private val CODE = Regex("^(kn|kk|kg)(\\d+)(street|road|avenue|boulevard)?$")

/** The answers found by understanding the words; [sure] when they should come before plain name matches. */
internal class Understood(val spots: List<Spot>, val sure: Boolean, val around: Spot? = null, val kinds: Set<String>? = null)

/**
 * [areas] are sectors and the like that the places list does not hold. [near] is where the person is; when that
 * is unknown or outside Rwanda, distances are reckoned from Kigali.
 */
internal fun understand(places: List<Spot>, areas: List<Spot>, query: String, near: Pair<Double, Double>?, limit: Int = 20): Understood {
    val none = Understood(emptyList(), false)
    val typed = words(query)
    if (typed.isEmpty()) return none
    val from = near?.takeIf { it.first in -2.9..-1.0 && it.second in 28.8..31.0 } ?: KIGALI
    fun meters(to: Spot, at: Pair<Double, Double> = from) = PlaceSearch.meters(at.first, at.second, to.lat, to.lon)
    fun names(spot: Spot) = PlaceSearch.plain(spot.name) to PlaceSearch.plain(spot.english)

    // A street's number must match exactly: KN 5 is not KN 50.
    CODE.find(typed.joinToString(""))?.destructured?.let { (letters, number, type) ->
        val streets = places.filter { it.kind == "street" }.mapNotNull { spot ->
            val found = CODE.find(PlaceSearch.plain(spot.name))?.destructured ?: return@mapNotNull null
            val (l, n, t) = found
            if (l == letters && n == number) spot to (type.isEmpty() || t == type) else null
        }
        // "KN 5 Road" typed for what is signed "KN 5 Avenue" is still found, after any that is a road.
        val ordered = streets.sortedWith(compareBy({ !it.second }, { meters(it.first) })).map { it.first }.distinctBy { it.name }
        if (ordered.isNotEmpty()) return Understood(ordered.take(limit), true)
    }

    fun area(said: List<String>): Spot? {
        val wanted = said.joinToString("")
        if (wanted.length < 3) return null
        fun called(spot: Spot) = names(spot).let { it.first == wanted || it.second == wanted }
        return (places.filter { it.kind in AREAS && called(it) } + areas.filter(::called)).minByOrNull { meters(it) }
    }

    fun around(at: Spot, those: List<Spot>, within: Double = 4_000.0) = those
        .map { it to meters(it, at.lat to at.lon) }.filter { it.second <= within }.sortedBy { it.second }.map { it.first }

    // A kind of place, alone or with an area: the longest run of words that names a kind.
    for (size in minOf(3, typed.size) downTo 1) for (start in 0..typed.size - size) {
        val said = typed.subList(start, start + size).joinToString(" ")
        val kinds = SAID[said] ?: continue
        val rest = typed.filterIndexed { i, word -> i !in start until start + size && word !in JOINING }
        val level = LEVELS[said]
        val those = places.filter { spot -> spot.kind in kinds && (level == null || names(spot).let { (a, b) -> level.any { it in a || it in b } }) }
        if (rest.isEmpty()) return Understood(those.sortedBy { meters(it) }.take(limit), true, kinds = kinds)
        val there = area(rest) ?: continue
        val found = around(there, those, if (level == null) 4_000.0 else 12_000.0)
        if (found.isNotEmpty()) return Understood(found.take(limit), true, there, kinds)
    }

    val meant = typed.filter { it !in JOINING }
    // A name, then the area it is in: "BPR Kimironko".
    for (cut in 1 until meant.size) {
        val there = area(meant.drop(cut)) ?: continue
        val found = around(there, places.filter { spot -> names(spot).let { (a, b) -> meant.take(cut).all { it in a || it in b } } })
        if (found.isNotEmpty()) return Understood(found.take(limit), true, there)
    }

    // The same words in any order.
    if (meant.size > 1) {
        val all = places.filter { spot -> names(spot).let { (a, b) -> meant.all { it in a || it in b } } }
        if (all.isNotEmpty()) return Understood(all.sortedBy { meters(it) }.take(limit), false)
    }

    // Kinyarwanda speakers write l and r for one another; past that, a letter or two wrong.
    val wanted = meant.joinToString("")
    if (wanted.length < 4) return none
    val folded = wanted.replace('l', 'r')
    val spare = if (wanted.length >= 8) 2 else 1
    val close = (places + areas).mapNotNull { spot ->
        val (a, b) = names(spot)
        val x = a.replace('l', 'r')
        val y = b.replace('l', 'r')
        val off = when {
            x == folded || y == folded -> 0
            x.startsWith(folded) || y.startsWith(folded) -> 1
            // Numbers are never guessed at.
            wanted.any { it.isDigit() } -> return@mapNotNull null
            else -> minOf(edits(folded, x, spare), edits(folded, y, spare)).takeIf { it <= spare }?.plus(1) ?: return@mapNotNull null
        }
        spot to off
    }
    return Understood(close.sortedWith(compareBy({ it.second }, { it.first.kind == "umudugudu" }, { meters(it.first) })).map { it.first }.take(limit), false)
}

/** Letters to add, drop, change or swap to turn one word into the other; more than [most] is as good as any. */
internal fun edits(a: String, b: String, most: Int): Int {
    if (kotlin.math.abs(a.length - b.length) > most) return most + 1
    var before = IntArray(b.length + 1)
    var last = IntArray(b.length + 1) { it }
    var now = IntArray(b.length + 1)
    for (i in 1..a.length) {
        now[0] = i
        var least = i
        for (j in 1..b.length) {
            var cost = minOf(last[j] + 1, now[j - 1] + 1, last[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) cost = minOf(cost, before[j - 2] + 1)
            now[j] = cost
            least = minOf(least, cost)
        }
        if (least > most) return most + 1
        val spare = before
        before = last
        last = now
        now = spare
    }
    return last[b.length]
}
