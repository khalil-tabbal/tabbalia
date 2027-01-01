package io.github.khaliltabbal.tabbalia

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import java.time.LocalDateTime

/** Reminder notification. On a locked phone, it opens the full-screen alarm. */
object AlarmNotification {
    /** Saved by Android with the user's settings: do not rename. */
    const val CHANNEL = "rappels"
    const val ID = 1

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL,
            context.getString(R.string.channel_reminders),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            // AlarmService plays the music and vibrates: no second sound.
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun build(context: Context, dose: LocalDateTime): Notification {
        val alarm = PendingIntent.getActivity(
            context,
            0,
            Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setColor(context.getColor(R.color.tabbalia_blue))
            .setContentTitle(context.getString(R.string.time_for_medicine))
            .setContentText(context.getString(R.string.dose_of, dose.toLocalTime().asHour()))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(alarm)
            .setFullScreenIntent(alarm, true)
            .addAction(action(context, R.string.take, ReminderReceiver.TAKE, dose))
            .addAction(action(context, R.string.snooze, ReminderReceiver.SNOOZE, dose))
            .build()
    }

    private fun action(context: Context, label: Int, action: String, dose: LocalDateTime): Notification.Action {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(action)
            .putExtra(ReminderReceiver.DOSE, dose.toString())
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = Icon.createWithResource(context, R.drawable.ic_reminder)
        return Notification.Action.Builder(icon, context.getString(label), pending).build()
    }
}
