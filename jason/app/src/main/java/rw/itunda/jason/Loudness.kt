package rw.itunda.jason

import kotlin.math.sqrt

/** Compares how loud they are with how loud they usually are. It says nothing until it knows that. */
class Loudness {
    private var usual = 0f
    private var heard = 0

    fun of(speech: FloatArray): String? {
        if (speech.isEmpty()) return null
        var sum = 0f
        for (sample in speech) sum += sample * sample
        val level = sqrt(sum / speech.size)
        val tone = when {
            heard < 3 -> null
            level < usual * 0.45f -> "speaking much more quietly than usual"
            level > usual * 2.2f -> "speaking much louder than usual"
            else -> null
        }
        heard++
        usual += (level - usual) / minOf(heard, 8)
        return tone
    }
}
