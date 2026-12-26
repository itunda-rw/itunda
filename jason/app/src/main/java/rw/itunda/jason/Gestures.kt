package rw.itunda.jason

import kotlin.math.abs

private const val SWING = 7f
private const val WINDOW = 1_600L

/** Tells a nod or a shake of the head from how it turns over a second or two, in degrees. */
class Gestures {
    private class Pose(val at: Long, val pitch: Float, val yaw: Float)
    private val poses = ArrayDeque<Pose>()

    /** True for a nod, false for a shake, null for neither. */
    fun see(pitch: Float, yaw: Float, now: Long): Boolean? {
        poses.addLast(Pose(now, pitch, yaw))
        while (now - poses.first().at > WINDOW) poses.removeFirst()
        val ups = poses.map { it.pitch }
        val sides = poses.map { it.yaw }
        // There and back, mostly in one direction only: a single glance away is neither.
        val answer = when {
            swings(ups) >= 2 && spread(sides) < spread(ups) * 0.7f -> true
            swings(sides) >= 2 && spread(ups) < spread(sides) * 0.7f -> false
            else -> null
        }
        if (answer != null) poses.clear()
        return answer
    }

    fun clear() = poses.clear()

    private fun spread(values: List<Float>) = values.max() - values.min()

    /** How many clear moves one way or the other, ignoring jitter. */
    private fun swings(values: List<Float>): Int {
        var from = values.first()
        var heading = 0
        var count = 0
        for (value in values) {
            val step = value - from
            if (abs(step) >= SWING && (heading == 0 || step > 0 != heading > 0)) {
                heading = if (step > 0) 1 else -1
                count++
                from = value
            } else if (heading != 0 && step > 0 == heading > 0) {
                from = value
            }
        }
        return count
    }
}
