package io.github.khaliltabbal.tabbalia

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime

/** Horaires des rappels, réglables séparément pour chaque jour de la semaine. */
data class WeeklySchedule(val times: Map<DayOfWeek, List<LocalTime>>) {

    /**
     * Premier rappel strictement après [now], à l'heure du fuseau de [now],
     * ou null si aucun rappel n'est actif.
     */
    fun nextAfter(now: ZonedDateTime): ZonedDateTime? =
        (0L..7L).asSequence()
            .map { now.toLocalDate().plusDays(it) }
            .flatMap { day -> times[day.dayOfWeek].orEmpty().sorted().map { day.atTime(it).atZone(now.zone) } }
            .firstOrNull { it.isAfter(now) }

    companion object {
        private val DEFAULT_TIMES = listOf(7, 10, 13, 16, 19, 22).map { LocalTime.of(it, 0) }

        val DEFAULT = WeeklySchedule(DayOfWeek.entries.associateWith { DEFAULT_TIMES })
    }
}
