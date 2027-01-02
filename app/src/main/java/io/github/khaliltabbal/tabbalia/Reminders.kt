package io.github.khaliltabbal.tabbalia

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Single entry point to confirm, snooze or ring a dose. Every change reschedules the phone's
 * next alarm: there is never more than one.
 */
class Reminders(
    private val context: Context,
    connect: (host: String) -> FamilyServer = { HttpFamilyServer("https://$it") },
    private val phoneClock: () -> ZonedDateTime = ZonedDateTime::now,
) {
    private val store = DoseStore(context)
    val thoughts = Thoughts(context, store)
    val music = Music(context, store)
    val family = Family(context, store, { phoneClock().toInstant() }, ::sharedDoses, connect)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val versions = MutableStateFlow(0)

    /** Changes after every event, even from a notification: screens then reread their data. */
    val changes: StateFlow<Int> = versions

    fun home(): HomeState {
        val now = clock()
        val book = book(now)
        val headline = book.headline(now)
        return HomeState(
            now,
            headline,
            book.dosesOn(now.toLocalDate(), now),
            country = place().country,
            chosen = chosenPlace(),
            clockAlert = clockAlert(now),
            thought = when (headline) {
                is Headline.TakeNow -> thoughts.of(headline.dose.at)
                is Headline.JustTaken -> thoughts.of(headline.dose.at)
                is Headline.Waiting -> null
            },
            sound = music.chosen(),
        )
    }

    /** Null until someone answers: nothing rings before that. */
    fun use(): Use? = store.use()

    fun chooseUse(use: Use) {
        if (use == use()) return
        val now = clock()
        val book = book(now)
        change {
            noteMissed(book, now)
            store.saveUse(use, now.toInstant())
        }
    }

    /** Chosen country, or the phone's until someone answers. Without reminders, the phone's is always right. */
    private fun place(): Place = chosenPlace().takeIf { use() == Use.MEDICINE } ?: phonePlace()

    private fun chosenPlace(): Place? = store.setting(PLACE)?.let(::Place)

    fun phonePlace() = Place(phoneClock().zone.id)

    /** Recorded doses stay as they are; those skipped by the change ring at once. */
    fun choosePlace(place: Place) {
        val before = clock()
        val book = book(before)
        change {
            noteMissed(book, before)
            store.saveSettings(
                PLACE to place.id,
                TRAVEL_FROM to before.toLocalDateTime().toString(),
                TRAVEL_AT to before.toInstant().toEpochMilli().toString(),
            )
        }
    }

    /** "No, I have not moved": stop asking for that country. */
    fun stayHere() = change { store.saveSettings(STAY to phonePlace().id) }

    /** The phone changed time zone. Returns true when the person should be asked if they travelled. */
    fun onPhoneZoneChanged(): Boolean {
        // Back home, the question may be asked again on the next trip.
        change { if (store.setting(STAY) != phonePlace().id) store.saveSettings(STAY to "") }
        return use() == Use.MEDICINE && chosenPlace() != null && clockAlert(clock()) is ClockAlert.Travel
    }

    private fun clockAlert(now: ZonedDateTime): ClockAlert? {
        val phone = phoneClock()
        val phonePlace = phonePlace()
        val shown = phone.toLocalTime()
        return when {
            phone.withZoneSameInstant(phonePlace.zone).offset != now.offset ->
                ClockAlert.Travel(phonePlace, shown).takeIf { store.setting(STAY) != phonePlace.id }

            phone.offset != now.offset -> ClockAlert.WrongHour(shown)
            else -> null
        }
    }

    private fun clock(): ZonedDateTime = phoneClock().withZoneSameInstant(place().zone)

    /** What the family may know: enough to follow today, and to expect the next doses. */
    private fun sharedDoses(): SharedDoses {
        val now = clock()
        val book = book(now)
        val doses = (-1..Relative.DAYS_AHEAD).flatMap { book.historyOf(now.toLocalDate().plusDays(it), now).doses }
            .map { SharedDose(it.at, book.dueTime(it.at, now), it.status, it.takenAt) }
        return SharedDoses(now.toInstant(), place(), doses, follows = use() == Use.FOLLOW)
    }

    /** From the day [from] to the day [to], inclusive. */
    fun history(from: LocalDate, to: LocalDate): List<HistoryDay> {
        val now = clock()
        val book = book(now, from)
        return generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.map { book.historyOf(it, now) }.toList()
    }

    /** First day with something to show. */
    fun historyStart(): LocalDate {
        val tracked = store.trackedSince().atZone(clock().zone).toLocalDate()
        return minOf(tracked, store.firstDay() ?: tracked)
    }

    fun take(at: LocalDateTime) {
        val now = clock()
        val book = book(now)
        // Confirmed from the home screen although the alarm should have rung by then.
        val due = book.awaited(now).find { it.at == at }?.let { book.dueTime(at, now) }
        if (due != null && now.toInstant() >= due + RING_TOLERANCE) store.logAlarm(AlarmEntry(at, due, rang = null))
        change { store.record(at, DoseEvent.TAKEN, now.toInstant(), now.offset) }
    }

    fun undo(at: LocalDateTime) = change { store.undo(at, clock().toInstant()) }

    fun snooze(at: LocalDateTime) = change { store.record(at, DoseEvent.REMINDED, clock().toInstant()) }

    fun weeklySchedule(): WeeklySchedule = store.schedule()

    fun saveSchedule(schedule: WeeklySchedule) {
        val now = clock()
        // Missed doses of the old schedule are recorded before moving to the new one.
        val book = book(now)
        change {
            noteMissed(book, now)
            store.saveSchedule(schedule, now.toInstant())
        }
    }

    /** The alarm just fired: records missed doses and returns the dose to ring for. */
    fun onAlarm(): LocalDateTime? {
        val now = clock()
        val book = book(now)
        val toRing = book.agenda(now).toRing
        change {
            noteMissed(book, now)
            toRing.forEach { store.record(it, DoseEvent.REMINDED, now.toInstant()) }
        }
        return toRing.firstOrNull()
    }

    /** A dose missed without ringing leaves a trace in the alarm log. */
    private fun noteMissed(book: DoseBook, now: ZonedDateTime) = book.agenda(now).newlyMissed.forEach {
        store.record(it, DoseEvent.MISSED, now.toInstant())
        store.logAlarm(AlarmEntry(it, book.dueTime(it, now), rang = null))
    }

    /** The phone is really ringing: call it once the sound has started, not when the alarm is requested. */
    fun onRinging() {
        val now = clock()
        val book = book(now)
        book.awaited(now).forEach { store.logAlarm(AlarmEntry(it.at, book.dueTime(it.at, now), now.toInstant())) }
    }

    /** Alarms of the last thirty days, latest first. */
    fun alarmLog(): List<AlarmEntry> = store.alarmLog(clock().toLocalDate().minusDays(30))

    /** Call it whenever the clock, the schedule or the phone itself has changed. */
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
        // Reminder due while the phone was off: ring right away.
        val time = maxOf(next, now.toInstant().plusSeconds(1)).toEpochMilli()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            // The only alarm Android never delays, even in Doze.
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(time, openApp(context)), wake)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, wake)
        }
    }

    private fun change(block: () -> Unit) {
        block()
        schedule()
        versions.value++
        family.request()
    }

    private fun book(
        now: ZonedDateTime,
        from: LocalDate = now.toLocalDate().minusDays(DoseBook.SWEEP_DAYS),
    ) = DoseBook(if (use() == Use.MEDICINE) store.schedule() else WeeklySchedule(emptyMap()), store.records(from), store.trackedSince(), travel())

    private fun travel(): Travel? {
        val from = store.setting(TRAVEL_FROM) ?: return null
        val at = store.setting(TRAVEL_AT) ?: return null
        return Travel(LocalDateTime.parse(from), Instant.ofEpochMilli(at.toLong()))
    }

    companion object {
        /** Gives the alarm time to start. */
        private val RING_TOLERANCE = Duration.ofMinutes(1)

        private const val PLACE = "place"
        private const val STAY = "stay"
        private const val TRAVEL_FROM = "travel_from"
        private const val TRAVEL_AT = "travel_at"

        fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

val Context.reminders: Reminders get() = (applicationContext as TabbaliaApp).reminders
