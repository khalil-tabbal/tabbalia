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
            Headline.JustTaken(Dose(planned(14, 13), TAKEN, takenAt.toLocalTime()), next = at(14, 16)),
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
        val late = WeeklySchedule(DayOfWeek.entries.associateWith { listOf(Slot(LocalTime.of(23, 30))) })
        assertEquals(
            Headline.TakeNow(Dose(planned(14, 23, 30), DUE)),
            book(schedule = late).headline(at(15, 0, 10)),
        )
    }

    @Test
    fun `sans horaire il n'y a rien a annoncer`() {
        assertEquals(Headline.Waiting(null), book(schedule = WeeklySchedule(emptyMap())).headline(at(14, 13)))
    }

    @Test
    fun `l'alarme sonne a l'heure puis toutes les dix minutes sans reponse`() {
        val today = at(14, 11).toInstant()
        assertEquals(at(14, 13).toInstant(), book(since = today).nextWake(at(14, 12)))
        assertEquals(listOf(planned(14, 13)), book(since = today).agenda(at(14, 13)).toRing)

        val rung = book(reminded = mapOf(planned(14, 13) to at(14, 13)), since = today)
        assertEquals(emptyList<LocalDateTime>(), rung.agenda(at(14, 13, 5)).toRing)
        assertEquals(at(14, 13, 10).toInstant(), rung.nextWake(at(14, 13, 5)))
        assertEquals(listOf(planned(14, 13)), rung.agenda(at(14, 13, 10)).toRing)
    }

    @Test
    fun `au bout d'une heure la prise est notee oubliee et ne sonne plus`() {
        val today = at(14, 11).toInstant()
        val book = book(reminded = mapOf(planned(14, 13) to at(14, 13, 55)), since = today)
        assertEquals(at(14, 14).toInstant(), book.nextWake(at(14, 13, 56)))
        assertEquals(Agenda(toRing = emptyList(), newlyMissed = listOf(planned(14, 13))), book.agenda(at(14, 14)))
    }

    @Test
    fun `une prise confirmee ne sonne plus`() {
        val book = book(planned(14, 13) to at(14, 13, 2), since = at(14, 11).toInstant())
        assertEquals(Agenda(emptyList(), emptyList()), book.agenda(at(14, 13, 10)))
        assertEquals(at(14, 16).toInstant(), book.nextWake(at(14, 13, 10)))
    }

    @Test
    fun `les oublis pendant que le telephone etait eteint sont notes`() {
        val missed = book(since = at(13, 20).toInstant()).agenda(at(14, 13)).newlyMissed
        assertEquals(listOf(planned(13, 22), planned(14, 7), planned(14, 10)), missed)
    }

    @Test
    fun `la prise en cours a la premiere ouverture ne declenche pas l'alarme`() {
        val book = book(since = at(14, 13, 20).toInstant())
        assertEquals(Headline.TakeNow(Dose(planned(14, 13), DUE)), book.headline(at(14, 13, 20)))
        assertEquals(Agenda(emptyList(), emptyList()), book.agenda(at(14, 13, 20)))
        assertEquals(at(14, 16).toInstant(), book.nextWake(at(14, 13, 20)))
    }

    @Test
    fun `apres un voyage vers l'ouest la prise deja confirmee ne revient pas`() {
        // Pris à 13h à Paris, soit midi au Maroc : à 13h au Maroc, rien ne sonne.
        val paris = at(14, 13).withZoneSameLocal(ZoneId.of("Europe/Paris"))
        val book = book(planned(14, 13) to paris, since = at(14, 11).toInstant())
        assertEquals(emptyList<LocalDateTime>(), book.agenda(at(14, 13)).toRing)
    }

    @Test
    fun `l'historique resume chaque jour`() {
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
    fun `l'historique ne montre pas les heures d'avant les horaires actuels`() {
        val book = book(planned(14, 7) to at(14, 7, 4), since = at(14, 11).toInstant())
        assertEquals(listOf(7, 13, 16, 19, 22), book.historyOf(at(14, 0).toLocalDate(), at(14, 13)).doses.map { it.at.hour })
    }
}
