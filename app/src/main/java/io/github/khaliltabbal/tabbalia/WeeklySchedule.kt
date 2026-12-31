package io.github.khaliltabbal.tabbalia

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime

/** Un horaire du jour. Arrêté, il garde son heure pour être réactivé plus tard. */
data class Slot(val time: LocalTime, val enabled: Boolean = true) {
    /** Décale d'un quart d'heure, sans jamais changer de jour. */
    fun shift(quarters: Int): Slot {
        val minutes = (time.toSecondOfDay() / 60 + quarters * 15).coerceIn(0, 23 * 60 + 45)
        return copy(time = LocalTime.of(minutes / 60, minutes % 60))
    }
}

/** Horaires des rappels, réglables séparément pour chaque jour de la semaine. */
data class WeeklySchedule(val slots: Map<DayOfWeek, List<Slot>>) {
    val times: Map<DayOfWeek, List<LocalTime>> =
        slots.mapValues { (_, day) -> day.filter { it.enabled }.map { it.time }.distinct().sorted() }

    fun with(day: DayOfWeek, index: Int, slot: Slot): WeeklySchedule {
        val changed = slots[day].orEmpty().toMutableList().apply { set(index, slot) }
        return WeeklySchedule(slots + (day to changed))
    }

    fun copyToAllDays(day: DayOfWeek) = WeeklySchedule(DayOfWeek.entries.associateWith { slots[day].orEmpty() })

    /**
     * Premier rappel strictement après [now], à l'heure du fuseau de [now],
     * ou null si aucun rappel n'est actif.
     */
    fun nextAfter(now: ZonedDateTime): ZonedDateTime? =
        (0L..7L).asSequence()
            .map { now.toLocalDate().plusDays(it) }
            .flatMap { day -> times[day.dayOfWeek].orEmpty().map { day.atTime(it).atZone(now.zone) } }
            .firstOrNull { it.isAfter(now) }

    companion object {
        private val DEFAULT_SLOTS = listOf(7, 10, 13, 16, 19, 22).map { Slot(LocalTime.of(it, 0)) }

        val DEFAULT = WeeklySchedule(DayOfWeek.entries.associateWith { DEFAULT_SLOTS })
    }
}
