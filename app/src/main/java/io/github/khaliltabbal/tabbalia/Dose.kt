package io.github.khaliltabbal.tabbalia

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Délai après lequel une prise non confirmée est notée oubliée. */
val MISSED_AFTER: Duration = Duration.ofHours(1)

enum class DoseStatus {
    /** L'heure du rappel n'est pas encore arrivée. */
    LATER,

    /** C'est l'heure, la prise peut être confirmée. */
    DUE,
    TAKEN,
    MISSED,

    /** Rappel antérieur à la première ouverture de l'application : on ne sait rien. */
    UNKNOWN,
}

/**
 * Une prise prévue. Elle est identifiée par son jour et son heure tels que lus sur l'horloge :
 * « 13h le 14 janvier » reste la même prise si le téléphone change de pays.
 */
data class Dose(val at: LocalDateTime, val status: DoseStatus, val takenAt: Instant? = null)

/** Ce que l'écran d'accueil met en avant. */
sealed interface Headline {
    data class TakeNow(val dose: Dose) : Headline
    data class JustTaken(val dose: Dose, val next: ZonedDateTime?) : Headline
    data class Waiting(val next: ZonedDateTime?) : Headline
}

/** État des prises à un instant donné. */
class DoseBook(
    private val schedule: WeeklySchedule,
    /** Prises confirmées, avec l'instant de la confirmation. */
    private val taken: Map<LocalDateTime, Instant>,
    /** Première ouverture de l'application. */
    private val trackedSince: Instant,
) {
    fun dosesOn(day: LocalDate, now: ZonedDateTime): List<Dose> =
        schedule.times[day.dayOfWeek].orEmpty().sorted().map { dose(day.atTime(it), now) }

    fun headline(now: ZonedDateTime): Headline {
        // Hier compte aussi : une prise de 23h30 reste à confirmer après minuit.
        val recent = dosesOn(now.toLocalDate().minusDays(1), now) + dosesOn(now.toLocalDate(), now)
        recent.firstOrNull { it.status == DoseStatus.DUE }?.let { return Headline.TakeNow(it) }

        val next = schedule.nextAfter(now)
        val last = recent.lastOrNull { it.status != DoseStatus.LATER }
        val isToday = last?.at?.toLocalDate() == now.toLocalDate()
        return if (last?.status == DoseStatus.TAKEN && isToday) {
            Headline.JustTaken(last, next)
        } else {
            Headline.Waiting(next)
        }
    }

    private fun dose(at: LocalDateTime, now: ZonedDateTime): Dose {
        val takenAt = taken[at]
        val due = at.atZone(now.zone).toInstant()
        val status = when {
            takenAt != null -> DoseStatus.TAKEN
            now.toInstant() < due -> DoseStatus.LATER
            now.toInstant() < due + MISSED_AFTER -> DoseStatus.DUE
            due < trackedSince -> DoseStatus.UNKNOWN
            else -> DoseStatus.MISSED
        }
        return Dose(at, status, takenAt)
    }
}

fun Instant.hourIn(zone: ZoneId): String = atZone(zone).toLocalTime().asHour()
