package rw.itunda.maps

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class Turning { Left, Right, BackLeft, BackRight, Around, Roundabout }

/**
 * Turn [at] so many metres along the way, onto [onto] (empty when the road has no name). [lat] and [lon] are the
 * junction, and [by] is something standing there that says which one it is.
 */
data class Turn(
    val kind: Turning, val at: Double, val onto: String, val lat: Double = 0.0, val lon: Double = 0.0, val by: String = "",
    /** The road being left, and the compass headings into and out of the junction. */
    val was: String = "", val before: Double = 0.0, val after: Double = 0.0,
    /** At a roundabout: which way out, counting from where it is entered. */
    val exit: Int = 0,
)

/**
 * A crossing of two-lane roads or a roundabout is drawn as several short corners. Those within [close] metres of
 * one another are said as the one turn they add up to, or not at all when they lead straight on along the same road.
 */
internal fun tidy(turns: List<Turn>, close: Double): List<Turn> {
    val out = ArrayList<Turn>()
    var i = 0
    while (i < turns.size) {
        var j = i
        // A roundabout is one instruction of its own and is never folded into its neighbours.
        while (turns[i].exit == 0 && j + 1 < turns.size && turns[j + 1].exit == 0 && turns[j + 1].at - turns[j].at < close && turns[j + 1].at - turns[i].at < close * 2.5) j++
        val first = turns[i]
        val last = turns[j]
        if (i == j) out.add(first) else {
            val kind = turnKind(first.before, last.after)
            when {
                kind != null -> out.add(first.copy(kind = kind, onto = last.onto, after = last.after))
                // A jog onto another road has to be said as it is.
                last.onto != first.was -> out.addAll(turns.subList(i, j + 1))
            }
        }
        i = j + 1
    }
    return out
}

/** Compass bearing in degrees from one point to the next, both as lat, lon millionths. */
internal fun bearing(a: Pair<Int, Int>, b: Pair<Int, Int>): Double =
    Math.toDegrees(atan2((b.second - a.second) * cos(Math.toRadians(a.first / 1e6)), (b.first - a.first).toDouble()))

/** What to call a change of heading; null when it is as good as straight on. */
internal fun turnKind(before: Double, after: Double): Turning? {
    val change = ((after - before + 540) % 360) - 180
    return when {
        abs(change) < 40 -> null
        abs(change) > 165 -> Turning.Around
        abs(change) > 130 -> if (change < 0) Turning.BackLeft else Turning.BackRight
        else -> if (change < 0) Turning.Left else Turning.Right
    }
}

private fun nth(n: Int) = "$n" + when {
    n % 100 in 11..13 -> "th"
    n % 10 == 1 -> "st"
    n % 10 == 2 -> "nd"
    n % 10 == 3 -> "rd"
    else -> "th"
}

fun turnWords(turn: Turn, rw: Boolean): String {
    val what = when (turn.kind) {
        Turning.Left -> if (rw) "kata ibumoso" else "turn left"
        Turning.Right -> if (rw) "kata iburyo" else "turn right"
        Turning.BackLeft -> if (rw) "kata cyane ibumoso" else "turn sharp left"
        Turning.BackRight -> if (rw) "kata cyane iburyo" else "turn sharp right"
        Turning.Around -> if (rw) "hindukira" else "turn around"
        Turning.Roundabout -> if (rw) "ku muzunguruko, sohokera ahantu ha ${turn.exit}" else "at the roundabout, take the ${nth(turn.exit)} exit"
    }
    val where = if (turn.by.isEmpty()) what else if (rw) "$what hafi ya ${turn.by}" else "$what by ${turn.by}"
    return when {
        turn.onto.isEmpty() -> where
        // The same road goes round the corner: saying "onto" would sound like a change of road.
        turn.onto == turn.was -> if (rw) "$where ugume kuri ${turn.onto}" else "$where to stay on ${turn.onto}"
        else -> if (rw) "$where, ${turn.onto}" else "$where onto ${turn.onto}"
    }
}

/** Metres rounded the way a person says them. */
private fun round(meters: Double) = if (meters < 100) (meters / 10).roundToInt() * 10 else (meters / 50).roundToInt() * 50

private const val OFF = 50.0

/** Follows someone along a way: what to show, what to say once, and when they have left it. */
class Guide(private val way: Way, how: By, private val rw: Boolean) {
    private val count = way.line.size / 2
    private val along = DoubleArray(count).also {
        for (i in 1 until count) it[i] = it[i - 1] + PlaceSearch.meters(way.line[i * 2 - 2], way.line[i * 2 - 1], way.line[i * 2], way.line[i * 2 + 1])
    }
    private val total = along.lastOrNull() ?: 0.0
    private val early = if (how == By.Walk) 100.0 else 300.0
    private val now = if (how == By.Walk) 20.0 else 50.0
    private val told = HashSet<Pair<Int, Boolean>>()
    private var astray = 0

    /** [gap] metres to [turn] (null for the destination); [left] and [seconds] to the end; [heading] of the road here. [at] metres done. */
    data class Step(
        val banner: String,
        val say: String? = null,
        val arrived: Boolean = false,
        val lost: Boolean = false,
        val turn: Turn? = null,
        val gap: Double = 0.0,
        val left: Double = 0.0,
        val seconds: Double = 0.0,
        val heading: Double = 0.0,
        val at: Double = 0.0,
        /** The turn that follows close behind the next one. */
        val then: Turn? = null,
    )

    /** The compass direction of the line where they are. */
    private fun heading(at: Double): Double {
        val i = (1 until count).firstOrNull { along[it] > at + 1 } ?: (count - 1)
        if (i < 1) return 0.0
        fun point(n: Int) = (way.line[n * 2] * 1e6).toInt() to (way.line[n * 2 + 1] * 1e6).toInt()
        return bearing(point(i - 1), point(i))
    }

    /** How far along the way the nearest point of it is, and how far from it they are. */
    private fun place(lat: Double, lon: Double): Pair<Double, Double> {
        val squeeze = cos(Math.toRadians(lat))
        var best = Double.MAX_VALUE
        var at = 0.0
        for (i in 0 until maxOf(count - 1, 1)) {
            val j = minOf(i + 1, count - 1)
            val ax = (way.line[i * 2 + 1] - lon) * 111_320 * squeeze
            val ay = (way.line[i * 2] - lat) * 111_320
            val dx = (way.line[j * 2 + 1] - lon) * 111_320 * squeeze - ax
            val dy = (way.line[j * 2] - lat) * 111_320 - ay
            val size = dx * dx + dy * dy
            val t = if (size == 0.0) 0.0 else (-(ax * dx + ay * dy) / size).coerceIn(0.0, 1.0)
            val away = hypot(ax + dx * t, ay + dy * t)
            if (away < best) {
                best = away
                at = along[i] + (along[j] - along[i]) * t
            }
        }
        return at to best
    }

    private var joined = false
    private var firstGap = -1.0

    /** Setting off from a house: not on the way yet is not the same as having left it, unless they go farther off. */
    private fun approach(lat: Double, lon: Double): Step? {
        val gap = PlaceSearch.meters(lat, lon, way.line[0], way.line[1])
        if (firstGap < 0) firstGap = gap
        if (gap > firstGap + 2 * OFF) return null
        val whither = towards(lat, lon, way.line[0], way.line[1], rw)
        val words = if (rw) "Genda ugere ku muhanda, $whither" else "Walk to the road, $whither"
        val say = if (told.add(-1 to true)) words else null
        return Step(distance(round(gap).toDouble()) + " · " + words, say, gap = round(gap).toDouble(), left = total + gap, seconds = way.seconds)
    }

    /** Off the road at the far end there is only the straight line to the door, and no path to stray from. */
    private fun onFoot(lat: Double, lon: Double, at: Double, away: Double): Step? {
        if (way.onFoot < 25) return null
        val endLat = way.line[count * 2 - 2]
        val endLon = way.line[count * 2 - 1]
        val gap = PlaceSearch.meters(lat, lon, endLat, endLon)
        // Still on the road short of the turning-off, or nowhere near the door. A short cut across to it is neither.
        if (gap > way.onFoot + OFF || at < total - way.onFoot - 20 && away <= OFF) return null
        if (gap < 20) return arrived()
        val whither = towards(lat, lon, endLat, endLon, rw)
        val words = if (rw) "N'amaguru, $whither" else "On foot, $whither"
        val say = if (told.add(-2 to true)) {
            if (rw) "Metero ${round(gap)} za nyuma ni n'amaguru, $whither." else "The last ${round(gap)} metres are on foot, to the $whither."
        } else null
        return Step(distance(round(gap).toDouble()) + " · " + words, say, gap = round(gap).toDouble(), left = gap, seconds = gap / 1.25, at = total - gap)
    }

    private fun arrived(): Step {
        val words = if (rw) "Urahageze." else "You've arrived."
        return Step(words, words, arrived = true)
    }

    /** One position. Three in a row away from the line and they have gone another way. */
    fun update(lat: Double, lon: Double): Step {
        val (at, away) = place(lat, lon)
        onFoot(lat, lon, at, away)?.let {
            joined = true
            astray = 0
            return it
        }
        if (away <= OFF) joined = true
        if (!joined && at < OFF) approach(lat, lon)?.let { return it }
        astray = if (away > OFF) astray + 1 else 0
        if (astray >= 3) {
            val words = if (rw) "Wavuye mu nzira. Ndashaka indi." else "You're off the route. Finding another way."
            return Step(words, words, lost = true)
        }
        val left = total - at
        if (left < 25 && away <= OFF) return arrived()
        val index = way.turns.indexOfFirst { it.at > at + 8 }
        val turn = way.turns.getOrNull(index)
        val gap = (turn?.at ?: total) - at
        val words = turn?.let { turnWords(it, rw) } ?: if (rw) "ugere aho ujya" else "arrive"
        val banner = distance(round(gap).toDouble()) + " · " + words
        var say: String? = null
        if (turn != null) {
            if (gap <= now) {
                if (told.add(index to true)) say = words
                told.add(index to false)
            } else if (gap <= early && told.add(index to false)) {
                say = if (rw) "Muri metero ${round(gap)}, $words." else "In ${round(gap)} metres, $words."
            }
        }
        val seconds = if (total > 0) way.seconds * (left / total) else 0.0
        return Step(
            banner, say, turn = turn, gap = round(gap).toDouble(), left = left, seconds = seconds, heading = heading(at), at = at,
            then = turn?.let { first -> way.turns.getOrNull(index + 1)?.takeIf { it.at - first.at < early } },
        )
    }
}
