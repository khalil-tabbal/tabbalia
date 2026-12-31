package io.github.khaliltabbal.tabbalia

import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LabelsTest {
    private val resources = RuntimeEnvironment.getApplication().resources

    private fun at(day: Int, hour: Int, minute: Int = 0, zone: String = "GMT") =
        ZonedDateTime.of(2027, 1, day, hour, minute, 0, 0, ZoneId.of(zone))

    @Test
    fun `full hours are written without minutes`() {
        assertEquals("7h", LocalTime.of(7, 0).asHour())
        assertEquals("13h02", LocalTime.of(13, 2).asHour())
    }

    @Test
    fun `the date is written in full`() {
        assertEquals("Jeudi 14 janvier", at(14, 13).toLocalDate().asDay())
    }

    @Test
    fun `the next reminder only names the day when it changes`() {
        assertEquals("16h", at(14, 16).asNext(resources, at(14, 13)))
        assertEquals("demain à\u00A07h", at(15, 7).asNext(resources, at(14, 22)))
        assertEquals("lundi à\u00A07h", at(18, 7).asNext(resources, at(14, 22)))
    }

    @Test
    fun `the clock names the country and the offset`() {
        assertEquals("France : 14h00 (GMT+1)", at(14, 14, zone = "Europe/Paris").asClock("France"))
        assertEquals("Canada : 9h05 (GMT-5)", at(14, 9, 5, "America/Toronto").asClock("Canada"))
        assertEquals("13h00 (GMT)", at(14, 13).asClock(null))
    }

    @Test
    fun `history periods read well in French`() {
        assertEquals("Vendredi 1er janvier", LocalDate.of(2027, 1, 1).asDay())
        assertEquals("Du 11 au 17 janvier", LocalDate.of(2027, 1, 11).asWeek(resources))
        assertEquals("Du 28 décembre au 3 janvier", LocalDate.of(2026, 12, 28).asWeek(resources))
        assertEquals("Janvier 2027", LocalDate.of(2027, 1, 1).asMonth())
        assertEquals("Jeu. 14", LocalDate.of(2027, 1, 14).asShortDay())
    }
}
