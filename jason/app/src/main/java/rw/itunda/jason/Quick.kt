package rw.itunda.jason

import java.time.LocalTime

/**
 * Requests simple enough to understand with plain code, so they are instant and never depend on
 * the model. Anything unclear returns null and goes to the model.
 */
sealed interface Quick {
    data class Timer(val seconds: Int) : Quick
    data class Alarm(val hour: Int, val minute: Int) : Quick
    data object Today : Quick
    data object Tomorrow : Quick
    data object Speed : Quick
    data object SmallBrain : Quick
    data object BigBrain : Quick
    data object OldBrain : Quick
    data object GraphicsOff : Quick
    /** [day] is "today", "tomorrow", a weekday name, or empty for the next such time. */
    data class Event(val title: String, val day: String, val time: LocalTime) : Quick
    data class Remember(val fact: String) : Quick
    data class AddTask(val task: String) : Quick
    data class Done(val words: String) : Quick
    data object Tasks : Quick
    data class Briefing(val morning: Boolean, val time: LocalTime) : Quick
    data class Lead(val minutes: Int) : Quick
    data class Voice(val on: Boolean) : Quick
    data class Reminders(val on: Boolean) : Quick
    /** [number] counts from 1; null means the next one. */
    data class ChangeVoice(val number: Int?) : Quick
    data class Pitch(val higher: Boolean) : Quick
    data class Look(val reading: Boolean, val front: Boolean) : Quick
    data class Listen(val on: Boolean) : Quick
    data object Learned : Quick
    data object ForgetLast : Quick
    data object ForgetChats : Quick
    /** Either in [seconds] from now, or [at] a time of day. */
    data class CallMe(val seconds: Int?, val at: LocalTime?) : Quick
    data class CallBefore(val on: Boolean) : Quick
    data class ScreenMode(val on: Boolean) : Quick
}

private val NOT_A_REQUEST = Regex("\\b(cancel|stop|delete|remove|don't|dont|not)\\b|취소|삭제|하지")
private val AMOUNT = "(\\d{1,4})\\s*-?\\s*(hours?|hrs?|minutes?|mins?|seconds?|secs?|시간|분|초)"
private val TIMER_EN = Regex("(?:please )?(?:(?:set|start) (?:a |an )?)?(?:timer (?:for )?((?:$AMOUNT(?: and )?\\s*)+)|((?:$AMOUNT\\s*)+) timer)(?: please)?")
private val TIMER_KO = Regex("((?:$AMOUNT\\s*)+)\\s*타이머.{0,8}")
private val ALARM = Regex("(?:please )?(?:(?:set )?(?:an |the )?alarm (?:for|at)|(wake me(?: up)?) at) (\\d{1,2})(?::(\\d\\d))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?(?: please)?")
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

private val CALL_IN = Regex("(?:please )?call me in $AMOUNT")
private val CALL_AT = Regex("(?:please )?(?:call me|wake me(?: up)? with a call) at $CLOCK")
private val CALL_KO = Regex("(.*?)전화 ?(해|해 ?줘|해 ?줄래|줘|해 ?주세요)")

private fun callRequest(t: String): Quick? {
    if (t == "call me" || t == "call me now") return Quick.CallMe(3, null)
    CALL_IN.matchEntire(t)?.destructured?.let { (amount, unit) ->
        return Quick.CallMe(amount.toInt() * secondsIn(unit), null)
    }
    CALL_AT.matchEntire(t)?.destructured?.let { (h, m, half) ->
        return clock(h, m, half, morning = if (t.contains("wake")) true else null)?.let { Quick.CallMe(null, it) }
    }
    val before = CALL_KO.matchEntire(t)?.groupValues?.get(1)?.trim() ?: return null
    if (before.isEmpty() || before == "지금" || before == "나한테") return Quick.CallMe(3, null)
    val later = Regex("$AMOUNT ?(뒤|후|있다가)에?").find(before)
    if (later != null) return Quick.CallMe(later.groupValues[1].toInt() * secondsIn(later.groupValues[2]), null)
    return timeIn(before)?.let { Quick.CallMe(null, it) }
}

private fun secondsIn(unit: String) = when {
    unit.startsWith("h") || unit == "시간" -> 3600
    unit.startsWith("m") || unit == "분" -> 60
    else -> 1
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
    val t = text.trim().lowercase().trimEnd('.', '!', '?', '。', '？').replace('’', '\'')
    when (t) {
        "speed", "speed check", "how fast are you" -> return Quick.Speed
        "use the small brain", "use a smaller brain" -> return Quick.SmallBrain
        "use the old brain", "use the old small brain", "be faster" -> return Quick.OldBrain
        "use the big brain", "be smarter" -> return Quick.BigBrain
        "graphics off" -> return Quick.GraphicsOff
        "brief me", "my schedule" -> return Quick.Today
        "to-dos", "todos", "my to-do list", "what do i need to do" -> return Quick.Tasks
        "stop talking", "be quiet", "stop talking out loud", "voice off" -> return Quick.Voice(false)
        "you can talk", "talk to me", "voice on" -> return Quick.Voice(true)
        "reminders off", "turn off reminders" -> return Quick.Reminders(false)
        "reminders on", "turn on reminders" -> return Quick.Reminders(true)
        "next voice", "another voice", "try another voice", "change your voice", "change voice",
        "다른 목소리", "다음 목소리", "목소리 바꿔", "목소리 바꿔줘",
        -> return Quick.ChangeVoice(null)
        "what do you see", "look", "look at this", "what is this", "what's this", "뭐가 보여", "뭐가 보여요", "이거 뭐야", "이거 봐", "이게 뭐야",
        -> return Quick.Look(reading = false, front = false)
        "read this", "read it", "read this for me", "can you read this", "이거 읽어줘", "읽어줘", "이거 읽어 줘",
        -> return Quick.Look(reading = true, front = false)
        "look at me", "can you see me", "나 보여", "나 좀 봐" -> return Quick.Look(reading = false, front = true)
        "call me before meetings", "call me before events", "일정 전에 전화해", "일정 전에 전화해 줘" -> return Quick.CallBefore(true)
        "stop calling me", "don't call me", "전화하지 마", "전화하지마" -> return Quick.CallBefore(false)
        "screen mode", "show me", "show my day", "show me my day", "화면 모드", "화면 보여줘", "보여줘", "보여 줘" -> return Quick.ScreenMode(true)
        "talk mode", "close screen", "close the screen", "화면 닫아", "화면 닫아줘", "대화 모드" -> return Quick.ScreenMode(false)
        "what do you know about me", "what have you learned", "what did you learn", "나에 대해 뭐 알아", "뭘 배웠어", "뭐 배웠어" -> return Quick.Learned
        "forget our conversations", "forget our conversation", "우리 대화 잊어", "대화 잊어", "대화 지워", "대화 지워줘" -> return Quick.ForgetChats
        "forget that", "forget it", "그거 잊어", "잊어버려", "잊어줘" -> return Quick.ForgetLast
        "stop listening", "don't listen", "그만 들어", "그만 들어줘" -> return Quick.Listen(false)
        "start listening", "listen to me", "내 말 들어" -> return Quick.Listen(true)
        "cuter", "cuter voice", "be cuter", "higher voice", "더 귀엽게", "더 귀엽게 해줘" -> return Quick.Pitch(true)
        "lower voice", "deeper voice", "less cute", "더 낮게", "더 낮게 해줘" -> return Quick.Pitch(false)
    }
    Regex("(?:use )?(?:voice|목소리) (\\d{1,2})(?:번)?").matchEntire(t)?.let { return Quick.ChangeVoice(it.groupValues[1].toInt()) }
    callRequest(t)?.let { return it }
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
