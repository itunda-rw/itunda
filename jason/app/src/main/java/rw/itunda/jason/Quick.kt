package rw.itunda.jason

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
    data object GraphicsOff : Quick
}

private val NOT_A_REQUEST = Regex("\\b(cancel|stop|delete|remove|don't|dont|not)\\b|취소|삭제|하지")
private val AMOUNT = "(\\d{1,4})\\s*-?\\s*(hours?|hrs?|minutes?|mins?|seconds?|secs?|시간|분|초)"
private val TIMER_EN = Regex("(?:please )?(?:(?:set|start) (?:a |an )?)?(?:timer (?:for )?((?:$AMOUNT(?: and )?\\s*)+)|((?:$AMOUNT\\s*)+) timer)(?: please)?")
private val TIMER_KO = Regex("((?:$AMOUNT\\s*)+)\\s*타이머.{0,8}")
private val ALARM = Regex("(?:please )?(?:(?:set )?(?:an |the )?alarm (?:for|at)|(wake me(?: up)?) at) (\\d{1,2})(?::(\\d\\d))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?(?: please)?")
private val DAY = Regex("(?:what(?:'s| is) (?:on )?|brief me(?: on| for)? ?|(?:show (?:me )?)?my schedule(?: for)? ?)?(today|tomorrow)?(?:'s schedule)?")
private val DAY_KO = Regex("(오늘|내일)\\s*(일정|스케줄).{0,8}")

fun quick(text: String): Quick? {
    val t = text.trim().lowercase().trimEnd('.', '!', '?').replace('’', '\'')
    when (t) {
        "speed", "speed check", "how fast are you" -> return Quick.Speed
        "use the small brain", "use a smaller brain", "be faster" -> return Quick.SmallBrain
        "use the big brain", "be smarter" -> return Quick.BigBrain
        "graphics off" -> return Quick.GraphicsOff
        "brief me", "my schedule" -> return Quick.Today
    }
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
