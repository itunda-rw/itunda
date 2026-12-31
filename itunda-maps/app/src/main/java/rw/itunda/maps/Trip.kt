package rw.itunda.maps

/** This way and then [next]: one line, with the second's turns counted on from where the first ends. */
fun Way.then(next: Way): Way = Way(
    meters + next.meters,
    seconds + next.seconds,
    line + next.line,
    turns + next.turns.map { it.copy(at = it.at + meters) },
    unpaved + next.unpaved,
    next.onFoot,
)

/** A way from one point to another, by way of [via] when there is a stop to make. Null if either half cannot be found. */
fun Router.trip(from: Pair<Double, Double>, via: Spot?, to: Spot, how: By, prefer: Prefer): Way? {
    if (via == null) return route(from.first, from.second, to.lat, to.lon, how, prefer)
    val first = route(from.first, from.second, via.lat, via.lon, how, prefer) ?: return null
    return route(via.lat, via.lon, to.lat, to.lon, how, prefer)?.let(first::then)
}
