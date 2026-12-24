package rw.itunda.jason

/** People text in short pieces. These split what Jason writes, and find what he is answering. */

private const val MOST = 5
private val ENDS = Regex("(?<=[.!?。！？~…])\\s+")
private val LISTED = Regex("^\\s*([-•*]|\\d{1,2}([:.)]| ?(AM|PM|시)))", RegexOption.IGNORE_CASE)

/** One bubble per sentence or line, except that a list stays together under its heading. */
fun bubbles(text: String): List<String> {
    val out = mutableListOf<String>()
    var listing = false
    for (line in text.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
        if (LISTED.containsMatchIn(line) && out.isNotEmpty()) {
            out[out.lastIndex] = out.last() + "\n" + line
            listing = true
        } else {
            out += if (LISTED.containsMatchIn(line)) listOf(line) else line.split(ENDS)
            listing = false
        }
    }
    if (out.size <= MOST) return out
    // Too many would feel like spam, so the tail goes out as one.
    return out.take(MOST - 1) + out.drop(MOST - 1).joinToString(if (listing) "\n" else " ")
}

private val ASKS = Regex("([?？]|(까|까요|나요|니|래|래요|어때|어때요|뭐야|뭐예요))[\\s?？.!~ㅋㅎ]*$")

/**
 * The part of what was just sent that a reply should quote: the question, when there was more than
 * one thing to answer. Null when it is obvious what he is answering.
 */
fun pointOf(sent: List<String>): String? {
    val parts = sent.flatMap { bubbles(it) }
    if (parts.size < 2) return null
    return parts.lastOrNull { ASKS.containsMatchIn(it) }
}

/**
 * How far into a reply that is still being written can be said aloud. The first piece may end at a
 * comma, so that he starts talking without waiting for a whole sentence.
 */
fun speakableEnd(text: String, spoken: Int): Int {
    val sentence = text.indexOfLast { it in ".!?。！？\n" } + 1
    if (spoken > 0 || sentence > 0) return sentence
    val pause = text.indexOfLast { it in ",，~…" } + 1
    return if (pause >= 3) pause else 0
}
