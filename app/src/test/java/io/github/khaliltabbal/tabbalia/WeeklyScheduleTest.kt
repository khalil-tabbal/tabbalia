package io.github.khaliltabbal.tabbalia

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeeklyScheduleTest {
    private val gmt = ZoneId.of("GMT")
    private val paris = ZoneId.of("Europe/Paris")

    private fun at(day: Int, hour: Int, minute: Int = 0, zone: ZoneId = gmt) =
        ZonedDateTime.of(2027, 1, day, hour, minute, 0, 0, zone)

    @Test
    fun `les six horaires par defaut se suivent dans la journee`() {
        var now = at(14, 0)
        val hours = List(6) { WeeklySchedule.DEFAULT.nextAfter(now)!!.also { now = it }.hour }
        assertEquals(listOf(7, 10, 13, 16, 19, 22), hours)
    }

    @Test
    fun `apres le dernier rappel on passe au lendemain matin`() {
        assertEquals(at(15, 7), WeeklySchedule.DEFAULT.nextAfter(at(14, 22)))
    }

    @Test
    fun `un jour peut avoir ses propres horaires`() {
        val schedule = WeeklySchedule(
            WeeklySchedule.DEFAULT.times + (DayOfWeek.FRIDAY to listOf(LocalTime.of(8, 30))),
        )
        assertEquals(at(15, 8, 30), schedule.nextAfter(at(14, 22)))
        assertEquals(at(16, 7), schedule.nextAfter(at(15, 8, 30)))
    }

    @Test
    fun `un seul rappel par semaine revient la semaine suivante`() {
        val schedule = WeeklySchedule(mapOf(DayOfWeek.THURSDAY to listOf(LocalTime.of(13, 0))))
        assertEquals(at(21, 13), schedule.nextAfter(at(14, 13)))
    }

    @Test
    fun `le rappel de 13h sonne a 13h dans le pays choisi`() {
        assertEquals(at(14, 13, zone = paris), WeeklySchedule.DEFAULT.nextAfter(at(14, 12, zone = paris)))
    }

    @Test
    fun `le changement d'heure francais ne decale pas le rappel`() {
        val beforeSwitch = ZonedDateTime.of(2027, 3, 27, 22, 0, 0, 0, paris)
        assertEquals(
            ZonedDateTime.of(2027, 3, 28, 7, 0, 0, 0, paris),
            WeeklySchedule.DEFAULT.nextAfter(beforeSwitch),
        )
    }

    @Test
    fun `sans horaire actif il n'y a pas de prochain rappel`() {
        assertNull(WeeklySchedule(emptyMap()).nextAfter(at(14, 12)))
    }
}
