package io.github.khaliltabbal.tabbalia

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDateTime

/**
 * Receives the scheduled alarm, the notification buttons, and the phone events that erase or
 * shift alarms: reboot, update, change of time or country.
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

            CHECK_FAMILY -> reminders.family.wake()

            else -> {
                reminders.schedule()
                reminders.family.wake()
            }
        }
    }

    companion object {
        const val RING = "io.github.khaliltabbal.tabbalia.RING"
        const val TAKE = "io.github.khaliltabbal.tabbalia.TAKE"
        const val SNOOZE = "io.github.khaliltabbal.tabbalia.SNOOZE"
        const val CHECK_FAMILY = "io.github.khaliltabbal.tabbalia.CHECK_FAMILY"
        const val DOSE = "dose"
    }
}
