package io.github.khaliltabbal.tabbalia

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Point d'entrée unique pour confirmer, repousser ou faire sonner une prise. Chaque changement
 * reprogramme le prochain réveil du téléphone : il n'y en a jamais qu'un seul.
 */
class Reminders(private val context: Context, private val clock: () -> ZonedDateTime = ZonedDateTime::now) {
    private val store = DoseStore(context)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val versions = MutableStateFlow(0)

    /** Change après chaque événement, même venu d'une notification : les écrans se relisent. */
    val changes: StateFlow<Int> = versions

    fun home(): HomeState {
        val now = clock()
        val book = book(now)
        return HomeState(now, book.headline(now), book.dosesOn(now.toLocalDate(), now))
    }

    /** Du jour [from] au jour [to] compris. */
    fun history(from: LocalDate, to: LocalDate): List<HistoryDay> {
        val now = clock()
        val book = book(now, from)
        return generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.map { book.historyOf(it, now) }.toList()
    }

    /** Premier jour qui a quelque chose à montrer. */
    fun historyStart(): LocalDate {
        val tracked = store.trackedSince().atZone(clock().zone).toLocalDate()
        return minOf(tracked, store.firstDay() ?: tracked)
    }

    fun take(at: LocalDateTime) = change { store.record(at, DoseEvent.TAKEN, clock().toInstant()) }

    fun undo(at: LocalDateTime) = change { store.undo(at, clock().toInstant()) }

    fun snooze(at: LocalDateTime) = change { store.record(at, DoseEvent.REMINDED, clock().toInstant()) }

    fun weeklySchedule(): WeeklySchedule = store.schedule()

    fun saveSchedule(schedule: WeeklySchedule) {
        val now = clock()
        // Les oublis des anciens horaires sont notés avant de passer aux nouveaux.
        val missed = book(now).agenda(now).newlyMissed
        change {
            missed.forEach { store.record(it, DoseEvent.MISSED, now.toInstant()) }
            store.saveSchedule(schedule, now.toInstant())
        }
    }

    /** Le réveil vient de se déclencher : note les oublis et rend la prise pour laquelle sonner. */
    fun onAlarm(): LocalDateTime? {
        val now = clock()
        val agenda = book(now).agenda(now)
        change {
            agenda.newlyMissed.forEach { store.record(it, DoseEvent.MISSED, now.toInstant()) }
            agenda.toRing.forEach { store.record(it, DoseEvent.REMINDED, now.toInstant()) }
        }
        return agenda.toRing.firstOrNull()
    }

    /** À rappeler dès que l'horloge, les horaires ou le téléphone lui-même ont changé. */
    fun schedule() {
        val now = clock()
        val wake = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.RING),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val next = book(now).nextWake(now)
        if (next == null) {
            alarms.cancel(wake)
            return
        }
        // Rappel échu pendant que le téléphone était éteint : sonner tout de suite.
        val time = maxOf(next, now.toInstant().plusSeconds(1)).toEpochMilli()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            // Le seul réveil qu'Android ne retarde jamais, même en veille prolongée.
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(time, openApp(context)), wake)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, wake)
        }
    }

    private fun change(block: () -> Unit) {
        block()
        schedule()
        versions.value++
    }

    private fun book(
        now: ZonedDateTime,
        from: LocalDate = now.toLocalDate().minusDays(DoseBook.SWEEP_DAYS),
    ) = DoseBook(store.schedule(), store.records(from), store.trackedSince())

    companion object {
        fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

val Context.reminders: Reminders get() = (applicationContext as TabbaliaApp).reminders
