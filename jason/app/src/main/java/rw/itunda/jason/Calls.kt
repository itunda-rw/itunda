package rw.itunda.jason

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

/** A call Jason has promised. [about] is empty for a plain wake-up or "call me". */
data class Call(val id: Int, val at: Long, val about: String, val korean: Boolean, val daily: Boolean = false) {
    val time: LocalDateTime get() = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())
}

/** How long it rings before it counts as not picked up. */
private const val RING = 45_000L

/**
 * Jason's calls, used instead of alarms. Each one is an Android alarm clock, which rings even while
 * the phone sleeps. One that is not picked up, or is declined, becomes a message.
 */
class Calls(private val context: Context) {
    private val store = context.getSharedPreferences("calls", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    val all: List<Call>
        get() {
            val array = JSONArray(store.getString("calls", "[]"))
            return List(array.length()) {
                val c = array.getJSONObject(it)
                Call(c.getInt("id"), c.getLong("at"), c.getString("about"), c.getBoolean("korean"), c.optBoolean("daily"))
            }.sortedBy { it.at }
        }

    fun find(id: Int): Call? = all.firstOrNull { it.id == id }

    private fun save(calls: List<Call>) {
        val array = JSONArray()
        calls.forEach { array.put(JSONObject().put("id", it.id).put("at", it.at).put("about", it.about).put("korean", it.korean).put("daily", it.daily)) }
        store.edit().putString("calls", array.toString()).commit()
    }

    fun book(at: LocalDateTime, about: String, korean: Boolean, daily: Boolean = false): Call {
        val id = store.getInt("next", 100)
        store.edit().putInt("next", id + 1).commit()
        val call = Call(id, millis(at), about, korean, daily)
        save(all + call)
        schedule(call)
        return call
    }

    private fun millis(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun schedule(call: Call) {
        alarms.setAlarmClock(AlarmManager.AlarmClockInfo(call.at, screen(call.id, answer = false)), alarm("ring", call.id))
    }

    fun cancelAll() {
        all.forEach { drop(it.id) }
    }

    /** Stops the ringing. A daily call moves on to its next day; any other is forgotten. */
    fun close(id: Int) {
        val call = find(id)
        drop(id)
        if (call?.daily != true) return
        var next = call.time.plusDays(1)
        while (millis(next) <= System.currentTimeMillis()) next = next.plusDays(1)
        val again = call.copy(at = millis(next))
        save(all + again)
        schedule(again)
    }

    private fun drop(id: Int) {
        alarms.cancel(alarm("ring", id))
        alarms.cancel(alarm("missed", id))
        notifications.cancel(id)
        save(all.filter { it.id != id })
    }

    /** Declined or not picked up: say it in a message instead. */
    fun missed(id: Int) {
        val call = find(id) ?: return
        close(id)
        val head = if (call.korean) "전화 안 받아서 메시지 남겨." else "You didn't pick up, so here's a message."
        Reach.message(context, "$head\n${words(call)}")
    }

    /** Books again after a restart or an update. Calls whose time passed meanwhile become messages. */
    fun rebook(now: Long = System.currentTimeMillis()) {
        all.forEach {
            if (it.at > now) schedule(it) else if (now - it.at > 2 * RING) missed(it.id)
        }
    }

    /** What he says when the call is answered. */
    fun words(call: Call): String {
        val time = call.time.toLocalTime()
        val morning = time.hour in 4..11
        val greeting = when {
            call.about.isNotEmpty() ->
                if (call.korean) "${koTime(time)}야. ${call.about} 시간이야." else "It's $time. Time for ${call.about}."
            morning -> if (call.korean) "좋은 아침! ${koTime(time)}야, 일어날 시간이야." else "Good morning! It's $time, time to get up."
            else -> if (call.korean) "${koTime(time)}야. 전화해 달라던 시간이야." else "It's $time. You asked me to call."
        }
        if (!morning || call.about.isNotEmpty() || !context.canReadCalendar()) return greeting
        val manager = Manager(context)
        val today = LocalDate.now()
        val plan = if (call.korean) {
            koBrief("오늘", manager.events().filter { it.start.toLocalDate() == today }.sortedBy { it.start }, Memory(context).tasks) {
                manager.places.note(it, korean = true)
            }
        } else manager.briefing()
        return "$greeting\n$plan"
    }

    fun ring(id: Int) {
        val call = find(id) ?: return
        val channel = NotificationChannel("calls_alarm", "Calls from Jason", NotificationManager.IMPORTANCE_HIGH).apply {
            // Sounds at alarm volume, so it is heard when the phone is on silent.
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 600, 800, 600)
        }
        notifications.createNotificationChannel(channel)
        val ringing = screen(id, answer = false)
        val answer = screen(id, answer = true)
        val decline = alarm("missed", id)
        val builder = Notification.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(context.getColor(R.color.jason))
            .setContentTitle(if (call.korean) "Jason 전화" else "Jason is calling")
            .setContentText(call.about.ifEmpty { if (call.korean) "받아 줘" else "Pick up" })
            .setCategory(Notification.CATEGORY_CALL)
            .setContentIntent(ringing)
        val fullScreen = canFillScreen()
        if (fullScreen) builder.setFullScreenIntent(ringing, true)
        if (Build.VERSION.SDK_INT >= 31 && fullScreen) {
            val jason = Person.Builder().setName("Jason").setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher)).setImportant(true).build()
            builder.setStyle(Notification.CallStyle.forIncomingCall(jason, decline, answer))
        } else {
            builder.addAction(Notification.Action.Builder(null, if (call.korean) "거절" else "Decline", decline).build())
            builder.addAction(Notification.Action.Builder(null, if (call.korean) "받기" else "Answer", answer).build())
        }
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + RING, alarm("missed", id))
        // Keeps ringing until answered, declined or given up.
        notifications.notify(id, builder.build().apply { flags = flags or Notification.FLAG_INSISTENT })
    }

    fun canFillScreen(): Boolean = Build.VERSION.SDK_INT < 34 || notifications.canUseFullScreenIntent()

    private fun alarm(action: String, id: Int): PendingIntent = PendingIntent.getBroadcast(
        context, id, Intent(context, CallReceiver::class.java).setAction(action).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun screen(id: Int, answer: Boolean): PendingIntent = PendingIntent.getActivity(
        context, id * 2 + if (answer) 1 else 0,
        Intent(context, CallActivity::class.java).putExtra("id", id).putExtra("answer", answer)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Rings when the time comes, and leaves a message when nobody picks up. */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val calls = Calls(context.applicationContext)
        val id = intent.getIntExtra("id", 0)
        if (intent.action == "ring") calls.ring(id) else calls.missed(id)
    }
}

/** "Call me in ten minutes", "what calls have you got for me", "cancel your calls": done, and what to say. */
internal fun callCommand(context: Context, tools: DeviceTools, request: Quick, korean: Boolean): String {
    if (request is Quick.CallIn) {
        val at = LocalDateTime.now().plusMinutes(request.minutes.coerceIn(1, 1440).toLong())
        return tools.perform(Action.Alarm(at, ""), korean)
    }
    if (request == Quick.Calls) return callList(Calls(context).all, korean)
    Calls(context).cancelAll()
    return if (korean) "알겠어, 예약한 전화는 다 취소했어." else "Okay, I cancelled all my calls."
}
