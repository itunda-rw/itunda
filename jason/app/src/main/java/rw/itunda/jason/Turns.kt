package rw.itunda.jason

/** The judgements people make without thinking when they take turns talking. */

private val TRAILING = Regex(
    "(는데|은데|인데|니까|아서|어서|해서|지만|거든|하고|했고|있고|없고|하면|다가|그리고|그래서|그런데|근데|그러니까|,)$|" +
        "\\b(and|but|so|because|or|like|if|when|then|the|to|um|uh)$",
)

/** Whether they are probably only pausing, so he should wait for the rest. */
fun unfinished(words: String): Boolean {
    if (words.trimEnd().endsWith("?")) return false
    return TRAILING.containsMatchIn(words.lowercase().trim().trimEnd('.', '。', '!', '…', '~'))
}

private fun letters(words: String) = words.lowercase().filter { it.isLetterOrDigit() }

/** Whether the microphone has only picked up what Jason himself was saying. */
fun isEcho(heard: String, saying: String): Boolean {
    val mine = letters(saying)
    val theirs = letters(heard)
    if (theirs.length < 2 || mine.isEmpty()) return false
    val pairs = theirs.windowed(2)
    return pairs.count { it in mine } >= pairs.size * 0.7
}

private val NODS = setOf(
    "응", "어", "네", "음", "아", "그래", "그렇구나", "그렇군", "ㅇㅇ", "응응", "네네", "오", "와", "아하",
    "yeah", "yes", "uhhuh", "mm", "mhm", "hmm", "okay", "ok", "right", "wow", "isee",
)

/** "응", "mhm": showing they are listening, not asking for the floor. */
fun isNod(words: String) = letters(words) in NODS

private val STOPS = setOf("잠깐", "잠깐만", "잠시만", "그만", "조용", "조용히해", "stop", "wait", "holdon", "bequiet", "shush")

/** Only asking him to stop talking. */
fun isStop(words: String) = letters(words) in STOPS
