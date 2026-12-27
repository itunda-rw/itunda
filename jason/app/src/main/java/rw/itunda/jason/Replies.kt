package rw.itunda.jason

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

/* Jason's fixed replies that need more than one line of wording. */

private val KO_DAY = listOf("월", "화", "수", "목", "금", "토", "일")

fun koTime(time: LocalTime): String =
    (if (time.hour < 12) "오전" else "오후") + " ${(time.hour + 11) % 12 + 1}시" + (if (time.minute > 0) " ${time.minute}분" else "")

fun koDate(at: LocalDateTime): String = "${at.monthValue}월 ${at.dayOfMonth}일(${KO_DAY[at.dayOfWeek.value - 1]}) ${koTime(at.toLocalTime())}"

/** A day's plan, or several days', in Korean. */
fun koBrief(label: String, events: List<Event>, tasks: List<String>): String = buildString {
    if (events.isEmpty()) appendLine("$label 일정은 없어.")
    else {
        appendLine("$label 일정 ${events.size}개야.")
        events.forEach {
            val time = if (it.allDay) "종일" else koTime(it.start.toLocalTime())
            appendLine("$time ${it.title}")
        }
    }
    if (tasks.isNotEmpty()) appendLine("할 일: ${tasks.take(5).joinToString(", ")}")
}.trim()

fun weekBrief(today: LocalDate, events: List<Event>, korean: Boolean): String {
    if (events.isEmpty()) return if (korean) "앞으로 7일 동안 일정이 없어." else "Nothing in the next 7 days."
    return events.sortedBy { it.start }.joinToString("\n") {
        val date = it.start.toLocalDate()
        val day = if (korean) "${date.monthValue}/${date.dayOfMonth}(${KO_DAY[date.dayOfWeek.value - 1]})"
        else date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { c -> c.titlecase(Locale.US) } + " ${date.dayOfMonth}"
        "$day ${it.line()}"
    }
}

/** What to say to get things done, since there are no buttons for it. */
fun help(korean: Boolean): String = if (korean) {
    """
    이렇게 말해 봐.
    내일 3시 치과 일정 추가해줘
    오늘 일정 · 내일 일정 · 이번 주 일정
    우유 사기 할 일에 추가해줘 · 할 일 뭐야 · 우유 사기 다 했어
    7시에 깨워줘 · 9시에 약 먹으라고 전화해 줘 · 1분 뒤에 전화해 줘
    알람 뭐 있어 · 알람 취소해 줘 · 일정 전에 전화해 줘 · 3분 타이머
    나 매운 거 못 먹어 기억해줘 · 나에 대해 뭐 알아
    아침 브리핑 7시 · 알림 꺼
    """.trimIndent()
} else {
    """
    Try saying:
    add dentist tomorrow at 3
    today · tomorrow · this week
    add to my list: buy milk · my to-do list · I finished buy milk
    wake me at 7 · call me at 9 about medicine · call me in 1 minute
    my alarms · cancel my alarms · call me before meetings · 3 minute timer
    remember I can't eat spicy food · what do you know about me
    morning briefing at 7 · reminders off
    """.trimIndent()
}
