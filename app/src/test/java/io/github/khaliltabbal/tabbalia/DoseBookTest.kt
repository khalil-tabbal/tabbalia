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
        since: Instant = longAgo,
        schedule: WeeklySchedule = WeeklySchedule.DEFAULT,
    ) = DoseBook(schedule, taken.toMap().mapValues { it.value.toInstant() }, since)

    private fun DoseBook.statuses(now: ZonedDateTime) = dosesOn(now.toLocalDate(), now).map { it.status }

    @Test
    fun `les six prises du jour ont chacune leur etat`() {
        val book = book(planned(14, 7) to at(14, 7, 4))
        assertEquals(listOf(TAKEN, MISSED, DUE, LATER, LATER, LATER), book.statuses(at(14, 13)))
    }

    @Test
    fun `une prise est a confirmer pendant une heure puis oubliee`() {
        assertEquals(LATER, book().statuses(at(14, 12, 59))[2])
        assertEquals(DUE, book().statuses(at(14, 13))[2])
        assertEquals(DUE, book().statuses(at(14, 13, 59))[2])
        assertEquals(MISSED, book().statuses(at(14, 14))[2])
    }

    @Test
    fun `les prises d'avant l'installation ne sont pas des oublis`() {
        val book = book(since = at(14, 11).toInstant())
        assertEquals(listOf(UNKNOWN, UNKNOWN, DUE, LATER, LATER, LATER), book.statuses(at(14, 13)))
    }

    @Test
    fun `a l'heure l'accueil demande de prendre le medicament`() {
        assertEquals(Headline.TakeNow(Dose(planned(14, 13), DUE)), book().headline(at(14, 13)))
    }

    @Test
    fun `apres confirmation l'accueil dit l'heure et la prochaine prise`() {
        val takenAt = at(14, 13, 2)
        assertEquals(
            Headline.JustTaken(Dose(planned(14, 13), TAKEN, takenAt.toInstant()), next = at(14, 16)),
            book(planned(14, 13) to takenAt).headline(at(14, 13, 2)),
        )
    }

    @Test
    fun `apres un oubli l'accueil annonce la prochaine prise`() {
        assertEquals(Headline.Waiting(at(14, 16)), book().headline(at(14, 14)))
    }

    @Test
    fun `le matin l'accueil ne reste pas sur la prise de la veille`() {
        val book = book(planned(13, 22) to at(13, 22, 5))
        assertEquals(Headline.Waiting(at(14, 7)), book.headline(at(14, 6)))
    }

    @Test
    fun `une prise de fin de soiree reste a confirmer apres minuit`() {
        val late = WeeklySchedule(DayOfWeek.entries.associateWith { listOf(LocalTime.of(23, 30)) })
        assertEquals(
            Headline.TakeNow(Dose(planned(14, 23, 30), DUE)),
            book(schedule = late).headline(at(15, 0, 10)),
        )
    }

    @Test
    fun `sans horaire il n'y a rien a annoncer`() {
        assertEquals(Headline.Waiting(null), book(schedule = WeeklySchedule(emptyMap())).headline(at(14, 13)))
    }
}
