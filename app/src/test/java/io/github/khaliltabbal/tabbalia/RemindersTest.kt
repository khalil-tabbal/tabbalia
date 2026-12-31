package io.github.khaliltabbal.tabbalia

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

/** Une semaine après l'installation, à l'heure du Maroc. */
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
        // Les oublis de la première semaine ne concernent pas ces essais.
        reminders.onAlarm()
    }

    private fun nextAlarm(): Instant =
        Instant.ofEpochMilli(shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single().triggerAtMs)

    private fun today(hour: Int, minute: Int = 0) = now.withHour(hour).withMinute(minute).toInstant()

    @Test
    fun `un seul reveil exact est programme`() {
        assertEquals(today(13), nextAlarm())
        reminders.schedule()
        assertEquals(today(13), nextAlarm())
        val alarms = context.getSystemService(AlarmManager::class.java)
        assertEquals(today(13).toEpochMilli(), alarms.nextAlarmClock.triggerTime)
    }

    @Test
    fun `sans reponse l'alarme revient dix minutes apres puis la prise est oubliee`() {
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
    fun `confirmer passe au rappel suivant`() {
        now = now.withHour(13)
        reminders.onAlarm()
        reminders.take(lunch)
        assertEquals(today(16), nextAlarm())
    }

    @Test
    fun `rappeler dans dix minutes compte depuis l'appui`() {
        now = now.withHour(13)
        reminders.onAlarm()
        now = now.withMinute(4)
        reminders.snooze(lunch)
        assertEquals(today(13, 14), nextAlarm())
    }

    @Test
    fun `annuler laisse dix minutes avant de sonner`() {
        now = now.withHour(13)
        reminders.onAlarm()
        reminders.take(lunch)
        now = now.withMinute(2)
        reminders.undo(lunch)
        assertEquals(today(13, 12), nextAlarm())
    }

    @Test
    fun `une alarme manquee telephone eteint sonne au rallumage`() {
        now = now.withHour(13).withMinute(20)
        reminders.schedule()
        assertEquals(now.toInstant().plusSeconds(1), nextAlarm())
        assertEquals(lunch, reminders.onAlarm())
    }

    @Test
    fun `le telephone qui redemarre reprogramme le rappel`() {
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        alarms.scheduledAlarms.clear()
        ReminderReceiver().onReceive(context, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        assertEquals(1, alarms.scheduledAlarms.size)
    }
}
