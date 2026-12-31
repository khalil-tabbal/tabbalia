package io.github.khaliltabbal.tabbalia

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class DayOutcome { FUTURE, EMPTY, ONGOING, TAKEN, MISSED }

/** Les prises d'un jour, telles que l'historique les montre. */
data class HistoryDay(val date: LocalDate, val doses: List<Dose>) {
    val taken = doses.count { it.status == DoseStatus.TAKEN }
    val missed = doses.count { it.status == DoseStatus.MISSED }

    fun outcome(today: LocalDate): DayOutcome = when {
        date > today -> DayOutcome.FUTURE
        doses.isEmpty() -> DayOutcome.EMPTY
        missed > 0 -> DayOutcome.MISSED
        taken == doses.size -> DayOutcome.TAKEN
        else -> DayOutcome.ONGOING
    }
}

/** Période affichée. Chacune contient le jour choisi : changer de vue ne perd pas sa place. */
enum class HistoryView(val label: Int) {
    DAY(R.string.view_day) {
        override fun first(day: LocalDate) = day
        override fun after(first: LocalDate) = first.plusDays(1)
        override fun title(first: LocalDate) = first.asDay()
    },
    WEEK(R.string.view_week) {
        override fun first(day: LocalDate) = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        override fun after(first: LocalDate) = first.plusWeeks(1)
        override fun title(first: LocalDate) = first.asWeek()
    },
    MONTH(R.string.view_month) {
        override fun first(day: LocalDate) = day.withDayOfMonth(1)
        override fun after(first: LocalDate) = first.plusMonths(1)
        override fun title(first: LocalDate) = first.asMonth()
    }, ;

    /** Premier jour de la période qui contient [day]. */
    abstract fun first(day: LocalDate): LocalDate

    /** Premier jour de la période suivante. */
    abstract fun after(first: LocalDate): LocalDate

    abstract fun title(first: LocalDate): String
}
