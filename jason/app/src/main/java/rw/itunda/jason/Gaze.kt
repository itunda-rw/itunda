package rw.itunda.jason

/**
 * On a video call, words that point at something he would have to see. Looking takes seconds, so
 * ordinary talk ("이번 주 어때?", "this week") must not set it off.
 */
private val POINTING = Regex(
    "이거|이건|이게|이것|이 ?옷|이 ?색|여기 ?봐|나 ?봐|나 ?어때|내 ?모습|내 ?옷|내 ?머리|보여\\??$|보이|보여 ?[?줘]|" +
        "\\bhow do i look\\b|\\blook(ing)? at\\b|\\b(can|do) you see\\b|\\bwhat do you see\\b|\\bsee this\\b|" +
        "\\bwhat am i (holding|wearing)\\b|\\b(what|how) about this\\b(?! (week|weekend|month|year|morning|afternoon|evening|time))|" +
        "\\b(what's|what is|whats) this\\b(?! (week|weekend|month|year|morning|afternoon|evening|time))|" +
        "\\bthis (one|color|colour|outfit|shirt|dress|jacket)\\b|\\b(do you )?like (this|my)\\b",
    RegexOption.IGNORE_CASE,
)

fun wantsEyes(words: String): Boolean = POINTING.containsMatchIn(words.trim())
