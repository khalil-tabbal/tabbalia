package io.github.khaliltabbal.tabbalia

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/** After a trip, invites the person to open the home screen, where one tap settles the question. */
object TravelNotification {
    private const val CHANNEL = "travel"
    private const val ID = 2

    fun createChannel(context: Context) {
        val name = context.getString(R.string.channel_travel)
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun show(context: Context) {
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setColor(context.getColor(R.color.tabbalia_blue))
            .setContentTitle(context.getString(R.string.travel_notification))
            .setContentText(context.getString(R.string.travel_notification_text))
            .setContentIntent(Reminders.openApp(context))
            .setAutoCancel(true)
            .build()
        manager(context).notify(ID, notification)
    }

    fun cancel(context: Context) = manager(context).cancel(ID)

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
}
