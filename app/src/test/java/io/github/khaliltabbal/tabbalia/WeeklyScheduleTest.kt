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
    fun `the six default times follow each other during the day`() {
        var now = at(14, 0)
        val hours = List(6) { WeeklySchedule.DEFAULT.nextAfter(now)!!.also { now = it }.hour }
        assertEquals(listOf(7, 10, 13, 16, 19, 22), hours)
    }

    @Test
    fun `after the last reminder comes the next morning`() {
        assertEquals(at(15, 7), WeeklySchedule.DEFAULT.nextAfter(at(14, 22)))
    }

    @Test
    fun `a day can have its own times`() {
        val schedule = WeeklySchedule(
            WeeklySchedule.DEFAULT.slots + (DayOfWeek.FRIDAY to listOf(Slot(LocalTime.of(8, 30)))),
        )
        assertEquals(at(15, 8, 30), schedule.nextAfter(at(14, 22)))
        assertEquals(at(16, 7), schedule.nextAfter(at(15, 8, 30)))
    }

    @Test
    fun `a single weekly reminder returns the following week`() {
        val schedule = WeeklySchedule(mapOf(DayOfWeek.THURSDAY to listOf(Slot(LocalTime.of(13, 0)))))
        assertEquals(at(21, 13), schedule.nextAfter(at(14, 13)))
    }

    @Test
    fun `the 1 pm reminder rings at 1 pm in the chosen country`() {
        assertEquals(at(14, 13, zone = paris), WeeklySchedule.DEFAULT.nextAfter(at(14, 12, zone = paris)))
    }

    @Test
    fun `the French clock change does not shift the reminder`() {
        val beforeSwitch = ZonedDateTime.of(2027, 3, 27, 22, 0, 0, 0, paris)
        assertEquals(
            ZonedDateTime.of(2027, 3, 28, 7, 0, 0, 0, paris),
            WeeklySchedule.DEFAULT.nextAfter(beforeSwitch),
        )
    }

    @Test
    fun `without an active time there is no next reminder`() {
        assertNull(WeeklySchedule(emptyMap()).nextAfter(at(14, 12)))
    }

    @Test
    fun `a time turned off does not ring and keeps its value`() {
        val stopped = WeeklySchedule.DEFAULT.with(DayOfWeek.THURSDAY, 2, Slot(LocalTime.of(13, 0), enabled = false))
        assertEquals(at(14, 16), stopped.nextAfter(at(14, 12)))
        assertEquals(LocalTime.of(13, 0), stopped.slots.getValue(DayOfWeek.THURSDAY)[2].time)
        assertEquals(at(15, 13), stopped.nextAfter(at(15, 12)))
    }

    @Test
    fun `a time moves by quarter hours without changing day`() {
        assertEquals(LocalTime.of(6, 45), Slot(LocalTime.of(7, 0)).shift(-1).time)
        assertEquals(LocalTime.of(0, 0), Slot(LocalTime.of(0, 0)).shift(-1).time)
        assertEquals(LocalTime.of(23, 45), Slot(LocalTime.of(23, 45)).shift(1).time)
    }

    @Test
    fun `the times of one day are copied to the whole week`() {
        val slots = listOf(Slot(LocalTime.of(8, 0)))
        val copied = WeeklySchedule(WeeklySchedule.DEFAULT.slots + (DayOfWeek.MONDAY to slots)).copyToAllDays(DayOfWeek.MONDAY)
        assertEquals(DayOfWeek.entries.associateWith { slots }, copied.slots)
    }

    @Test
    fun `an added time takes its place in the day`() {
        val schedule = WeeklySchedule.DEFAULT.add(DayOfWeek.THURSDAY, LocalTime.of(8, 30))
        assertEquals(at(14, 8, 30), schedule.nextAfter(at(14, 7)))
        assertEquals(Slot(LocalTime.of(8, 30)), schedule.slots.getValue(DayOfWeek.THURSDAY)[1])
        assertEquals(at(15, 10), schedule.nextAfter(at(15, 7)))
    }

    @Test
    fun `a day without any time accepts a new one`() {
        val schedule = WeeklySchedule(emptyMap()).add(DayOfWeek.THURSDAY, LocalTime.of(8, 0))
        assertEquals(at(14, 8), schedule.nextAfter(at(14, 7)))
    }

    @Test
    fun `a removed time no longer rings that day`() {
        val schedule = WeeklySchedule.DEFAULT.remove(DayOfWeek.THURSDAY, 2)
        assertEquals(at(14, 16), schedule.nextAfter(at(14, 12)))
        assertEquals(at(15, 13), schedule.nextAfter(at(15, 12)))
    }
}
