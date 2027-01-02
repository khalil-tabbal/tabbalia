package io.github.khaliltabbal.tabbalia

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** Tells a relative that a dose was not confirmed, an hour after its time. */
object MissedNotification {
    private const val CHANNEL = "family"

    fun createChannel(context: Context) {
        val name = context.getString(R.string.channel_family)
        manager(context).createNotificationChannel(NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_HIGH))
    }

    fun show(context: Context, relative: Relative, missed: List<SharedDose>) {
        val hours = missed.joinToString(", ") { it.at.toLocalTime().asHour() }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setAction(MainActivity.SHOW_FAMILY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setColor(context.getColor(R.color.tabbalia_blue))
            .setContentTitle(context.resources.getQuantityString(R.plurals.relative_missed, missed.size, relative.name, hours))
            .setContentText(context.getString(R.string.relative_missed_text))
            // Health data of someone else: hidden on the lock screen if the phone is set so.
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // One per person: the latest replaces the previous one.
        manager(context).notify(relative.id, 0, notification)
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
}
