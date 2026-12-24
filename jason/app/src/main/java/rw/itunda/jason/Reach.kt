package rw.itunda.jason

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build

/** How Jason gets hold of the person when they are not already talking: a message or a call. */
object Reach {
    const val MESSAGE_ID = 2
    const val CALL_ID = 3
    const val RINGING = "ringing"
    const val ANSWER = "answer"
    const val CHAT = "chat"
    private const val REPLY = "reply"

    /** Set while there is a running Jason who can answer a reply. */
    var onReply: ((String) -> Unit)? = null

    fun message(context: Context, text: String, log: Boolean = true) {
        if (log) bubbles(text).forEach { ChatLog(context).add(mine = false, text = it) }
        show(context, alert = true)
    }

    /** Posts the latest messages with a box to answer in. */
    private fun show(context: Context, alert: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("messages", "Messages from Jason", NotificationManager.IMPORTANCE_HIGH))
        val style = Notification.MessagingStyle("You")
        val log = ChatLog(context).all()
        for (i in maxOf(0, log.length() - 5) until log.length()) {
            val message = log.getJSONObject(i)
            val sender: CharSequence? = if (message.getBoolean("me")) null else "Jason"
            @Suppress("DEPRECATION")
            style.addMessage(message.getString("text"), message.getLong("at"), sender)
        }
        val box = RemoteInput.Builder(REPLY).setLabel("Reply to Jason").build()
        val send = PendingIntent.getBroadcast(
            context, 10, Intent(context, ReplyReceiver::class.java),
            // Android writes the typed words into this one, so it has to be changeable.
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
        )
        val note = Notification.Builder(context, "messages")
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(context.getColor(R.color.jason))
            .setLargeIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setStyle(style)
            .setContentIntent(open(context, 11, CHAT, ""))
            .addAction(Notification.Action.Builder(null, "Reply", send).addRemoteInput(box).build())
            .setOnlyAlertOnce(!alert)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(MESSAGE_ID, note) }
    }

    /** Rings like a phone call. Answering opens Jason, who says [reason] out loud. */
    fun call(context: Context, reason: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val ring = NotificationChannel("calls", "Calls from Jason", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 600, 800, 600)
        }
        manager.createNotificationChannel(ring)
        val answer = open(context, 12, ANSWER, reason)
        val ringing = open(context, 13, RINGING, reason)
        val decline = PendingIntent.getBroadcast(
            context, 14, Intent(context, ReplyReceiver::class.java).setAction("decline"), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(context, "calls")
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(context.getColor(R.color.jason))
            .setContentTitle("Jason is calling")
            .setContentText(reason)
            .setCategory(Notification.CATEGORY_CALL)
            .setContentIntent(ringing)
            .setTimeoutAfter(45_000)
        val fullScreen = Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()
        if (fullScreen) builder.setFullScreenIntent(ringing, true)
        if (Build.VERSION.SDK_INT >= 31 && fullScreen) {
            val jason = Person.Builder().setName("Jason").setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher)).setImportant(true).build()
            builder.setStyle(Notification.CallStyle.forIncomingCall(jason, decline, answer))
        } else {
            builder.addAction(Notification.Action.Builder(null, "Decline", decline).build())
            builder.addAction(Notification.Action.Builder(null, "Answer", answer).build())
        }
        // Keeps ringing until answered, declined or timed out.
        val note = builder.build().apply { flags = flags or Notification.FLAG_INSISTENT }
        runCatching { manager.notify(CALL_ID, note) }
    }

    fun hush(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(CALL_ID)
    }

    private fun open(context: Context, code: Int, extra: String, value: String) = PendingIntent.getActivity(
        context, code,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(extra, value),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    internal fun received(context: Context, intent: Intent) {
        if (intent.action == "decline") return hush(context)
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val answering = onReply
        if (answering != null) {
            answering(text) // records it in the log
            show(context, alert = false)
        } else {
            ChatLog(context).waiting = text
            message(context, "Tap here to open me, and I'll answer.")
        }
    }
}

/** Takes replies typed into a message, and the Decline button of a call. */
class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reach.received(context.applicationContext, intent)
}
