package rw.itunda.jason

/** How Jason shows that he got it: which drawing of him to show and what pops up beside him. */
data class Feeling(val pose: String, val emoji: String)

/** The first match wins, so the things that need care come before the cheerful ones. */
private val FEELINGS = listOf(
    "합격|성공|끝냈|축하|passed|promot|congrat|i did it|finally finished" to Feeling("party", "🎉"),
    "아[파프픈팠플]|두통|감기|headache|\\bsick\\b|\\bhurts?\\b" to Feeling("worried", "🤒"),
    "졸려|잘 ?자[요.!~]*$|sleepy|good ?night" to Feeling("sleep", "💤"),
    "피곤|못 ?잤|잠 ?(을|이)|\\btired\\b|sleep|exhausted" to Feeling("worried", "💤"),
    "미안|죄송|\\bsorry\\b" to Feeling("sorry", "🙏"),
    "못 ?했|못 ?알아|couldn'?t|can'?t do|not able" to Feeling("bow", "💦"),
    "슬프|슬퍼|속상|우울|혼났|떨어졌|\\bsad\\b|upset|lonely|failed" to Feeling("wipe", "💧"),
    "힘들|힘드|아쉽" to Feeling("cry", "💧"),
    "긴장|떨려|걱정|불안|nervous|worried|stress" to Feeling("worried", "💦"),
    "^안녕|좋은 아침|^(hi|hello|hey)\\b|good morning" to Feeling("wave", "👋"),
    "사랑|좋아해|\\blove\\b" to Feeling("love", "💗"),
    "고마|감사|thank" to Feeling("blush", "💗"),
    "노래|음악|\\bmusic\\b|\\bsong\\b" to Feeling("excited", "🎵"),
    "발표|시험|면접|presentation|\\bexam\\b|interview|화이팅|good luck" to Feeling("wink", "💪"),
    "커피|coffee" to Feeling("blush", "☕"),
    "밥|점심|저녁 ?먹|맛있|배고|lunch|dinner|hungry|\\bfood\\b" to Feeling("blush", "🍜"),
    "영화|movie" to Feeling("excited", "🎬"),
    "(^| )비 ?(가|와|올|오)|\\brain" to Feeling("surprised", "☔"),
    "산책|\\bwalk" to Feeling("wave", "🌿"),
    "ㅋㅋ|ㅎㅎ|haha|재밌|신나|행복|좋았|\\bhappy\\b|\\bgreat\\b|awesome|\\bfunny\\b" to Feeling("joke", "✨"),
    "헉|대박|진짜\\?|정말\\?|\\bwow\\b|\\breally\\?" to Feeling("surprised", "❗"),
).map { Regex(it.first) to it.second }

fun feelingOf(text: String): Feeling? {
    val words = text.lowercase().trim()
    return FEELINGS.firstOrNull { it.first.containsMatchIn(words) }?.second
}
