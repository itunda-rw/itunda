package rw.itunda.jason

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator

private const val CHANNEL = "ride"
private const val ALERTS = "ride-alert"
private const val ONGOING = 71
private const val ALERT = 72
private const val LONGEST = 3 * 60 * 60 * 1000L // no ride is longer, so a forgotten one lets the phone sleep

private fun channel(context: Context, id: String, name: String, importance: Int): String {
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(id, name, importance))
    return id
}

/**
 * Keeps ride guidance alive with the map out of sight or the screen off: a standing notification with the
 * current step, and a buzzing one when it is time to get off.
 */
class RideService : Service() {
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = step(this, intent?.getStringExtra(TITLE).orEmpty(), intent?.getStringExtra(DETAIL).orEmpty())
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ONGOING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(ONGOING, notification)
        }.onFailure { stopSelf() }
        // Underground there are no positions to wake the phone, and the stops are counted by the clock.
        if (awake == null) {
            awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jason:ride").apply { acquire(LONGEST) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        awake?.takeIf { it.isHeld }?.release()
        awake = null
        super.onDestroy()
    }

    companion object {
        private const val TITLE = "title"
        private const val DETAIL = "detail"

        private fun back(context: Context) = PendingIntent.getActivity(
            context, ONGOING,
            Intent(context, MapActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_IMMUTABLE,
        )

        private fun note(context: Context, channel: String, title: String, detail: String) =
            Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(detail)
                .setContentIntent(back(context)).setCategory(Notification.CATEGORY_NAVIGATION).setOnlyAlertOnce(true)

        private fun step(context: Context, title: String, detail: String): Notification =
            note(context, channel(context, CHANNEL, "Ride guidance", NotificationManager.IMPORTANCE_LOW), title, detail)
                .setOngoing(true).build()

        fun start(context: Context, title: String, detail: String) {
            val intent = Intent(context, RideService::class.java).putExtra(TITLE, title).putExtra(DETAIL, detail)
            runCatching { context.startForegroundService(intent) }
        }

        /** The step now showing; does nothing to the service itself, so it is safe from the background. */
        fun update(context: Context, title: String, detail: String) {
            runCatching { context.getSystemService(NotificationManager::class.java).notify(ONGOING, step(context, title, detail)) }
        }

        /** Get off soon: an alarm-strength buzz, which the phone allows out of sight, and a heads-up. */
        fun alert(context: Context, title: String, detail: String) {
            val alarm = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 200, 600, 200, 600), -1), alarm)
            runCatching {
                val heads = channel(context, ALERTS, "Get off here", NotificationManager.IMPORTANCE_HIGH)
                context.getSystemService(NotificationManager::class.java)
                    .notify(ALERT, note(context, heads, title, detail).setOnlyAlertOnce(false).setAutoCancel(true).build())
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RideService::class.java))
            context.getSystemService(NotificationManager::class.java).cancel(ALERT)
        }
    }
}
