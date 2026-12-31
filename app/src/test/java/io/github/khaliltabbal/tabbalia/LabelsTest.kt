package io.github.khaliltabbal.tabbalia

import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LabelsTest {
    private fun at(day: Int, hour: Int, minute: Int = 0, zone: String = "GMT") =
        ZonedDateTime.of(2027, 1, day, hour, minute, 0, 0, ZoneId.of(zone))

    @Test
    fun `les heures pleines s'ecrivent sans minutes`() {
        assertEquals("7h", LocalTime.of(7, 0).asHour())
        assertEquals("13h02", LocalTime.of(13, 2).asHour())
    }

    @Test
    fun `la date est ecrite en toutes lettres`() {
        assertEquals("Jeudi 14 janvier", at(14, 13).toLocalDate().asDay())
    }

    @Test
    fun `le prochain rappel dit le jour seulement s'il change`() {
        assertEquals("16h", at(14, 16).asNext(at(14, 13)))
        assertEquals("demain à 7h", at(15, 7).asNext(at(14, 22)))
        assertEquals("lundi à 7h", at(18, 7).asNext(at(14, 22)))
    }

    @Test
    fun `l'horloge nomme le pays et le decalage`() {
        assertEquals("France : 14h00 (GMT+1)", at(14, 14, zone = "Europe/Paris").asClock("France"))
        assertEquals("Canada : 9h05 (GMT-5)", at(14, 9, 5, "America/Toronto").asClock("Canada"))
        assertEquals("13h00 (GMT)", at(14, 13).asClock(null))
    }

    @Test
    fun `les periodes de l'historique se lisent en francais`() {
        assertEquals("Vendredi 1er janvier", LocalDate.of(2027, 1, 1).asDay())
        assertEquals("Du 11 au 17 janvier", LocalDate.of(2027, 1, 11).asWeek())
        assertEquals("Du 28 décembre au 3 janvier", LocalDate.of(2026, 12, 28).asWeek())
        assertEquals("Janvier 2027", LocalDate.of(2027, 1, 1).asMonth())
        assertEquals("Jeu. 14", LocalDate.of(2027, 1, 14).asShortDay())
    }
}
