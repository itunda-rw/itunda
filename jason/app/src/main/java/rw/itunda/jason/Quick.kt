package rw.itunda.jason

import java.time.LocalTime

/**
 * Requests simple enough to understand with plain code, so they are instant and never depend on
 * the model. Anything unclear returns null and goes to the model.
 */
sealed interface Quick {
    data class Timer(val seconds: Int) : Quick
    /** Jason calls at this time. [day] is as for [Event]; [about] is what to remind them of. */
    data class Alarm(val hour: Int, val minute: Int, val day: String = "", val about: String = "", val daily: Boolean = false) : Quick
    /** Take a calendar event off. [words] names it; [day] is as for [Event]. */
    data class Cancel(val words: String, val day: String) : Quick
    /** Move one to [newDay] and/or [time]. Whichever is missing stays as it is. */
    data class Move(val words: String, val day: String, val newDay: String, val time: LocalTime?) : Quick
    data class CallIn(val minutes: Int) : Quick
    data class CallBefore(val on: Boolean) : Quick
    data object Calls : Quick
    data class Places(val ask: PlaceAsk) : Quick
    data class Ready(val minutes: Int) : Quick
    data object CancelCalls : Quick
    data object Today : Quick
    data object Next : Quick
    /** Empty [query] just opens the map. */
    data class Map(val query: String) : Quick
    data class Route(val ask: RouteAsk) : Quick
    data class Nearby(val what: Around) : Quick
    data object Tomorrow : Quick
    data object Speed : Quick
    /** [day] is "today", "tomorrow", "dayafter", a weekday name, or empty for the next such time. */
    data class Event(val title: String, val day: String, val time: LocalTime) : Quick
    data class Remember(val fact: String) : Quick
    data class AddTask(val task: String) : Quick
    data class Done(val words: String) : Quick
    data object Tasks : Quick
    data object Week : Quick
    data object Help : Quick
    data class Forget(val words: String) : Quick
    data class Briefing(val morning: Boolean, val time: LocalTime) : Quick
    data class Lead(val minutes: Int) : Quick
    data class Reminders(val on: Boolean) : Quick
    data object Learned : Quick
    data object ForgetLast : Quick
    data object ForgetChats : Quick
}

private val NOT_A_REQUEST = Regex("\\b(cancel|stop|delete|remove|don't|dont|not)\\b|취소|삭제|하지")
private val AMOUNT = "(\\d{1,4})\\s*-?\\s*(hours?|hrs?|minutes?|mins?|seconds?|secs?|시간|분|초)"
private val TIMER_EN = Regex("(?:please )?(?:(?:set|start) (?:a |an )?)?(?:timer (?:for )?((?:$AMOUNT(?: and )?\\s*)+)|((?:$AMOUNT\\s*)+) timer)(?: please)?")
private val TIMER_KO = Regex("((?:$AMOUNT\\s*)+)\\s*타이머.{0,8}")
private val ALARM = Regex("(?:please )?(?:(?:set )?(?:an |the )?alarm (?:for|at)|(wake me(?: up)?) at) (\\d{1,2})(?::(\\d\\d))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?(?: please)?")
private val CALL_IN = Regex("(?:please )?(?:call me|wake me(?: up)?) in (\\d{1,3}) ?(?:minutes?|mins?)(?: please)?")
private val CALL_AT = Regex("(?:please )?call me (?:(today|tomorrow) )?at (\\d{1,2})(?::(\\d\\d))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?(?: (today|tomorrow))?(?: (?:to|about) (.+))?")
private val DAY = Regex("(?:what(?:'s| is) (?:on )?|brief me(?: on| for)? ?|(?:show (?:me )?)?my schedule(?: for)? ?)?(today|tomorrow)?(?:'s schedule)?")
private val DAY_KO = Regex("(오늘|내일)\\s*(일정|스케줄).{0,8}")

private const val CLOCK = "(\\d{1,2})(?::(\\d\\d))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?"
private const val DAYS = "today|tomorrow|(?:on )?(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)"
private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
private val EVENT = words("(?:please )?(?:add|schedule|book|put|i have|remind me to) (?:(?:a|an) )?(.+?)(?: ($DAYS))? at $CLOCK(?: ($DAYS))?")
private val REMEMBER = words("(?:please )?remember (?:that )?(.+)")
private val TASK = words("(?:please )?(?:add (?:a )?to-?do:? |add to my (?:to-?do )?list:? |remind me to )(.+)")
private val DONE = words("(?:i(?:'ve| have)? )?(?:finished|done with|completed) (.+)")
private val BRIEFING = words(".*\\b(morning|evening) briefing (?:at|to) $CLOCK")
private val WAKE_BRIEFING = words("wake me (?:up )?with (?:the |my )?briefing at $CLOCK")
private val LEAD = words("remind me (\\d{1,3}) ?(?:minutes?|mins?) before.*")

/** A clock time as people say it. With no am or pm, 1 to 7 means afternoon or evening. */
private fun clock(hourText: String, minuteText: String, half: String, morning: Boolean? = null): LocalTime? {
    var hour = hourText.toInt()
    val minute = minuteText.toIntOrNull() ?: 0
    if (half.isNotEmpty()) {
        if (hour !in 1..12) return null
        hour = hour % 12 + if (half.startsWith("p", true)) 12 else 0
    } else if (hour in 1..11) {
        if (morning == false || (morning == null && hour <= 7)) hour += 12
    }
    return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
}

private val CANCEL_EVENT = words("(?:please )?(?:cancel|delete|remove) (?:my |the )?(.+?)(?: (?:on )?(today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday))?(?: please)?")
private val MOVE_EVENT = words("(?:please )?(?:move|reschedule) (?:my |the )?(.+?)(?: ($DAYS))? to (?:($DAYS) ?)?(?:(?:at )?$CLOCK)?(?: ($DAYS))?")
private val NOT_AN_EVENT = words("\\b(timers?|alarms?|calls|to-?dos?|list|reminders?)\\b")
private val EVERY_DAY = words("\\s*(?:\\bevery ?day\\b|\\bdaily\\b|매일매일|매일)\\s*")

private fun dayName(said: String) = said.lowercase().removePrefix("on ")

/** Moving and cancelling events. */
private fun change(text: String): Quick? {
    CANCEL_EVENT.matchEntire(text)?.destructured?.let { (name, day) ->
        return if (NOT_AN_EVENT.containsMatchIn(name)) null else Quick.Cancel(name, dayName(day))
    }
    MOVE_EVENT.matchEntire(text)?.destructured?.let { (name, day, newBefore, h, m, half, newAfter) ->
        if (NOT_AN_EVENT.containsMatchIn(name)) return null
        val newDay = dayName(newBefore.ifEmpty { newAfter })
        val time = if (h.isEmpty()) null else clock(h, m, half.replace(".", "")) ?: return null
        return if (time == null && newDay.isEmpty()) null else Quick.Move(name, dayName(day), newDay, time)
    }
    return null
}

/** Things to save or change. These keep the person's own capitals. */
private fun command(text: String): Quick? {
    WAKE_BRIEFING.matchEntire(text)?.destructured?.let { (h, m, half) ->
        return clock(h, m, half, morning = true)?.let { Quick.Briefing(true, it) }
    }
    BRIEFING.matchEntire(text)?.destructured?.let { (which, h, m, half) ->
        val morning = which.equals("morning", true)
        return clock(h, m, half, morning)?.let { Quick.Briefing(morning, it) }
    }
    LEAD.matchEntire(text)?.let { return Quick.Lead(it.groupValues[1].toInt()) }
    EVENT.matchEntire(text)?.destructured?.let { (title, before, h, m, half, after) ->
        val day = before.ifEmpty { after }.lowercase().removePrefix("on ")
        return clock(h, m, half)?.let { Quick.Event(title.replaceFirstChar(Char::uppercase), day, it) }
    }
    TASK.matchEntire(text)?.let { return Quick.AddTask(it.groupValues[1]) }
    REMEMBER.matchEntire(text)?.let { return Quick.Remember(it.groupValues[1]) }
    DONE.matchEntire(text)?.let { return Quick.Done(it.groupValues[1]) }
    return null
}

fun quick(text: String): Quick? {
    routeAsk(text)?.let { return Quick.Route(it) }
    nearbyAsk(text)?.let { return Quick.Nearby(it) }
    mapAsk(text)?.let { return Quick.Map(it) }
    // "Every day" only makes sense for a call; said about anything else it is talk for the model.
    if (EVERY_DAY.containsMatchIn(text)) {
        val once = quick(text.replace(EVERY_DAY, " ").trim().replace(Regex(" {2,}"), " "))
        return (once as? Quick.Alarm)?.copy(daily = true)
    }
    val t = text.trim().lowercase().trimEnd('.', '!', '?', '。', '？').replace('’', '\'')
    when (t) {
        "speed", "speed check", "how fast are you" -> return Quick.Speed
        "brief me", "my schedule" -> return Quick.Today
        "what's next", "what is next", "whats next", "next event", "what's my next meeting" -> return Quick.Next
        "this week", "my week", "what's on this week" -> return Quick.Week
        "help", "what can you do" -> return Quick.Help
        "my alarms", "my calls", "what alarms do i have" -> return Quick.Calls
        "cancel my alarm", "cancel my alarms", "cancel the alarm", "cancel alarms", "cancel my calls", "cancel the call" -> return Quick.CancelCalls
        "call me before meetings", "call me before events" -> return Quick.CallBefore(true)
        "don't call me before meetings", "stop calling me before meetings" -> return Quick.CallBefore(false)
        "to-dos", "todos", "my to-do list", "what do i need to do" -> return Quick.Tasks
        "reminders off", "turn off reminders" -> return Quick.Reminders(false)
        "reminders on", "turn on reminders" -> return Quick.Reminders(true)
        "what do you know about me", "what have you learned", "what did you learn", "나에 대해 뭐 알아", "뭘 배웠어", "뭐 배웠어" -> return Quick.Learned
        "forget our conversations", "forget our conversation", "우리 대화 잊어", "대화 잊어", "대화 지워", "대화 지워줘" -> return Quick.ForgetChats
        "forget that", "forget it", "그거 잊어", "잊어버려", "잊어줘" -> return Quick.ForgetLast
    }
    val bare = text.trim().trimEnd('.', '!', '?', '。', '？').replace('’', '\'')
    if (t.any { it in '가'..'힣' }) {
        quickKo(bare, question = text.trim().endsWith("?") || text.trim().endsWith("？"))?.let { return it }
    }
    CALL_IN.matchEntire(t)?.let { return Quick.CallIn(it.groupValues[1].toInt()) }
    CALL_AT.matchEntire(t)?.destructured?.let { (before, h, m, half, after, about) ->
        return clock(h, m, half.replace(".", ""))?.let { Quick.Alarm(it.hour, it.minute, before.ifEmpty { after }, about) }
    }
    readyIn(bare)?.let { return Quick.Ready(it) }
    quickPlace(bare)?.let { return Quick.Places(it) }
    change(text.trim().trimEnd('.', '!', '?', '。', '？'))?.let { return it }
    command(text.trim().trimEnd('.', '!', '?', '。', '？').replace('’', '\''))?.let { return it }
    if (NOT_A_REQUEST.containsMatchIn(t)) return null
    DAY_KO.matchEntire(t)?.let { return if (it.groupValues[1] == "내일") Quick.Tomorrow else Quick.Today }
    DAY.matchEntire(t)?.let { m ->
        return when (m.groupValues[1]) {
            "today" -> Quick.Today
            "tomorrow" -> Quick.Tomorrow
            else -> null
        }
    }
    if (TIMER_EN.matches(t) || TIMER_KO.matches(t)) {
        val seconds = Regex(AMOUNT).findAll(t).sumOf {
            val unit = it.groupValues[2]
            val size = when {
                unit.startsWith("h") || unit == "시간" -> 3600
                unit.startsWith("m") || unit == "분" -> 60
                else -> 1
            }
            it.groupValues[1].toInt() * size
        }
        return if (seconds in 1..86_400) Quick.Timer(seconds) else null
    }
    ALARM.matchEntire(t)?.let { m ->
        val wake = m.groupValues[1].isNotEmpty()
        var hour = m.groupValues[2].toInt()
        val minute = m.groupValues[3].toIntOrNull() ?: 0
        val half = m.groupValues[4].take(1)
        if (half.isNotEmpty()) {
            if (hour !in 1..12) return null
            hour = hour % 12 + if (half == "p") 12 else 0
        } else if (!wake && hour in 1..12) {
            return null // "alarm at 7" could be either; let the model ask
        }
        return if (hour in 0..23 && minute in 0..59) Quick.Alarm(hour, minute) else null
    }
    return null
}
