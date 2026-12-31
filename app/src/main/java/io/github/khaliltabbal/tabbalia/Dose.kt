package io.github.khaliltabbal.tabbalia

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Délai après lequel une prise non confirmée est notée oubliée. */
val MISSED_AFTER: Duration = Duration.ofHours(1)

/** Délai avant de sonner de nouveau, après une alarme sans réponse ou « Rappeler dans 10 minutes ». */
val RING_AGAIN_AFTER: Duration = Duration.ofMinutes(10)

enum class DoseStatus {
    /** L'heure du rappel n'est pas encore arrivée. */
    LATER,

    /** C'est l'heure, la prise peut être confirmée. */
    DUE,
    TAKEN,
    MISSED,

    /** Heure passée avant que ce rappel n'existe : ce n'est pas un oubli. */
    UNKNOWN,
}

/**
 * Une prise prévue. Elle est identifiée par son jour et son heure tels que lus sur l'horloge :
 * « 13h le 14 janvier » reste la même prise si le téléphone change de pays.
 */
data class Dose(val at: LocalDateTime, val status: DoseStatus, val takenAt: LocalTime? = null)

/**
 * Dernière chose arrivée à une prise, à garder d'un lancement à l'autre. Le décalage horaire garde
 * l'heure lue à ce moment-là : « pris à 13h02 » ne change pas après un voyage.
 */
data class DoseRecord(val event: DoseEvent, val moment: Instant, val offset: ZoneOffset? = null)

/** Dernier changement de pays : [from] est l'heure de l'ancien pays à cet instant. */
data class Travel(val from: LocalDateTime, val at: Instant)

enum class DoseEvent {
    /** L'alarme a sonné, ou a été repoussée. */
    REMINDED,
    TAKEN,
    MISSED,
}

/** Ce qu'il y a à faire à un instant donné. */
data class Agenda(val toRing: List<LocalDateTime>, val newlyMissed: List<LocalDateTime>)

/** Ce que l'écran d'accueil met en avant. */
sealed interface Headline {
    data class TakeNow(val dose: Dose) : Headline
    data class JustTaken(val dose: Dose, val next: ZonedDateTime?) : Headline
    data class Waiting(val next: ZonedDateTime?) : Headline
}

/** État des prises à un instant donné. */
class DoseBook(
    private val schedule: WeeklySchedule,
    private val records: Map<LocalDateTime, DoseRecord>,
    /** Début de validité de ces horaires : première ouverture de l'application, ou dernier réglage. */
    private val trackedSince: Instant,
    private val travel: Travel? = null,
) {
    fun dosesOn(day: LocalDate, now: ZonedDateTime): List<Dose> =
        (schedule.times[day.dayOfWeek].orEmpty().map(day::atTime) + settledOn(day)).distinct().sorted().map { dose(it, now) }

    /** Ce qui s'est passé ce jour-là : les heures sans rappel actif n'y sont pas. */
    fun historyOf(day: LocalDate, now: ZonedDateTime) =
        HistoryDay(day, dosesOn(day, now).filter { it.status != DoseStatus.UNKNOWN })

    /** Une prise confirmée ou oubliée reste visible même si son horaire a été changé depuis. */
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

    /** Prochaine prise à faire. En allant vers l'ouest, 13h revient : si elle est déjà prise, on la passe. */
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

    /** Prochain instant où il faudra sonner ou noter un oubli, ou null si aucun rappel n'est actif. */
    fun nextWake(now: ZonedDateTime): Instant? {
        val pending = awaited(now)
            .map { minOf(ringTime(it.at, now), dueTime(it.at, now) + MISSED_AFTER) }
        return (pending + listOfNotNull(next(now)?.toInstant())).minOrNull()
    }

    /** Prises qui doivent sonner. Celle dont l'heure était déjà passée se confirme sans alarme. */
    private fun awaited(now: ZonedDateTime): List<Dose> =
        recentDoses(now).filter { it.status == DoseStatus.DUE && isTracked(it.at, now) }

    private fun isTracked(at: LocalDateTime, now: ZonedDateTime) =
        at in records || dueTime(at, now) >= trackedSince

    private fun ringTime(at: LocalDateTime, now: ZonedDateTime): Instant {
        val planned = dueTime(at, now)
        val reminded = records[at]?.takeIf { it.event == DoseEvent.REMINDED } ?: return planned
        // Un voyage vers l'ouest fait revenir la même heure : l'alarme attend alors l'heure prévue.
        return maxOf(planned, reminded.moment + RING_AGAIN_AFTER)
    }

    /** Une heure sautée en changeant de pays sonne à l'arrivée : elle n'est ni perdue ni oubliée. */
    private fun dueTime(at: LocalDateTime, now: ZonedDateTime): Instant {
        val planned = at.atZone(now.zone).toInstant()
        return if (travel != null && at > travel.from && planned < travel.at) travel.at else planned
    }

    /** Hier compte aussi : une prise de 23h30 reste à confirmer après minuit. */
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
        /** Les oublis plus anciens ne sont plus notés (téléphone resté éteint très longtemps). */
        const val SWEEP_DAYS = 31L

        /** Bien plus de prises qu'aucun voyage ne peut en faire revenir. */
        private const val MAX_SKIPPED = 50
    }
}
