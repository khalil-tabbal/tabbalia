package io.github.khaliltabbal.tabbalia

import android.content.res.Resources
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class DayOutcome { FUTURE, EMPTY, ONGOING, TAKEN, MISSED }

/** The doses of one day, as shown in the history. */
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

/** Period on display. Each one contains the chosen day: switching views does not lose your place. */
enum class HistoryView(val label: Int) {
    DAY(R.string.view_day) {
        override fun first(day: LocalDate) = day
        override fun after(first: LocalDate) = first.plusDays(1)
        override fun title(first: LocalDate, resources: Resources) = first.asDay()
    },
    WEEK(R.string.view_week) {
        override fun first(day: LocalDate) = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        override fun after(first: LocalDate) = first.plusWeeks(1)
        override fun title(first: LocalDate, resources: Resources) = first.asWeek(resources)
    },
    MONTH(R.string.view_month) {
        override fun first(day: LocalDate) = day.withDayOfMonth(1)
        override fun after(first: LocalDate) = first.plusMonths(1)
        override fun title(first: LocalDate, resources: Resources) = first.asMonth()
    }, ;

    /** First day of the period that contains [day]. */
    abstract fun first(day: LocalDate): LocalDate

    /** First day of the next period. */
    abstract fun after(first: LocalDate): LocalDate

    abstract fun title(first: LocalDate, resources: Resources): String
}
