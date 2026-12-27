package rw.itunda.jason

import java.time.Duration
import java.time.LocalDateTime

/*
 * What a person says without being asked: hello, goodbye, breaking a silence. Plain code, so it is
 * said at once and never makes anything up.
 */

/** The next thing with a time, if it is within [hours]. */
fun nextEvent(now: LocalDateTime, events: List<Event>, hours: Long = 24): Event? =
    events.filter { !it.allDay && it.start > now && it.start <= now.plusHours(hours) }.minByOrNull { it.start }

private fun inWords(now: LocalDateTime, event: Event, korean: Boolean): String {
    val minutes = (Duration.between(now, event.start).seconds + 59) / 60
    return when {
        minutes < 60 -> if (korean) "${minutes}분 뒤에" else "in $minutes minutes"
        event.start.toLocalDate() == now.toLocalDate() ->
            if (korean) "${koTime(event.start.toLocalTime())}에" else "at ${clockText(event.start.toLocalTime())}"
        else -> if (korean) "내일 ${koTime(event.start.toLocalTime())}에" else "tomorrow at ${clockText(event.start.toLocalTime())}"
    }
}

/** How he picks up, mentioning what is about to happen. */
fun greetingText(now: LocalDateTime, events: List<Event>, korean: Boolean): String {
    val hello = when {
        now.hour < 5 -> if (korean) "여보세요? 이 시간까지 안 잤어?" else "Hello? You're still up?"
        now.hour < 11 -> if (korean) "여보세요? 좋은 아침!" else "Hello? Good morning!"
        else -> if (korean) "여보세요? 응, 나야." else "Hey, it's me."
    }
    val soon = nextEvent(now, events, hours = 3) ?: return hello
    return hello + if (korean) " 참, ${inWords(now, soon, true)} ${soon.title} 있는 거 알지?"
    else " By the way, you have ${soon.title} ${inWords(now, soon, false)}."
}

/** Said once when neither has spoken for a while. */
fun lullText(now: LocalDateTime, events: List<Event>, tasks: List<String>, korean: Boolean): String {
    nextEvent(now, events, hours = 12)?.let {
        return if (korean) "듣고 있어. ${it.title} 준비는 잘 돼가?" else "Still here. All set for ${it.title}?"
    }
    tasks.firstOrNull()?.let {
        return if (korean) "듣고 있어. 참, '$it' 아직 남았더라." else "Still here. By the way, \"$it\" is still on your list."
    }
    return if (korean) "듣고 있어. 오늘 하루는 어땠어?" else "Still here. How has your day been?"
}

fun goodbyeText(now: LocalDateTime, korean: Boolean): String =
    if (now.hour >= 22 || now.hour < 4) {
        if (korean) "응, 잘 자!" else "Okay, sleep well!"
    } else if (korean) "응, 또 전화해!" else "Okay, talk soon!"

/** The answer to "what's next?". */
fun nextText(now: LocalDateTime, events: List<Event>, korean: Boolean, travel: (Event) -> Int? = { null }): String {
    val next = nextEvent(now, events) ?: return if (korean) "하루 안에 잡힌 일정은 없어." else "Nothing in the next day."
    val leave = travel(next)?.let { next.start.minusMinutes(it.toLong()) }?.takeIf { it > now }?.toLocalTime()
    return if (korean) {
        "다음은 ${next.title}, ${inWords(now, next, true).removeSuffix("에")}야." + (leave?.let { " ${koTime(it)}에 나가면 돼." } ?: "")
    } else "Next is ${next.title}, ${inWords(now, next, false)}." + (leave?.let { " Leave at ${clockText(it)}." } ?: "")
}
