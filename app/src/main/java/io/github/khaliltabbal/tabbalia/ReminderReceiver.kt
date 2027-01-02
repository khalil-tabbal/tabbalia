package io.github.khaliltabbal.tabbalia

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDateTime
import kotlin.concurrent.thread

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
                // While it rings, the service keeps the app alive, and the buttons must answer at once.
                tellFamily(reminders.family, holdPhone = toRing == null)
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

            CHECK_FAMILY -> {
                reminders.family.wake()
                tellFamily(reminders.family, holdPhone = true)
            }

            else -> {
                reminders.schedule()
                reminders.family.wake()
            }
        }
    }

    /**
     * In Doze, Android gives the network for ten seconds after an alarm, but holds background jobs
     * back: exchange now. The job remains, in case this fails. [holdPhone] keeps the app alive
     * meanwhile, and delays its next broadcasts.
     */
    private fun tellFamily(family: Family, holdPhone: Boolean) {
        if (!family.exists()) return
        val exchange = thread(name = "family") { family.sync() }
        if (!holdPhone) return
        val pending: PendingResult? = goAsync()
        thread(name = "family-wait") {
            exchange.join(LONGEST_EXCHANGE_MS)
            pending?.finish()
        }
    }

    companion object {
        const val RING = "io.github.khaliltabbal.tabbalia.RING"
        const val TAKE = "io.github.khaliltabbal.tabbalia.TAKE"
        const val SNOOZE = "io.github.khaliltabbal.tabbalia.SNOOZE"
        const val CHECK_FAMILY = "io.github.khaliltabbal.tabbalia.CHECK_FAMILY"
        const val DOSE = "dose"
        private const val LONGEST_EXCHANGE_MS = 8_000L
    }
}
