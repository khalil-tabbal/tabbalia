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

    private fun move(index: Int, hour: Int) {
        val day = now.dayOfWeek
        reminders.saveSchedule(reminders.weeklySchedule().with(day, index, Slot(LocalTime.of(hour, 0))))
    }

    @Test
    fun `changer un horaire deplace aussitot le prochain rappel`() {
        move(2, 15)
        assertEquals(today(15), nextAlarm())
    }

    @Test
    fun `un horaire deplace dans le passe n'est pas un oubli`() {
        move(3, 9)
        val nine = reminders.home().today.single { it.at.hour == 9 }
        assertEquals(DoseStatus.UNKNOWN, nine.status)
        assertNull(reminders.onAlarm())
        assertEquals(DoseStatus.UNKNOWN, reminders.home().today.single { it.at.hour == 9 }.status)
    }

    @Test
    fun `une prise confirmee reste visible quand son horaire change`() {
        now = now.withHour(13)
        reminders.onAlarm()
        reminders.take(lunch)
        move(2, 14)
        assertEquals(DoseStatus.TAKEN, reminders.home().today.single { it.at.hour == 13 }.status)
        assertEquals(today(14), nextAlarm())
    }

    @Test
    fun `changer un autre horaire n'arrete pas l'alarme en cours`() {
        now = now.withHour(13)
        reminders.onAlarm()
        now = now.withMinute(3)
        move(5, 21)
        assertEquals(today(13, 10), nextAlarm())
    }

    @Test
    fun `arreter l'horaire en cours arrete son alarme`() {
        now = now.withHour(13)
        reminders.onAlarm()
        val slot = Slot(LocalTime.of(13, 0), enabled = false)
        reminders.saveSchedule(reminders.weeklySchedule().with(now.dayOfWeek, 2, slot))
        assertEquals(today(16), nextAlarm())
    }

    @Test
    fun `l'historique garde les prises de plus d'un mois malgre un changement d'horaires`() {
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
    fun `les rappels suivent le pays choisi et pas le telephone`() {
        now = now.minusHours(2)
        reminders.choosePlace(Place.FRANCE)
        flyTo("America/New_York")
        reminders.schedule()
        assertEquals(LocalTime.of(13, 0), nextAlarm().atZone(ZoneId.of("Europe/Paris")).toLocalTime())
    }

    @Test
    fun `un voyage pose la question une seule fois par pays`() {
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
    fun `une heure sautee en voyageant sonne a l'arrivee`() {
        reminders.choosePlace(Place("Europe/London"))
        now = now.withZoneSameInstant(ZoneId.of("Europe/London")).withHour(12).withMinute(30)
        // Il est 14h30 à Helsinki : 13h n'a jamais existé pour cette personne.
        reminders.choosePlace(Place("Europe/Helsinki"))
        assertEquals(lunch, reminders.onAlarm())
        assertEquals(DoseStatus.DUE, reminders.home().today[2].status)
        now = now.plusHours(1)
        reminders.onAlarm()
        assertEquals(DoseStatus.MISSED, reminders.home().today[2].status)
    }

    @Test
    fun `une prise deja confirmee ne revient pas apres un voyage vers l'ouest`() {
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
    fun `un telephone a l'ancienne heure du Maroc est signale`() {
        reminders.choosePlace(Place.MOROCCO_PLACE)
        val outdated = ZoneId.of("Africa/Casablanca").rules.getOffset(Instant.parse("2027-01-14T12:00:00Z")).totalSeconds != 0
        flyTo("Africa/Casablanca")
        assertEquals(outdated, reminders.home().clockAlert is ClockAlert.WrongHour)
        assertEquals(0, reminders.home().now.offset.totalSeconds)
    }

    private fun lunchAlarm() = reminders.alarmLog().single { it.at == lunch }

    @Test
    fun `le journal garde l'heure de la premiere sonnerie`() {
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
    fun `le journal montre une alarme en retard`() {
        now = now.withHour(13).withMinute(24)
        reminders.onAlarm()
        reminders.onRinging()
        assertEquals(24, lunchAlarm().lateMinutes)
        assertEquals(AlarmResult.LATE, lunchAlarm().result)
    }

    @Test
    fun `le journal montre une alarme qui n'a pas sonne`() {
        now = now.withHour(14).withMinute(30)
        reminders.onAlarm()
        assertEquals(AlarmResult.SILENT, lunchAlarm().result)
    }

    @Test
    fun `une prise confirmee avant une alarme en retard est signalee`() {
        now = now.withHour(13).withMinute(20)
        reminders.take(lunch)
        assertEquals(AlarmResult.SILENT, lunchAlarm().result)
    }

    @Test
    fun `une prise confirmee a l'heure pile n'accuse pas l'alarme`() {
        now = now.withHour(13).withSecond(5)
        reminders.take(lunch)
        assertTrue(reminders.alarmLog().none { it.at == lunch })
    }
}
