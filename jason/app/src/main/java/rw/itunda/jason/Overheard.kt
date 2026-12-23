package rw.itunda.jason

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** A plan somebody made out loud, such as "let's meet tomorrow at 3". */
data class SpokenPlan(val title: String, val start: LocalDateTime)

private val NAME = Regex("^\\s*(?:(?:hey|hi|okay|ok)[, ]+)?(?:jason|제이슨아|제이슨|재이슨)(?![a-z])[,.!? ]*", RegexOption.IGNORE_CASE)
private val NAMED = Regex("\\bjason\\b|제이슨|재이슨", RegexOption.IGNORE_CASE)

/** "Jason, what's on today?" becomes "what's on today?". */
fun withoutName(text: String): String = text.replace(NAME, "").ifBlank { text }

fun saysName(text: String): Boolean = NAMED.containsMatchIn(text)

private val NOT_A_PLAN = Regex(
    "\\b(can't|cannot|not|don't|won't|cancel|cancelled|canceled|yesterday|was|were)\\b|취소|어제|못 |안 돼|안돼|말자|였|했",
)
private val MEANT = listOf(
    Regex("\\blunch\\b") to "Lunch", Regex("\\bdinner\\b") to "Dinner", Regex("\\bcoffee\\b") to "Coffee",
    Regex("\\bappointment\\b") to "Appointment", Regex("\\bmeeting\\b") to "Meeting", Regex("\\bcall\\b") to "Call",
    Regex("\\b(let's meet|let us meet|meet you|meet me|see you)\\b") to "Meet up",
    Regex("점심") to "점심 약속", Regex("저녁 ?(먹|약속|식사)") to "저녁 약속", Regex("커피") to "커피 약속",
    Regex("회의|미팅") to "회의", Regex("통화") to "통화", Regex("보자|봐요|뵐게|뵙|만나|만날|약속") to "약속",
)

private const val NUMBER = "\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve"
private val TIME_EN = Regex("\\bat ($NUMBER)(?::(\\d\\d))?(?![\\d:])\\s*(a\\.?m\\.?|p\\.?m\\.?)?")
private val TIME_KO = Regex("(오전|오후|아침|낮|저녁|밤)?\\s*(\\d{1,2}|열두|열한|열|한|두|세|네|다섯|여섯|일곱|여덟|아홉)\\s*시(?!간)\\s*(반|(\\d{1,2})\\s*분)?")
private val ENGLISH = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
private val KOREAN = listOf("한", "두", "세", "네", "다섯", "여섯", "일곱", "여덟", "아홉", "열", "열한", "열두")
private val KOREAN_DAYS = listOf("월요일", "화요일", "수요일", "목요일", "금요일", "토요일", "일요일")

internal fun dayIn(text: String, today: LocalDate): LocalDate? {
    if ("모레" in text || "day after tomorrow" in text) return today.plusDays(2)
    if ("내일" in text || "tomorrow" in text) return today.plusDays(1)
    if ("오늘" in text || Regex("\\b(today|tonight)\\b").containsMatchIn(text)) return today
    val weekday = DayOfWeek.values().firstOrNull {
        it.name.lowercase() in text || KOREAN_DAYS[it.value - 1] in text
    } ?: return null
    return today.plusDays(((weekday.value - today.dayOfWeek.value + 7) % 7).toLong())
}

internal fun timeIn(text: String): LocalTime? {
    var hour: Int
    var minute = 0
    var afternoon: Boolean? = null
    val korean = TIME_KO.find(text)
    if (korean != null) {
        val (part, number, half, minutes) = korean.destructured
        hour = number.toIntOrNull() ?: (KOREAN.indexOf(number) + 1)
        minute = if (half == "반") 30 else minutes.toIntOrNull() ?: 0
        if (part == "오전" || part == "아침") afternoon = false
        else if (part.isNotEmpty()) afternoon = true
    } else {
        val (number, minutes, half) = TIME_EN.find(text)?.destructured ?: return null
        hour = number.toIntOrNull() ?: (ENGLISH.indexOf(number) + 1)
        minute = minutes.toIntOrNull() ?: 0
        if (half.isNotEmpty()) afternoon = half.startsWith("p")
        else if ("tonight" in text) afternoon = true
    }
    if (hour !in 0..23 || minute !in 0..59) return null
    // With no am or pm, 1 to 7 means afternoon or evening.
    if (hour <= 12) hour = hour % 12 + if (afternoon ?: (hour == 12 || hour in 1..7)) 12 else 0
    return LocalTime.of(hour, minute)
}

/** Needs all three: something people do together, a day and a time. Otherwise Jason stays quiet. */
fun planIn(said: String, now: LocalDateTime): SpokenPlan? {
    val text = said.lowercase().replace('’', '\'')
    if (NOT_A_PLAN.containsMatchIn(text)) return null
    val title = MEANT.firstOrNull { it.first.containsMatchIn(text) }?.second ?: return null
    val time = timeIn(text) ?: return null
    var day = dayIn(text, now.toLocalDate()) ?: return null
    // "Friday at 3", said on Friday after 3, means next week.
    val weekday = DayOfWeek.values().any { it.name.lowercase() in text || KOREAN_DAYS[it.value - 1] in text }
    if (weekday && day.atTime(time) <= now) day = day.plusWeeks(1)
    val start = day.atTime(time)
    return if (start > now) SpokenPlan(title, start) else null
}

private val ABOUT_ME = listOf(
    Regex("(?:i (?:really )?(?:like|love|hate|enjoy|prefer|don't like|can't eat|work (?:at|in|as)|live in)|i'm allergic to|i am allergic to) (?!(?:it|that|this|them|you|to)\\b).{2,60}"),
    Regex("my (?:name|birthday|wife|husband|girlfriend|boyfriend|mom|mother|dad|father|son|daughter|boss|job|favorite [a-z]+)(?:'s [a-z]+)? is .{2,60}"),
    Regex("(?:나는|난|저는|전) .{1,40}(?:좋아해|좋아해요|좋아합니다|싫어해|싫어해요|싫어합니다|못 먹어|못 먹어요|살아|살아요|일해|일해요)"),
    Regex("(?:내|제) (?:이름|생일|직업|아내|남편|여자친구|남자친구|엄마|아빠)(?:은|는) .{1,40}"),
)

/** Something worth knowing about the person, said in their own words. Questions don't count. */
fun factIn(said: String): String? {
    val text = said.trim().replace('’', '\'')
    if (text.endsWith("?") || text.endsWith("？")) return null
    val clean = text.trimEnd('.', '!', '。')
    return clean.takeIf { ABOUT_ME.any { it.matches(clean.lowercase()) } }
}

/**
 * Decides whether words heard through the microphone are for Jason. He answers when he is on
 * screen, called by name, or in the middle of a conversation. Otherwise he only steps in for a
 * plan, and not too often.
 */
class Attention {
    sealed interface Verdict {
        data class Answer(val words: String) : Verdict
        data class StepIn(val plan: SpokenPlan) : Verdict
        data object StayQuiet : Verdict
    }

    private var talkingUntil = 0L
    private var steppedInAt: Long? = null

    /** Keeps the conversation open so that a follow-up needs no name. */
    fun engaged(millis: Long) {
        talkingUntil = millis + FOLLOW_UP
    }

    fun judge(text: String, onScreen: Boolean, millis: Long, now: LocalDateTime): Verdict {
        if (onScreen || saysName(text) || millis < talkingUntil) {
            engaged(millis)
            return Verdict.Answer(withoutName(text))
        }
        val plan = planIn(text, now) ?: return Verdict.StayQuiet
        if (steppedInAt?.let { millis - it < BETWEEN_STEP_INS } == true) return Verdict.StayQuiet
        steppedInAt = millis
        engaged(millis)
        return Verdict.StepIn(plan)
    }

    private companion object {
        const val FOLLOW_UP = 30_000L
        const val BETWEEN_STEP_INS = 120_000L
    }
}
