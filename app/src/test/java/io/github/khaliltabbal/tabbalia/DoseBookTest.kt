package io.github.khaliltabbal.tabbalia

import io.github.khaliltabbal.tabbalia.DoseStatus.DUE
import io.github.khaliltabbal.tabbalia.DoseStatus.LATER
import io.github.khaliltabbal.tabbalia.DoseStatus.MISSED
import io.github.khaliltabbal.tabbalia.DoseStatus.TAKEN
import io.github.khaliltabbal.tabbalia.DoseStatus.UNKNOWN
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DoseBookTest {
    private val gmt = ZoneId.of("GMT")
    private val longAgo = Instant.parse("2027-01-01T00:00:00Z")

    private fun at(day: Int, hour: Int, minute: Int = 0): ZonedDateTime =
        ZonedDateTime.of(2027, 1, day, hour, minute, 0, 0, gmt)

    private fun planned(day: Int, hour: Int, minute: Int = 0): LocalDateTime = at(day, hour, minute).toLocalDateTime()

    private fun book(
        vararg taken: Pair<LocalDateTime, ZonedDateTime>,
        reminded: Map<LocalDateTime, ZonedDateTime> = emptyMap(),
        since: Instant = longAgo,
        schedule: WeeklySchedule = WeeklySchedule.DEFAULT,
    ) = DoseBook(
        schedule,
        taken.toMap().mapValues { DoseRecord(DoseEvent.TAKEN, it.value.toInstant()) } +
            reminded.mapValues { DoseRecord(DoseEvent.REMINDED, it.value.toInstant()) },
        since,
    )

    private fun DoseBook.statuses(now: ZonedDateTime) = dosesOn(now.toLocalDate(), now).map { it.status }

    @Test
    fun `each of the six daily doses has its own state`() {
        val book = book(planned(14, 7) to at(14, 7, 4))
        assertEquals(listOf(TAKEN, MISSED, DUE, LATER, LATER, LATER), book.statuses(at(14, 13)))
    }

    @Test
    fun `a dose can be confirmed for an hour and is then missed`() {
        assertEquals(LATER, book().statuses(at(14, 12, 59))[2])
        assertEquals(DUE, book().statuses(at(14, 13))[2])
        assertEquals(DUE, book().statuses(at(14, 13, 59))[2])
        assertEquals(MISSED, book().statuses(at(14, 14))[2])
    }

    @Test
    fun `doses from before the installation are not missed`() {
        val book = book(since = at(14, 11).toInstant())
        assertEquals(listOf(UNKNOWN, UNKNOWN, DUE, LATER, LATER, LATER), book.statuses(at(14, 13)))
    }

    @Test
    fun `when the time comes the home screen asks to take the medicine`() {
        assertEquals(Headline.TakeNow(Dose(planned(14, 13), DUE)), book().headline(at(14, 13)))
    }

    @Test
    fun `after confirming the home screen shows the time and the next dose`() {
        val takenAt = at(14, 13, 2)
        assertEquals(
            Headline.JustTaken(Dose(planned(14, 13), TAKEN, takenAt.toLocalTime()), next = at(14, 16)),
            book(planned(14, 13) to takenAt).headline(at(14, 13, 2)),
        )
    }

    @Test
    fun `after a missed dose the home screen announces the next one`() {
        assertEquals(Headline.Waiting(at(14, 16)), book().headline(at(14, 14)))
    }

    @Test
    fun `in the morning the home screen moves on from the previous day`() {
        val book = book(planned(13, 22) to at(13, 22, 5))
        assertEquals(Headline.Waiting(at(14, 7)), book.headline(at(14, 6)))
    }

    @Test
    fun `a late evening dose can still be confirmed after midnight`() {
        val late = WeeklySchedule(DayOfWeek.entries.associateWith { listOf(Slot(LocalTime.of(23, 30))) })
        assertEquals(
            Headline.TakeNow(Dose(planned(14, 23, 30), DUE)),
            book(schedule = late).headline(at(15, 0, 10)),
        )
    }

    @Test
    fun `without a schedule there is nothing to announce`() {
        assertEquals(Headline.Waiting(null), book(schedule = WeeklySchedule(emptyMap())).headline(at(14, 13)))
    }

    @Test
    fun `the alarm rings on time then every ten minutes until answered`() {
        val today = at(14, 11).toInstant()
        assertEquals(at(14, 13).toInstant(), book(since = today).nextWake(at(14, 12)))
        assertEquals(listOf(planned(14, 13)), book(since = today).agenda(at(14, 13)).toRing)

        val rung = book(reminded = mapOf(planned(14, 13) to at(14, 13)), since = today)
        assertEquals(emptyList<LocalDateTime>(), rung.agenda(at(14, 13, 5)).toRing)
        assertEquals(at(14, 13, 10).toInstant(), rung.nextWake(at(14, 13, 5)))
        assertEquals(listOf(planned(14, 13)), rung.agenda(at(14, 13, 10)).toRing)
    }

    @Test
    fun `after an hour the dose is missed and stops ringing`() {
        val today = at(14, 11).toInstant()
        val book = book(reminded = mapOf(planned(14, 13) to at(14, 13, 55)), since = today)
        assertEquals(at(14, 14).toInstant(), book.nextWake(at(14, 13, 56)))
        assertEquals(Agenda(toRing = emptyList(), newlyMissed = listOf(planned(14, 13))), book.agenda(at(14, 14)))
    }

    @Test
    fun `a confirmed dose no longer rings`() {
        val book = book(planned(14, 13) to at(14, 13, 2), since = at(14, 11).toInstant())
        assertEquals(Agenda(emptyList(), emptyList()), book.agenda(at(14, 13, 10)))
        assertEquals(at(14, 16).toInstant(), book.nextWake(at(14, 13, 10)))
    }

    @Test
    fun `doses missed while the phone was off are recorded`() {
        val missed = book(since = at(13, 20).toInstant()).agenda(at(14, 13)).newlyMissed
        assertEquals(listOf(planned(13, 22), planned(14, 7), planned(14, 10)), missed)
    }

    @Test
    fun `the dose in progress at first launch does not ring`() {
        val book = book(since = at(14, 13, 20).toInstant())
        assertEquals(Headline.TakeNow(Dose(planned(14, 13), DUE)), book.headline(at(14, 13, 20)))
        assertEquals(Agenda(emptyList(), emptyList()), book.agenda(at(14, 13, 20)))
        assertEquals(at(14, 16).toInstant(), book.nextWake(at(14, 13, 20)))
    }

    @Test
    fun `after a trip west a confirmed dose does not come back`() {
        // Taken at 1 pm in Paris, noon in Morocco: at 1 pm in Morocco, nothing rings.
        val paris = at(14, 13).withZoneSameLocal(ZoneId.of("Europe/Paris"))
        val book = book(planned(14, 13) to paris, since = at(14, 11).toInstant())
        assertEquals(emptyList<LocalDateTime>(), book.agenda(at(14, 13)).toRing)
    }

    @Test
    fun `the history sums up each day`() {
        val taken = listOf(7, 10, 13, 16, 19, 22).map { planned(13, it) to at(13, it, 4) } + (planned(14, 7) to at(14, 7, 4))
        val book = book(*taken.toTypedArray(), since = at(12, 20).toInstant())
        val now = at(14, 7, 30)
        fun outcome(day: Int) = book.historyOf(at(day, 0).toLocalDate(), now).outcome(now.toLocalDate())
        assertEquals(
            listOf(DayOutcome.EMPTY, DayOutcome.MISSED, DayOutcome.TAKEN, DayOutcome.ONGOING, DayOutcome.FUTURE),
            (11..15).map(::outcome),
        )
    }

    @Test
    fun `the history hides times from before the current schedule`() {
        val book = book(planned(14, 7) to at(14, 7, 4), since = at(14, 11).toInstant())
        assertEquals(listOf(7, 13, 16, 19, 22), book.historyOf(at(14, 0).toLocalDate(), at(14, 13)).doses.map { it.at.hour })
    }
}
