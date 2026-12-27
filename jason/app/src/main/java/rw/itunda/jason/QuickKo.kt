package rw.itunda.jason

import java.time.LocalTime

/* The same requests as Quick.kt, the way they are said in Korean. */

private const val PLEASE = "(?:\\s*(?:해)?\\s*(?:줘|줄래|주라|주세요|놔|둬|봐))?"
private val HELP = Regex("(?:너 )?(?:뭐|뭘|무엇을) ?(?:할 수 있|해 ?줄 수 있).{0,6}|도움말|사용법.{0,6}")
private val TASKS = Regex("(?:내 |남은 |오늘 )?(?:할 ?일)(?: ?목록| ?리스트)?(?:은|이)?(?: ?(?:뭐야|뭐지|뭐 ?있어|뭐 ?남았어|알려$PLEASE|보여$PLEASE))?|뭐 ?해야 ?(?:돼|해|하지)")
private val ADD_TASK = listOf(
    Regex("(?:할 ?일)(?: ?목록| ?리스트)?(?:에)? ?(?:추가|등록)$PLEASE\\s*[:,]?\\s+(.+)"),
    Regex("(.+?)\\s*(?:을|를)?\\s*(?:할 ?일)(?: ?목록| ?리스트)?(?:에|로)?\\s*(?:추가|등록|넣어|적어)$PLEASE"),
)
private val REMOVE_TASK = Regex("(.+?)\\s*(?:을|를)?\\s*(?:할 ?일)(?: ?목록| ?리스트)?에서\\s*(?:지워|삭제|빼)$PLEASE")
private val DONE_KO = Regex("(.+?)\\s*(?:은|는|을|를)?\\s*(?:다 ?했어|끝냈어|완료(?:했어)?|다 ?함)(?:요)?")
private val REMEMBER_KO = Regex("(.+?)\\s*(?:거 |것 |걸 )?(?:꼭 )?기억(?:해)$PLEASE")
private val FORGET = Regex("(.+?)\\s*(?:은|는|을|를|건|거)?\\s*(?:잊어|잊어버려)$PLEASE")
private val WEEK = Regex("(?:이번 ?주|일주일)(?: ?(?:일정|스케줄))?(?: ?(?:뭐야|뭐 ?있어|알려$PLEASE|보여$PLEASE))?")
private val TODAY_KO = Regex("(오늘|내일)(?: ?(?:일정|스케줄))(?:은|이)?(?: ?(?:뭐야|뭐지|뭐 ?있어|어때|알려$PLEASE|보여$PLEASE))?|(오늘|내일) ?뭐 ?있(?:어|지|니)|(?:내 )?(?:일정|스케줄)(?: ?(?:알려|보여)$PLEASE)")
private val REMINDERS = Regex("(?:일정 )?알림(?:을)? ?(꺼|끄|켜)$PLEASE")
private val BRIEFING_KO = Regex("(아침|저녁) ?브리핑(?:은|을)? .*시.*")
private val LEAD_KO = Regex("(?:일정|약속|회의) ?(?:하기 )?(\\d{1,3}) ?분 ?전에 ?알려$PLEASE")
private val WAKE = Regex(".*(?:깨워$PLEASE|알람(?: ?(?:을)?)? ?(?:맞춰|설정|켜)?$PLEASE)")
private val NEXT = Regex("(?:내 )?다음 (?:일정|약속)(?:은|이)?(?: ?(?:뭐야|뭐지|뭐 ?있어|언제야|알려$PLEASE))?")
private val CALL_IN = Regex("(\\d{1,3}) ?분 ?(?:뒤|후)에? ?(?:전화$PLEASE|깨워$PLEASE)")
private val CALL = Regex("(.*?)\\s*전화$PLEASE")
private val CALLS = Regex("(?:내 )?(?:알람|전화)(?: ?목록)?(?:은|이)?(?: ?(?:뭐야|뭐 ?있어|알려$PLEASE|보여$PLEASE))?")
private val CANCEL_CALLS = Regex("(?:내 )?(?:모든 )?(?:알람|전화)(?: ?예약)?(?:을|를)? ?(?:다 )?(?:취소|꺼|지워|삭제)$PLEASE")
private val CALL_BEFORE = Regex("(?:일정|약속|회의) ?(?:하기 )?전에(?:는)? ?전화(하지 ?마)?$PLEASE(?:라)?")
private val CANCEL_EVENT = Regex("(.+?)\\s*(?:은|는|을|를)?\\s*(?:취소|삭제)\\s*(?:해\\s*(?:줘|줄래|주세요|라)?|줘)")
private const val TARGET = "((?:(?:오늘|내일|모레|[월화수목금토일]요일)\\s*)?(?:(?:오전|오후|아침|낮|저녁|밤)\\s*)?(?:\\d{1,2}|열두|열한|열|한|두|세|네|다섯|여섯|일곱|여덟|아홉)\\s*시(?:\\s*반|\\s*\\d{1,2}\\s*분)?|오늘|내일|모레|[월화수목금토일]요일)"
private val MOVE_EVENT = Regex("(.+?)(?:을|를)?\\s+$TARGET\\s*(?:으로|로)\\s*(?:옮겨|바꿔|변경해|변경|미뤄|당겨)$PLEASE")
private val ADD_EVENT = Regex("(.*?)\\s*(?:추가|등록|잡아|넣어)$PLEASE")
private val TELL = Regex("(.+?)\\s*알려$PLEASE")
/** "약 먹으라고" names the thing "약 먹기". */
private val TO_DO = Regex("(?:으)?라고$")
private val PLAN_NOUN = Regex(".*(?:회의|미팅|약속|수업|병원|치과|예약|면접|발표|점심|저녁 식사)")
private val NOT_NOW = Regex("취소|삭제|어제|못 |안 ?돼|말자|였|했|하지 ?마")
private val DAY_WORD = Regex("오늘|내일 ?모레|내일|모레|[월화수목금토일]요일")

private fun day(text: String) = when {
    "모레" in text -> "dayafter"
    "내일" in text -> "tomorrow"
    "오늘" in text -> "today"
    else -> Regex("([월화수목금토일])요일").find(text)?.let {
        listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")["월화수목금토일".indexOf(it.groupValues[1])]
    } ?: ""
}

/** What is left of a sentence once the day, the time and the calendar words are taken out. */
private fun title(text: String): String = text
    .replace(DAY_WORD, " ")
    .replace(TIME_KO, " ")
    .replace(Regex("(?:^|\\s)(?:에|에는|까지)(?=\\s|$)"), " ")
    .replace(Regex("(?:캘린더|달력)(?:에)?|(?:일정|스케줄)(?:에|으로|을|를)?\\s*$"), " ")
    .replace(Regex("\\s+"), " ").trim()
    .removeSuffix("을").removeSuffix("를").trim()

private fun event(said: String, words: String): Quick? {
    val time = timeIn(words) ?: return null
    return Quick.Event(title(words).ifEmpty { "일정" }, day(said), time)
}

/** [text] has no closing punctuation; [question] says whether it had a question mark. */
internal fun quickKo(text: String, question: Boolean): Quick? {
    if (HELP.matches(text)) return Quick.Help
    if (CALLS.matches(text)) return Quick.Calls
    if (CANCEL_CALLS.matches(text)) return Quick.CancelCalls
    CALL_BEFORE.matchEntire(text)?.let { return Quick.CallBefore(it.groupValues[1].isEmpty()) }
    CALL_IN.matchEntire(text)?.let { return Quick.CallIn(it.groupValues[1].toInt()) }
    REMOVE_TASK.matchEntire(text)?.let { return Quick.Done(it.groupValues[1]) }
    if (TASKS.matches(text)) return Quick.Tasks
    ADD_TASK.firstNotNullOfOrNull { it.matchEntire(text) }?.let { return Quick.AddTask(it.groupValues[1]) }
    if (WEEK.matches(text)) return Quick.Week
    if (NEXT.matches(text)) return Quick.Next
    TODAY_KO.matchEntire(text)?.let { return if ("내일" in text) Quick.Tomorrow else Quick.Today }
    REMINDERS.matchEntire(text)?.let { return Quick.Reminders(it.groupValues[1] == "켜") }
    LEAD_KO.matchEntire(text)?.let { return Quick.Lead(it.groupValues[1].toInt()) }
    if (BRIEFING_KO.matches(text)) {
        val morning = text.startsWith("아침")
        val time = timeIn(text.substringAfter("브리핑")) ?: return null
        return Quick.Briefing(morning, LocalTime.of(time.hour % 12 + if (morning) 0 else 12, time.minute))
    }
    // What to remember may well be something they cannot or did not do.
    REMEMBER_KO.matchEntire(text)?.let { return Quick.Remember(it.groupValues[1]) }
    FORGET.matchEntire(text)?.let { return Quick.Forget(it.groupValues[1]) }
    if (!question) {
        MOVE_EVENT.matchEntire(text)?.destructured?.let { (what, to) ->
            return Quick.Move(title(what), day(what), day(to), timeIn(to))
        }
        CANCEL_EVENT.matchEntire(text)?.let { return Quick.Cancel(title(it.groupValues[1]), day(it.groupValues[1])) }
    }
    if (!question) DONE_KO.matchEntire(text)?.let { return Quick.Done(it.groupValues[1]) }
    if (question || NOT_NOW.containsMatchIn(text)) return null
    if (WAKE.matches(text) && "타이머" !in text) {
        val time = timeIn(text) ?: return null
        val said = Regex("오전|오후|아침|낮|저녁|밤").containsMatchIn(text)
        // "7시에 깨워줘" means the morning; a bare "7시 알람" could be either.
        return when {
            said -> Quick.Alarm(time.hour, time.minute, day(text))
            "깨워" in text -> Quick.Alarm(time.hour % 12, time.minute, day(text))
            else -> null
        }
    }
    CALL.matchEntire(text)?.let {
        val words = it.groupValues[1]
        val time = timeIn(words) ?: return null
        return Quick.Alarm(time.hour, time.minute, day(text), title(words.replace(Regex("(?:으)?라고\\s*$"), "기")))
    }
    ADD_EVENT.matchEntire(text)?.let { return event(text, it.groupValues[1]) }
    TELL.matchEntire(text)?.let { return event(text, it.groupValues[1].replace(TO_DO, "기")) }
    if (PLAN_NOUN.matches(text) && day(text).isNotEmpty()) return event(text, text)
    return null
}
