package io.github.khaliltabbal.tabbalia

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

/** One week after the installation, on Moroccan time. */
@RunWith(RobolectricTestRunner::class)
class RemindersTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val installed = ZonedDateTime.now(ZoneId.of("GMT"))
    private var now = installed.plusDays(7).withHour(12).withMinute(0).withSecond(0).withNano(0)
    private val reminders = Reminders(context) { now }
    private val lunch: LocalDateTime = now.toLocalDateTime().withHour(13)

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        reminders.chooseUse(Use.MEDICINE)
        // Doses missed during the first week do not matter in these tests.
        reminders.onAlarm()
    }

    private fun nextAlarm(): Instant =
        Instant.ofEpochMilli(shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single().triggerAtMs)

    private fun today(hour: Int, minute: Int = 0) = now.withHour(hour).withMinute(minute).toInstant()

    @Test
    fun `a phone that follows has no alarm, keeps its history, and starts again without a missed dose`() {
        now = now.withHour(13)
        reminders.take(lunch)
        reminders.chooseUse(Use.FOLLOW)
        assertEquals(0, shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.size)
        now = now.withHour(20)
        assertNull(reminders.onAlarm())
        reminders.chooseUse(Use.MEDICINE)
        assertNull(reminders.onAlarm())
        assertEquals(today(22), nextAlarm())
        val today = reminders.home().today.associate { it.at.hour to it.status }
        assertEquals(DoseStatus.TAKEN, today[13])
        assertEquals(DoseStatus.UNKNOWN, today[16])
    }

    @Test
    fun `nothing rings nor is missed before the first answer`() {
        context.createDeviceProtectedStorageContext().deleteDatabase("tabbalia.db")
        val fresh = Reminders(context) { now }
        assertNull(fresh.use())
        now = now.withHour(14).withMinute(30)
        assertNull(fresh.onAlarm())
        fresh.chooseUse(Use.MEDICINE)
        assertEquals(today(16), nextAlarm())
        assertTrue(fresh.home().today.none { it.status == DoseStatus.MISSED })
    }

    @Test
    fun `a single exact alarm is scheduled`() {
        assertEquals(today(13), nextAlarm())
        reminders.schedule()
        assertEquals(today(13), nextAlarm())
        val alarms = context.getSystemService(AlarmManager::class.java)
        assertEquals(today(13).toEpochMilli(), alarms.nextAlarmClock.triggerTime)
    }

    @Test
    fun `without an answer the alarm returns after ten minutes and the dose ends up missed`() {
        now = now.withHour(13)
        assertEquals(lunch, reminders.onAlarm())
        assertEquals(today(13, 10), nextAlarm())
        listOf(10, 20, 30, 40, 50).forEach {
            now = now.withMinute(it)
            assertEquals(lunch, reminders.onAlarm())
        }
        assertEquals(today(14), nextAlarm())
        now = now.withHour(14).withMinute(0)
        assertNull(reminders.onAlarm())
        assertEquals(DoseStatus.MISSED, reminders.home().today[2].status)
        assertEquals(today(16), nextAlarm())
    }

    @Test
    fun `confirming moves on to the next reminder`() {
        now = now.withHour(13)
        reminders.onAlarm()
        reminders.take(lunch)
        assertEquals(today(16), nextAlarm())
    }

    @Test
    fun `snoozing for ten minutes counts from the tap`() {
        now = now.withHour(13)
        reminders.onAlarm()
        now = now.withMinute(4)
        reminders.snooze(lunch)
        assertEquals(today(13, 14), nextAlarm())
    }

    @Test
    fun `undoing leaves ten minutes before ringing`() {
        now = now.withHour(13)
        reminders.onAlarm()
        reminders.take(lunch)
        now = now.withMinute(2)
        reminders.undo(lunch)
        assertEquals(today(13, 12), nextAlarm())
    }

    @Test
    fun `an alarm missed while the phone was off rings at startup`() {
        now = now.withHour(13).withMinute(20)
        reminders.schedule()
        assertEquals(now.toInstant().plusSeconds(1), nextAlarm())
        assertEquals(lunch, reminders.onAlarm())
    }

    @Test
    fun `a rebooting phone reschedules the reminder`() {
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        alarms.scheduledAlarms.clear()
        ReminderReceiver().onReceive(context, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        assertEquals(1, alarms.scheduledAlarms.size)
    }

    private fun move(index: Int, hour: Int) {
        val day = now.dayOfWeek
        reminders.saveSchedule(reminders.weeklySchedule().with(day, index, Slot(LocalTime.of(hour, 0))))
    }

    @Test
    fun `changing a time moves the next reminder at once`() {
        move(2, 15)
        assertEquals(today(15), nextAlarm())
    }

    @Test
    fun `a time moved into the past is not a missed dose`() {
        move(3, 9)
        val nine = reminders.home().today.single { it.at.hour == 9 }
        assertEquals(DoseStatus.UNKNOWN, nine.status)
        assertNull(reminders.onAlarm())
        assertEquals(DoseStatus.UNKNOWN, reminders.home().today.single { it.at.hour == 9 }.status)
    }

    @Test
    fun `a confirmed dose stays visible when its time changes`() {
        now = now.withHour(13)
        reminders.onAlarm()
        reminders.take(lunch)
        move(2, 14)
        assertEquals(DoseStatus.TAKEN, reminders.home().today.single { it.at.hour == 13 }.status)
        assertEquals(today(14), nextAlarm())
    }

    @Test
    fun `changing another time does not stop the current alarm`() {
        now = now.withHour(13)
        reminders.onAlarm()
        now = now.withMinute(3)
        move(5, 21)
        assertEquals(today(13, 10), nextAlarm())
    }

    @Test
    fun `turning off the current time stops its alarm`() {
        now = now.withHour(13)
        reminders.onAlarm()
        val slot = Slot(LocalTime.of(13, 0), enabled = false)
        reminders.saveSchedule(reminders.weeklySchedule().with(now.dayOfWeek, 2, slot))
        assertEquals(today(16), nextAlarm())
    }

    @Test
    fun `removing the current time stops its alarm`() {
        now = now.withHour(13)
        reminders.onAlarm()
        reminders.saveSchedule(reminders.weeklySchedule().remove(now.dayOfWeek, 2))
        assertEquals(today(16), nextAlarm())
        assertNull(reminders.home().today.find { it.at == lunch })
    }

    @Test
    fun `a confirmed dose stays visible when its time is removed`() {
        now = now.withHour(13)
        reminders.take(lunch)
        reminders.saveSchedule(reminders.weeklySchedule().remove(now.dayOfWeek, 2))
        assertEquals(DoseStatus.TAKEN, reminders.home().today.single { it.at == lunch }.status)
    }

    @Test
    fun `an added time moves the next reminder at once`() {
        reminders.saveSchedule(reminders.weeklySchedule().add(now.dayOfWeek, LocalTime.of(12, 30)))
        assertEquals(today(12, 30), nextAlarm())
    }

    @Test
    fun `a time added in the past is not a missed dose`() {
        reminders.saveSchedule(reminders.weeklySchedule().add(now.dayOfWeek, LocalTime.of(8, 0)))
        assertEquals(today(13), nextAlarm())
        assertEquals(DoseStatus.UNKNOWN, reminders.home().today.single { it.at == lunch.withHour(8) }.status)
    }

    @Test
    fun `removing every time cancels the alarm`() {
        reminders.saveSchedule(WeeklySchedule(emptyMap()))
        assertTrue(shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.isEmpty())
    }

    @Test
    fun `the history keeps doses over a month old after a schedule change`() {
        reminders.take(lunch)
        now = now.plusDays(60)
        reminders.saveSchedule(WeeklySchedule.DEFAULT)
        val day = reminders.history(lunch.toLocalDate(), lunch.toLocalDate()).single()
        assertEquals(DoseStatus.TAKEN, day.doses.single { it.at == lunch }.status)
        assertTrue(reminders.historyStart() <= lunch.toLocalDate())
    }

    private fun flyTo(zone: String) {
        now = now.withZoneSameInstant(ZoneId.of(zone))
    }

    @Test
    fun `reminders follow the chosen country and not the phone`() {
        now = now.minusHours(2)
        reminders.choosePlace(Place.FRANCE)
        flyTo("America/New_York")
        reminders.schedule()
        assertEquals(LocalTime.of(13, 0), nextAlarm().atZone(ZoneId.of("Europe/Paris")).toLocalTime())
    }

    @Test
    fun `a trip asks the question once per country`() {
        reminders.choosePlace(Place.FRANCE)
        flyTo("Europe/Paris")
        assertEquals(false, reminders.onPhoneZoneChanged())
        flyTo("America/New_York")
        assertEquals(true, reminders.onPhoneZoneChanged())
        reminders.stayHere()
        assertNull(reminders.home().clockAlert)
        flyTo("Europe/Paris")
        reminders.onPhoneZoneChanged()
        flyTo("America/New_York")
        assertEquals(true, reminders.onPhoneZoneChanged())
        reminders.choosePlace(reminders.phonePlace())
        assertNull(reminders.home().clockAlert)
    }

    @Test
    fun `a time skipped while travelling rings on arrival`() {
        reminders.choosePlace(Place("Europe/London"))
        now = now.withZoneSameInstant(ZoneId.of("Europe/London")).withHour(12).withMinute(30)
        // It is 14:30 in Helsinki: 1 pm never existed for this person.
        reminders.choosePlace(Place("Europe/Helsinki"))
        assertEquals(lunch, reminders.onAlarm())
        assertEquals(DoseStatus.DUE, reminders.home().today[2].status)
        now = now.plusHours(1)
        reminders.onAlarm()
        assertEquals(DoseStatus.MISSED, reminders.home().today[2].status)
    }

    @Test
    fun `a confirmed dose does not come back after a trip west`() {
        reminders.choosePlace(Place.FRANCE)
        now = now.withZoneSameInstant(ZoneId.of("Europe/Paris")).withHour(13).withMinute(2)
        reminders.take(lunch)
        reminders.choosePlace(Place("Europe/London"))
        assertEquals(LocalTime.of(12, 2), reminders.home().now.toLocalTime())
        val dose = reminders.home().today[2]
        assertEquals(DoseStatus.TAKEN to LocalTime.of(13, 2), dose.status to dose.takenAt)
        assertEquals(16, (reminders.home().headline as Headline.JustTaken).next?.hour)
        assertEquals(LocalTime.of(16, 0), nextAlarm().atZone(ZoneId.of("Europe/London")).toLocalTime())
    }

    @Test
    fun `a phone on the old Moroccan time is reported`() {
        reminders.choosePlace(Place.MOROCCO_PLACE)
        val outdated = ZoneId.of("Africa/Casablanca").rules.getOffset(Instant.parse("2027-01-14T12:00:00Z")).totalSeconds != 0
        flyTo("Africa/Casablanca")
        assertEquals(outdated, reminders.home().clockAlert is ClockAlert.WrongHour)
        assertEquals(0, reminders.home().now.offset.totalSeconds)
    }

    private fun lunchAlarm() = reminders.alarmLog().single { it.at == lunch }

    @Test
    fun `the log keeps the time of the first ring`() {
        now = now.withHour(13)
        reminders.onAlarm()
        reminders.onRinging()
        now = now.withMinute(10)
        reminders.onAlarm()
        reminders.onRinging()
        reminders.take(lunch)
        assertEquals(AlarmEntry(lunch, today(13), today(13)), lunchAlarm())
        assertEquals(AlarmResult.ON_TIME, lunchAlarm().result)
    }

    @Test
    fun `the log shows a late alarm`() {
        now = now.withHour(13).withMinute(24)
        reminders.onAlarm()
        reminders.onRinging()
        assertEquals(24, lunchAlarm().lateMinutes)
        assertEquals(AlarmResult.LATE, lunchAlarm().result)
    }

    @Test
    fun `the log shows an alarm that did not ring`() {
        now = now.withHour(14).withMinute(30)
        reminders.onAlarm()
        assertEquals(AlarmResult.SILENT, lunchAlarm().result)
    }

    @Test
    fun `a dose confirmed before a late alarm is reported`() {
        now = now.withHour(13).withMinute(20)
        reminders.take(lunch)
        assertEquals(AlarmResult.SILENT, lunchAlarm().result)
    }

    @Test
    fun `a dose confirmed right on time does not blame the alarm`() {
        now = now.withHour(13).withSecond(5)
        reminders.take(lunch)
        assertTrue(reminders.alarmLog().none { it.at == lunch })
    }
}
