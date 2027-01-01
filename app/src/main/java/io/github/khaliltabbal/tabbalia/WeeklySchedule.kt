package io.github.khaliltabbal.tabbalia

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime

/** One time of the day. When off, it keeps its time so it can be turned on again later. */
data class Slot(val time: LocalTime, val enabled: Boolean = true) {
    /** Moves by a quarter of an hour, never changing day. */
    fun shift(quarters: Int): Slot {
        val minutes = (time.toSecondOfDay() / 60 + quarters * 15).coerceIn(0, 23 * 60 + 45)
        return copy(time = LocalTime.of(minutes / 60, minutes % 60))
    }
}

/** Reminder times, set separately for each day of the week. */
data class WeeklySchedule(val slots: Map<DayOfWeek, List<Slot>>) {
    val times: Map<DayOfWeek, List<LocalTime>> =
        slots.mapValues { (_, day) -> day.filter { it.enabled }.map { it.time }.distinct().sorted() }

    fun with(day: DayOfWeek, index: Int, slot: Slot): WeeklySchedule {
        val changed = slots[day].orEmpty().toMutableList().apply { set(index, slot) }
        return WeeklySchedule(slots + (day to changed))
    }

    fun add(day: DayOfWeek, time: LocalTime) =
        WeeklySchedule(slots + (day to (slots[day].orEmpty() + Slot(time)).sortedBy { it.time }))

    fun remove(day: DayOfWeek, index: Int) =
        WeeklySchedule(slots + (day to slots[day].orEmpty().filterIndexed { i, _ -> i != index }))

    fun copyToAllDays(day: DayOfWeek) = WeeklySchedule(DayOfWeek.entries.associateWith { slots[day].orEmpty() })

    /**
     * First reminder strictly after [now], in the time zone of [now],
     * or null when no reminder is active.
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
