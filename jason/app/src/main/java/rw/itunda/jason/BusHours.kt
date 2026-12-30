package rw.itunda.jason

import java.time.LocalDateTime

private const val DAY = 24 * 60 * 60
private const val SOONEST = 60 * 60 // longer than this before the first bus counts as not running
private const val UNKNOWN_GAP = 30 // minutes, for routes listed with no interval

/** One day's service from the route's end: minutes between buses (and in rush hour), first and last departure. */
data class Span(val every: Int, val peak: Int, val first: Int, val last: Int)

/** Hours in each direction, each a weekday, a Saturday and a holiday; null on a day it does not run. */
data class Hours(val up: List<Span?>, val down: List<Span?>) {
    /**
     * Seconds to wait at a stop reached at [time], [along] seconds of riding from where that direction starts.
     * Half the interval while it runs, the time to the first bus just before, null when there is none.
     */
    fun wait(time: LocalDateTime, along: Double, back: Boolean): Double? {
        val spans = if (back) down else up
        val now = time.toLocalTime().toSecondOfDay()
        // Yesterday's service first: its last buses run past midnight.
        for (ago in 1 downTo 0) {
            val span = spans[dayType(time.toLocalDate().minusDays(ago.toLong()))] ?: continue
            val since = now + ago * DAY - along
            val first = span.first * 60
            val last = span.last * 60 + if (span.last < span.first) DAY else 0
            if (since > last) continue
            if (since < first) {
                if (first - since <= SOONEST) return first - since
                continue
            }
            val rush = ago == 0 && (time.hour in 7..8 || time.hour in 17..19)
            val every = if (rush && span.peak > 0) span.peak else span.every
            return (if (every > 0) every else UNKNOWN_GAP) * 30.0
        }
        return null
    }
}

/** "weekday;saturday;holiday" as tools/busroutes.py writes it. */
internal fun spans(text: String): List<Span?> = text.split(';').map { day ->
    if (day.isEmpty()) null else day.split(',').map(String::toInt).let { Span(it[0], it[1], it[2], it[3]) }
}
