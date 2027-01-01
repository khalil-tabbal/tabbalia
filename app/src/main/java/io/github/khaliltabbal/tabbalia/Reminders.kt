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
 * Point d'entrée unique pour confirmer, repousser ou faire sonner une prise. Chaque changement
 * reprogramme le prochain réveil du téléphone : il n'y en a jamais qu'un seul.
 */
class Reminders(private val context: Context, private val phoneClock: () -> ZonedDateTime = ZonedDateTime::now) {
    private val store = DoseStore(context)
    val thoughts = Thoughts(context, store)
    val music = Music(context, store)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val versions = MutableStateFlow(0)

    /** Change après chaque événement, même venu d'une notification : les écrans se relisent. */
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

    /** Pays choisi, ou celui du téléphone tant que personne n'a répondu. */
    private fun place(): Place = chosenPlace() ?: phonePlace()

    private fun chosenPlace(): Place? = store.setting(PLACE)?.let(::Place)

    fun phonePlace() = Place(phoneClock().zone.id)

    /** Les prises déjà notées restent telles quelles ; celles que le changement saute sonnent aussitôt. */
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

    /** « Non, je n'ai pas bougé » : ne plus poser la question pour ce pays-là. */
    fun stayHere() = change { store.saveSettings(STAY to phonePlace().id) }

    /** Le téléphone a changé de fuseau. Rend vrai s'il faut demander à la personne si elle a voyagé. */
    fun onPhoneZoneChanged(): Boolean {
        // De retour au pays, la question pourra se poser de nouveau au prochain voyage.
        change { if (store.setting(STAY) != phonePlace().id) store.saveSettings(STAY to "") }
        return chosenPlace() != null && clockAlert(clock()) is ClockAlert.Travel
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

    fun take(at: LocalDateTime) {
        val now = clock()
        val book = book(now)
        // Confirmée depuis l'accueil alors que l'alarme aurait déjà dû sonner.
        val due = book.awaited(now).find { it.at == at }?.let { book.dueTime(at, now) }
        if (due != null && now.toInstant() >= due + RING_TOLERANCE) store.logAlarm(AlarmEntry(at, due, rang = null))
        change { store.record(at, DoseEvent.TAKEN, now.toInstant(), now.offset) }
    }

    fun undo(at: LocalDateTime) = change { store.undo(at, clock().toInstant()) }

    fun snooze(at: LocalDateTime) = change { store.record(at, DoseEvent.REMINDED, clock().toInstant()) }

    fun weeklySchedule(): WeeklySchedule = store.schedule()

    fun saveSchedule(schedule: WeeklySchedule) {
        val now = clock()
        // Les oublis des anciens horaires sont notés avant de passer aux nouveaux.
        val book = book(now)
        change {
            noteMissed(book, now)
            store.saveSchedule(schedule, now.toInstant())
        }
    }

    /** Le réveil vient de se déclencher : note les oublis et rend la prise pour laquelle sonner. */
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

    /** Une prise oubliée sans avoir sonné laisse une trace dans le journal des alarmes. */
    private fun noteMissed(book: DoseBook, now: ZonedDateTime) = book.agenda(now).newlyMissed.forEach {
        store.record(it, DoseEvent.MISSED, now.toInstant())
        store.logAlarm(AlarmEntry(it, book.dueTime(it, now), rang = null))
    }

    /** Le téléphone sonne vraiment : à appeler une fois le son lancé, pas quand l'alarme est demandée. */
    fun onRinging() {
        val now = clock()
        val book = book(now)
        book.awaited(now).forEach { store.logAlarm(AlarmEntry(it.at, book.dueTime(it.at, now), now.toInstant())) }
    }

    /** Alarmes des trente derniers jours, la plus récente en premier. */
    fun alarmLog(): List<AlarmEntry> = store.alarmLog(clock().toLocalDate().minusDays(30))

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
    ) = DoseBook(store.schedule(), store.records(from), store.trackedSince(), travel())

    private fun travel(): Travel? {
        val from = store.setting(TRAVEL_FROM) ?: return null
        val at = store.setting(TRAVEL_AT) ?: return null
        return Travel(LocalDateTime.parse(from), Instant.ofEpochMilli(at.toLong()))
    }

    companion object {
        /** Laisse à l'alarme le temps de démarrer. */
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
