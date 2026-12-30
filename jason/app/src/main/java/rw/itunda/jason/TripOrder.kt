package rw.itunda.jason

/** How they like the ways there put in order, as Korean map apps offer it. */
enum class TripOrder(val words: String, private val by: Comparator<Trip>) {
    Best("최적", compareBy { it.door }),
    FewChanges("최소 환승", compareBy<Trip> { it.rides.size }.thenBy { it.door }),
    LittleWalking("최소 도보", compareBy<Trip> { it.walkTo + it.walkFrom }.thenBy { it.door });

    fun sorted(trips: List<Trip>) = trips.sortedWith(by)
}
