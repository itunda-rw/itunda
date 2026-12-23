package rw.itunda.jason

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Lets Jason keep listening when he is not on screen. It does no work of its own: Android only
 * allows the microphone in the background while a notification like this one is showing.
 */
class ListenService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopAsked?.invoke()
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = Notification.Builder(this, channel(this, LISTENING, "Listening", NotificationManager.IMPORTANCE_LOW))
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Jason is listening")
            .setContentText("Call my name, or just carry on. I'll speak up if I can help.")
            .setContentIntent(open(this))
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null, "Stop listening",
                    PendingIntent.getService(this, 1, Intent(this, ListenService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE),
                ).build(),
            )
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(1, notification)
            running = true
        } catch (e: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) = stopSelf()

    override fun onDestroy() {
        running = false
    }

    companion object {
        private const val LISTENING = "listening"
        private const val STOP = "rw.itunda.jason.STOP_LISTENING"

        @Volatile var running = false
            private set

        /** Set while there is a Jason to tell that "Stop listening" was tapped. */
        var stopAsked: (() -> Unit)? = null

        /** Android only allows this while Jason is on screen. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ListenService::class.java)) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ListenService::class.java))
        }

        private fun channel(context: Context, id: String, name: String, importance: Int): String {
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(id, name, importance))
            return id
        }

        private fun open(context: Context) = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )

        /** Shows a question Jason wants to ask while he is off screen. Tapping it opens him. */
        fun tell(context: Context, words: String) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val note = Notification.Builder(context, channel(context, "asking", "Jason speaking up", NotificationManager.IMPORTANCE_DEFAULT))
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Jason")
                .setStyle(Notification.BigTextStyle().bigText(words))
                .setContentText(words)
                .setContentIntent(open(context))
                .setAutoCancel(true)
                .build()
            runCatching { manager.notify(2, note) }
        }
    }
}
