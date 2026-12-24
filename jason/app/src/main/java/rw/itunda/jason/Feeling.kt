package rw.itunda.jason

/** How Jason shows that he got it: a face, a pose and something popping up beside him. */
data class Feeling(val expr: String, val mode: String, val emoji: String)

/** The first match wins, so the things that need care come before the cheerful ones. */
private val FEELINGS = listOf(
    "합격|성공|끝냈|축하|passed|promot|congrat|i did it|finally finished" to Feeling("Grin", "Jump", "🎉"),
    "아파|아프|두통|머리 ?(가 )?아|감기|headache|\\bsick\\b|\\bhurts?\\b" to Feeling("Sad", "Stand", "🤒"),
    "피곤|졸려|못 ?잤|잠 ?(을|이)|\\btired\\b|sleep|exhausted" to Feeling("Sad", "Stand", "💤"),
    "슬프|슬퍼|속상|우울|혼났|힘들|힘드|아쉽|떨어졌|\\bsad\\b|upset|lonely|failed|\\bsorry\\b" to Feeling("Sad", "Stand", "💧"),
    "긴장|떨려|걱정|불안|nervous|worried|stress" to Feeling("Surprised", "Stand", "💦"),
    "^안녕|좋은 아침|^(hi|hello|hey)\\b|good morning" to Feeling("Smile", "Wave", "👋"),
    "고마|감사|사랑|thank|\\blove\\b" to Feeling("Wink", "Stand", "💗"),
    "노래|음악|\\bmusic\\b|\\bsong\\b" to Feeling("Grin", "Rock", "🎵"),
    "발표|시험|면접|presentation|\\bexam\\b|interview|화이팅|good luck" to Feeling("Smile", "Stand", "💪"),
    "회의|미팅|일정|meeting|schedule|calendar" to Feeling("Calm", "Stand", "📅"),
    "커피|coffee" to Feeling("Smile", "Stand", "☕"),
    "밥|점심|저녁 ?먹|맛있|배고|lunch|dinner|hungry|\\bfood\\b" to Feeling("Grin", "Stand", "🍜"),
    "영화|movie" to Feeling("Smile", "Stand", "🎬"),
    "(^| )비 ?(가|와|올|오)|\\brain" to Feeling("Surprised", "Stand", "☔"),
    "산책|\\bwalk" to Feeling("Smile", "Stand", "🌿"),
    "ㅋㅋ|ㅎㅎ|haha|재밌|신나|행복|좋았|\\bhappy\\b|\\bgreat\\b|awesome|\\bfunny\\b" to Feeling("Laugh", "Stand", "✨"),
    "헉|대박|진짜\\?|정말\\?|\\bwow\\b|\\breally\\?" to Feeling("Surprised", "Stand", "❗"),
).map { Regex(it.first) to it.second }

fun feelingOf(text: String): Feeling? {
    val words = text.lowercase().trim()
    return FEELINGS.firstOrNull { it.first.containsMatchIn(words) }?.second
}
