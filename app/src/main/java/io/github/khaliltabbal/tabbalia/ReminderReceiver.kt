package io.github.khaliltabbal.tabbalia

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDateTime

/**
 * Reçoit le réveil programmé, les boutons de la notification, et les événements du téléphone qui
 * effacent ou décalent les réveils : redémarrage, mise à jour, changement d'heure ou de pays.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminders = context.reminders
        val dose = intent.getStringExtra(DOSE)?.let(LocalDateTime::parse)
        when (intent.action) {
            RING -> {
                val toRing = reminders.onAlarm()
                if (toRing != null) AlarmService.ring(context, toRing) else AlarmService.stopIfDone(context)
            }

            TAKE -> dose?.let {
                reminders.take(it)
                AlarmService.stop(context)
            }

            SNOOZE -> dose?.let {
                reminders.snooze(it)
                AlarmService.stop(context)
            }

            Intent.ACTION_TIMEZONE_CHANGED ->
                if (reminders.onPhoneZoneChanged()) TravelNotification.show(context) else TravelNotification.cancel(context)

            else -> reminders.schedule()
        }
    }

    companion object {
        const val RING = "io.github.khaliltabbal.tabbalia.RING"
        const val TAKE = "io.github.khaliltabbal.tabbalia.TAKE"
        const val SNOOZE = "io.github.khaliltabbal.tabbalia.SNOOZE"
        const val DOSE = "dose"
    }
}
