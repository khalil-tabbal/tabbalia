package io.github.khaliltabbal.tabbalia

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Time after which an unconfirmed dose is marked as missed. */
val MISSED_AFTER: Duration = Duration.ofHours(1)

/** Time before ringing again, after an unanswered alarm or a snooze. */
val RING_AGAIN_AFTER: Duration = Duration.ofMinutes(10)

enum class DoseStatus {
    /** The reminder is still ahead. */
    LATER,

    /** It is time: the dose can be confirmed. */
    DUE,
    TAKEN,
    MISSED,

    /** This time had passed before the reminder existed: not a missed dose. */
    UNKNOWN,
}

/**
 * A planned dose, identified by its day and time as read on the clock:
 * "1 pm on January 14" stays the same dose when the phone changes country.
 */
data class Dose(val at: LocalDateTime, val status: DoseStatus, val takenAt: LocalTime? = null)

/**
 * Last thing that happened to a dose, kept between launches. The offset preserves the time read
 * at that moment: "taken at 13:02" does not change after a trip.
 */
data class DoseRecord(val event: DoseEvent, val moment: Instant, val offset: ZoneOffset? = null)

/** Last change of country: [from] is the time in the previous country at that instant. */
data class Travel(val from: LocalDateTime, val at: Instant)

enum class DoseEvent {
    /** The alarm rang, or was snoozed. */
    REMINDED,
    TAKEN,
    MISSED,
}

/** What needs doing at a given instant. */
data class Agenda(val toRing: List<LocalDateTime>, val newlyMissed: List<LocalDateTime>)

/** What the home screen highlights. */
sealed interface Headline {
    data class TakeNow(val dose: Dose) : Headline
    data class JustTaken(val dose: Dose, val next: ZonedDateTime?) : Headline
    data class Waiting(val next: ZonedDateTime?) : Headline
}

/** State of the doses at a given instant. */
class DoseBook(
    private val schedule: WeeklySchedule,
    private val records: Map<LocalDateTime, DoseRecord>,
    /** When this schedule took effect: first launch of the app, or last change. */
    private val trackedSince: Instant,
    private val travel: Travel? = null,
) {
    fun dosesOn(day: LocalDate, now: ZonedDateTime): List<Dose> =
        (schedule.times[day.dayOfWeek].orEmpty().map(day::atTime) + settledOn(day)).distinct().sorted().map { dose(it, now) }

    /** What happened that day: times without an active reminder are left out. */
    fun historyOf(day: LocalDate, now: ZonedDateTime) =
        HistoryDay(day, dosesOn(day, now).filter { it.status != DoseStatus.UNKNOWN })

    /** A taken or missed dose stays visible even if its schedule changed since. */
    private fun settledOn(day: LocalDate): List<LocalDateTime> =
        records.filter { (at, record) -> at.toLocalDate() == day && record.event != DoseEvent.REMINDED }.keys.toList()

    fun headline(now: ZonedDateTime): Headline {
        val recent = recentDoses(now)
        recent.firstOrNull { it.status == DoseStatus.DUE }?.let { return Headline.TakeNow(it) }

        val next = next(now)
        val last = recent.lastOrNull { it.status != DoseStatus.LATER }
        val isToday = last?.at?.toLocalDate() == now.toLocalDate()
        return if (last?.status == DoseStatus.TAKEN && isToday) {
            Headline.JustTaken(last, next)
        } else {
            Headline.Waiting(next)
        }
    }

    /** Next dose to take. Travelling west, 1 pm comes back: skip it if already taken. */
    private fun next(now: ZonedDateTime): ZonedDateTime? =
        generateSequence(schedule.nextAfter(now)) { schedule.nextAfter(it) }
            .take(MAX_SKIPPED)
            .firstOrNull { records[it.toLocalDateTime()]?.event.let { event -> event == null || event == DoseEvent.REMINDED } }

    fun agenda(now: ZonedDateTime): Agenda {
        val firstDay = maxOf(
            trackedSince.atZone(now.zone).toLocalDate(),
            now.toLocalDate().minusDays(SWEEP_DAYS),
        )
        val missed = generateSequence(firstDay) { it.plusDays(1) }
            .takeWhile { it <= now.toLocalDate() }
            .flatMap { dosesOn(it, now) }
            .filter { it.status == DoseStatus.MISSED && records[it.at]?.event != DoseEvent.MISSED }
            .map { it.at }
            .toList()
        val toRing = awaited(now).map { it.at }.filter { ringTime(it, now) <= now.toInstant() }
        return Agenda(toRing, missed)
    }

    /** Next instant to ring or to mark a dose as missed, or null when no reminder is active. */
    fun nextWake(now: ZonedDateTime): Instant? {
        val pending = awaited(now)
            .map { minOf(ringTime(it.at, now), dueTime(it.at, now) + MISSED_AFTER) }
        return (pending + listOfNotNull(next(now)?.toInstant())).minOrNull()
    }

    /** Doses that must ring. One whose time had already passed is confirmed without an alarm. */
    fun awaited(now: ZonedDateTime): List<Dose> =
        recentDoses(now).filter { it.status == DoseStatus.DUE && isTracked(it.at, now) }

    private fun isTracked(at: LocalDateTime, now: ZonedDateTime) =
        at in records || dueTime(at, now) >= trackedSince

    private fun ringTime(at: LocalDateTime, now: ZonedDateTime): Instant {
        val planned = dueTime(at, now)
        val reminded = records[at]?.takeIf { it.event == DoseEvent.REMINDED } ?: return planned
        // Travelling west brings the same time back: the alarm then waits for the planned time.
        return maxOf(planned, reminded.moment + RING_AGAIN_AFTER)
    }

    /** A time skipped by changing country rings on arrival: neither lost nor missed. */
    fun dueTime(at: LocalDateTime, now: ZonedDateTime): Instant {
        val planned = at.atZone(now.zone).toInstant()
        return if (travel != null && at > travel.from && planned < travel.at) travel.at else planned
    }

    /** Yesterday counts too: a dose at 23:30 can still be confirmed after midnight. */
    private fun recentDoses(now: ZonedDateTime): List<Dose> =
        dosesOn(now.toLocalDate().minusDays(1), now) + dosesOn(now.toLocalDate(), now)

    private fun dose(at: LocalDateTime, now: ZonedDateTime): Dose {
        val record = records[at]
        val due = dueTime(at, now)
        val status = when {
            record?.event == DoseEvent.TAKEN -> DoseStatus.TAKEN
            record?.event == DoseEvent.MISSED -> DoseStatus.MISSED
            now.toInstant() < due -> DoseStatus.LATER
            now.toInstant() < due + MISSED_AFTER -> DoseStatus.DUE
            !isTracked(at, now) -> DoseStatus.UNKNOWN
            else -> DoseStatus.MISSED
        }
        return Dose(at, status, record?.takeIf { status == DoseStatus.TAKEN }?.hour(now))
    }

    private fun DoseRecord.hour(now: ZonedDateTime) = moment.atZone(offset ?: now.zone).toLocalTime()

    companion object {
        /** Older missed doses are no longer recorded (phone left off for very long). */
        const val SWEEP_DAYS = 31L

        /** Far more doses than any trip can bring back. */
        private const val MAX_SKIPPED = 50
    }
}
