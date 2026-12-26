package rw.itunda.jason

import kotlin.math.abs

/** What the small, fast tools make of one moment of a video call. */
class Sight(
    /** Null when the camera is not facing them, so faces say nothing. */
    val face: Boolean?,
    val smile: Float,
    val eyesOpen: Float,
    /** A tiny grey version of the picture, to tell whether the scene changed. */
    val thumb: IntArray,
)

/** Something worth a remark. */
enum class Notice { SMILE, SLEEPY, AWAY, SHOWING }

private const val SETTLE = 5_000L
private const val BETWEEN = 25_000L
private const val MOVING = 10
private const val CHANGED = 30

/** How different two pictures are, ignoring the light getting brighter or darker. */
fun difference(a: IntArray, b: IntArray): Int {
    val shift = a.average() - b.average()
    return (a.indices.sumOf { abs(a[it] - b[it] - shift) } / a.size).toInt()
}

/**
 * Watches all the time so that Gemma, which is slow, does not have to. It speaks up rarely:
 * a remark every few seconds would be worse than none.
 */
class Scanner {
    private var started = -1L
    private var spoke = -BETWEEN
    private val last = mutableMapOf<Notice, Long>()
    private var previous: IntArray? = null
    private var usual: IntArray? = null
    private var stillSince = 0L
    private var smiling = -1L
    private var closed = -1L
    private var gone = -1L
    private var wasThere = false

    fun see(sight: Sight, now: Long): Notice? {
        if (started < 0) started = now
        val moved = previous?.let { difference(it, sight.thumb) >= MOVING } ?: true
        previous = sight.thumb
        if (moved) stillSince = now

        var showing = false
        if (now - stillSince >= 1_500) {
            val before = usual
            showing = before != null && difference(before, sight.thumb) > CHANGED
            // Whatever has held still is the new normal, said something about or not.
            usual = sight.thumb
        }

        val there = sight.face
        smiling = since(smiling, there == true && sight.smile > 0.8f, now)
        closed = since(closed, there == true && sight.eyesOpen < 0.2f, now)
        gone = since(gone, there == false && wasThere, now)
        if (there == true) wasThere = true
        if (there == null) wasThere = false

        if (now - started < SETTLE) return null
        return when {
            showing && may(Notice.SHOWING, now, 30_000) -> Notice.SHOWING
            held(smiling, now, 1_000) && may(Notice.SMILE, now, 90_000) -> Notice.SMILE
            held(closed, now, 3_000) && may(Notice.SLEEPY, now, 120_000) -> Notice.SLEEPY
            held(gone, now, 6_000) && may(Notice.AWAY, now, 120_000) -> Notice.AWAY
            else -> null
        }
    }

    private fun since(start: Long, on: Boolean, now: Long) = if (!on) -1L else if (start < 0) now else start

    private fun held(start: Long, now: Long, millis: Long) = start >= 0 && now - start >= millis

    private fun may(notice: Notice, now: Long, gap: Long): Boolean {
        if (now - spoke < BETWEEN || last[notice]?.let { now - it < gap } == true) return false
        spoke = now
        last[notice] = now
        return true
    }
}

/** The quick remarks. Showing him something is answered by Gemma, after a proper look. */
fun remark(notice: Notice, korean: Boolean): String? = when (notice) {
    Notice.SMILE -> if (korean) "어, 웃네? 좋은 일 있어?" else "Oh, you're smiling. Good news?"
    Notice.SLEEPY -> if (korean) "눈이 감기는데? 졸려?" else "Your eyes are closing. Sleepy?"
    Notice.AWAY -> if (korean) "어디 갔어?" else "Where did you go?"
    Notice.SHOWING -> null
}
