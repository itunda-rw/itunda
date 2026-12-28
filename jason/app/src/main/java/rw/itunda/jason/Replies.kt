package rw.itunda.jason

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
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
fun koBrief(label: String, events: List<Event>, tasks: List<String>, note: (Event) -> String = { "" }): String = buildString {
    if (events.isEmpty()) appendLine("$label 일정은 없어.")
    else {
        appendLine("$label 일정 ${events.size}개야.")
        events.forEach {
            val time = if (it.allDay) "종일" else koTime(it.start.toLocalTime())
            appendLine("$time ${it.title}${note(it)}")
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
    치과까지 40분 걸려 · 치과 갈 때 보험증 챙겨 · 치과 준비물 뭐야
    치과 4시로 옮겨줘 · 내일 치과 취소해 줘 · 매일 7시에 깨워줘
    오늘 일정 · 내일 일정 · 이번 주 일정
    우유 사기 할 일에 추가해줘 · 할 일 뭐야 · 우유 사기 다 했어
    7시에 깨워줘 · 9시에 약 먹으라고 전화해 줘 · 1분 뒤에 전화해 줘
    알람 뭐 있어 · 알람 취소해 줘 · 일정 전에 전화해 줘 · 3분 타이머
    나 매운 거 못 먹어 기억해줘 · 나에 대해 뭐 알아
    아침 브리핑 7시 · 알림 꺼
    강남역 어디야 · 근처 카페 · 강남역까지 얼마나 걸려 · 서울역에서 강남역 가는 길 알려줘
    """.trimIndent()
} else {
    """
    Try saying:
    add dentist tomorrow at 3
    it takes 40 minutes to get to the dentist · bring my card to the dentist
    move dentist to 4 · cancel dentist tomorrow · wake me every day at 7
    today · tomorrow · this week
    add to my list: buy milk · my to-do list · I finished buy milk
    wake me at 7 · call me at 9 about medicine · call me in 1 minute
    my alarms · cancel my alarms · call me before meetings · 3 minute timer
    remember I can't eat spicy food · what do you know about me
    morning briefing at 7 · reminders off
    Where is Gangnam Station · Cafes near me · How long to Gangnam Station · Directions to City Hall from Seoul Station
    """.trimIndent()
}

/** The day's plan, as asked for in the chat. */
fun dayReply(manager: Manager, memory: Memory, korean: Boolean, tomorrow: Boolean): String {
    if (!korean) return "${if (tomorrow) "Tomorrow" else "Your day"}\n" + if (tomorrow) manager.evening() else manager.briefing()
    val day = LocalDate.now().plusDays(if (tomorrow) 1 else 0)
    val events = manager.events().filter { it.start.toLocalDate() == day }.sortedBy { it.start }
    return koBrief(if (tomorrow) "내일" else "오늘", events, memory.tasks) { manager.places.note(it, korean = true) }
}

/** What the phone and the model are doing, for "speed check". */
fun speedText(context: Context, loaded: Boolean, last: String): String {
    val info = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
    fun gb(bytes: Long) = "%.1f".format(Locale.US, bytes / 1e9)
    val saving = context.getSystemService(PowerManager::class.java).isPowerSaveMode
    return listOf(
        "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
        "Memory: ${gb(info.availMem)} GB free of ${gb(info.totalMem)} GB",
        "Battery saver: ${if (saving) "ON" else "off"}",
        if (loaded) "Free chat model: in memory" else "Free chat model: not loaded",
        last,
    ).joinToString("\n")
}

/** Changes to when and how he reminds. */
fun settingReply(manager: Manager, request: Quick, korean: Boolean): String {
    fun tr(en: String, ko: String) = if (korean) ko else en
    return when (request) {
        is Quick.Briefing -> {
            manager.prefs = if (request.morning) manager.prefs.copy(morning = request.time) else manager.prefs.copy(evening = request.time)
            val time = request.time.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", Locale.US))
            tr(
                "Okay, your ${if (request.morning) "morning" else "evening"} briefing is at $time.",
                "알겠어, ${if (request.morning) "아침" else "저녁"} 브리핑은 ${koTime(request.time)}에 할게.",
            )
        }
        is Quick.Lead -> {
            manager.prefs = manager.prefs.copy(leadMinutes = request.minutes.coerceIn(5, 240))
            tr("Okay, I'll remind you ${manager.prefs.leadMinutes} minutes before.", "알겠어, ${manager.prefs.leadMinutes}분 전에 알려줄게.")
        }
        is Quick.Ready -> {
            manager.prefs = manager.prefs.copy(readyMinutes = request.minutes)
            tr("Okay, ${request.minutes} minutes to get ready.", "알겠어, 준비 시간은 ${request.minutes}분.")
        }
        is Quick.Reminders -> {
            manager.enabled = request.on
            if (request.on) tr("Reminders are on.", "알림 켰어.") else tr("Reminders are off.", "알림 껐어.")
        }
        is Quick.CallBefore -> {
            manager.callBefore = request.on
            if (request.on) tr("Okay, I'll call before your events.", "알겠어, 일정 전에는 전화할게.")
            else tr("Okay, I'll just message.", "알겠어, 메시지만 보낼게.")
        }
        else -> ""
    }
}

private val CALL_FORMAT = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM h:mm a", java.util.Locale.US)

/** The calls booked, in their language. */
fun callList(calls: List<Call>, korean: Boolean): String = calls.joinToString("\n") {
    (if (it.daily) {
        if (korean) "매일 ${koTime(it.time.toLocalTime())}" else "Daily ${it.time.toLocalTime()}"
    } else if (korean) koDate(it.time) else it.time.format(CALL_FORMAT)) + if (it.about.isEmpty()) "" else " · ${it.about}"
}.ifEmpty { if (korean) "예약된 전화가 없어." else "No calls booked." }

/** What the model is told at the start of a chat. */
fun chatNotes(manager: Manager, memory: Memory, journal: Journal, call: String?): String = "Upcoming events:\n" +
    manager.upcoming().take(3).joinToString("\n") { "${it.start.toLocalDate()} ${it.line()}" }.ifEmpty { "none" } +
    "\nOpen to-dos:\n" + memory.tasks.take(3).joinToString("\n").ifEmpty { "none" } +
    "\nAbout the user:\n" + memory.facts.takeLast(3).joinToString("\n").ifEmpty { "nothing yet" } +
    "\nEarlier talk:\n" + journal.recent(java.time.LocalDateTime.now()).ifEmpty { "none" } + "\n" + scene(call)
