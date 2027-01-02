package io.github.khaliltabbal.tabbalia

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Context
import android.content.ContextWrapper
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

/** Three phones around one server, a week after the installation. */
@RunWith(RobolectricTestRunner::class)
class FamilyTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val server = TestServer.create()
    private var now = ZonedDateTime.now(ZoneId.of("GMT")).plusDays(7).withHour(12).withMinute(0).withSecond(0).withNano(0)
    private val lunch: LocalDateTime = now.toLocalDateTime().withHour(13)

    /** A phone with a database of its own. */
    private inner class Phone(name: String) {
        private val context = object : ContextWrapper(app) {
            override fun createDeviceProtectedStorageContext(): Context = this
            override fun getDatabasePath(file: String): File = super.getDatabasePath("$name-$file")
        }
        val reminders = Reminders(context, { server }) { now }
        val family = reminders.family

        init {
            reminders.chooseUse(Use.MEDICINE)
            reminders.onAlarm()
        }

        fun sees(name: String) = family.state().relatives.single { it.name == name }
        fun names() = family.state().relatives.map { it.name }.toSet()
        fun lunchOf(name: String, day: Long = 0) = sees(name).dosesToday(now.toInstant()).single { it.at == lunch.plusDays(day) }.status
    }

    private val son = Phone("son")
    private val dad = Phone("dad")
    private val mum = Phone("mum")

    @Before
    fun setUp() = ShadowAlarmManager.setCanScheduleExactAlarms(true)

    private fun Phone.invites(phone: Phone, name: String, alerts: Boolean = false) {
        phone.family.join(family.invite(name, alerts, CODE_LIFETIME), "")
        assertTrue(phone.family.sync())
    }

    private fun gather() {
        son.family.join(server.newFamily(), "Fils")
        son.invites(dad, "Papa")
        son.invites(mum, "Maman")
        // The phones of a test share one alarm clock: the son's checks must be set last.
        listOf(dad, mum, son).forEach { assertTrue(it.family.sync()) }
    }

    private fun notifications(): List<Notification> = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

    private fun checks(): List<Instant> = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .filter { shadowOf(it.operation).savedIntent.action == ReminderReceiver.CHECK_FAMILY }
        .map { Instant.ofEpochMilli(it.triggerAtMs) }

    @Test
    fun `without a family nothing is scheduled nor sent`() {
        son.reminders.take(lunch.withHour(10))
        son.family.wake()
        assertTrue(son.family.sync())
        assertEquals(emptyList<String>(), server.received)
        assertEquals(emptyList<Any>(), app.getSystemService(JobScheduler::class.java).allPendingJobs)
        assertEquals(emptyList<Instant>(), checks())
    }

    @Test
    fun `each phone sees the others under the name given by the invitation`() {
        gather()
        assertEquals(setOf("Papa", "Maman"), son.names())
        assertEquals(setOf("Fils", "Maman"), dad.names())
        assertEquals("Papa", dad.family.state().me)
        assertTrue(son.family.state().alerts)
        assertFalse(dad.family.state().alerts)
    }

    @Test
    fun `a dose taken offline appears once the network is back`() {
        gather()
        now = now.withHour(13).withMinute(2)
        server.down = true
        dad.reminders.take(lunch)
        assertFalse(dad.family.sync())
        assertFalse(son.family.sync())
        assertEquals(RelativeDoseStatus.DUE, son.lunchOf("Papa"))

        now = now.withHour(15)
        assertEquals(RelativeDoseStatus.NO_NEWS, son.lunchOf("Papa"))
        server.down = false
        assertTrue(dad.family.sync())
        assertTrue(son.family.sync())
        assertEquals(RelativeDoseStatus.TAKEN, son.lunchOf("Papa"))
        assertEquals(emptyList<Notification>(), notifications())
    }

    @Test
    fun `a missed dose is announced once, to those who asked for it`() {
        gather()
        assertEquals(now.withHour(14).withMinute(3).toInstant(), checks().single())
        now = now.withHour(13)
        mum.reminders.take(lunch)
        now = now.withHour(14).withMinute(1)
        dad.reminders.onAlarm()
        dad.family.sync()
        mum.family.sync()
        assertEquals("mum did not ask for alerts", 0, notifications().size)
        now = now.withMinute(3)
        son.family.sync()
        val alert = notifications().single()
        assertEquals("Papa\u00A0: oubli à 13h", shadowOf(alert).contentTitle)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        son.family.sync()
        assertEquals(0, notifications().size)
        assertEquals(now.withHour(17).withMinute(3).toInstant(), checks().single())
        son.family.setAlerts(false)
        assertEquals(emptyList<Instant>(), checks())
    }

    @Test
    fun `a removed phone loses access and the others keep following each other`() {
        gather()
        val lost = son.sees("Maman").id
        son.family.remove(lost)
        assertEquals(setOf("Papa"), son.names())

        assertTrue(mum.family.sync())
        assertNull(mum.family.state().me)
        assertTrue(mum.family.state().removed)

        // Dad's phone receives the new key, then publishes with it.
        now = now.withHour(13)
        dad.reminders.take(lunch)
        assertTrue(dad.family.sync())
        assertEquals(setOf("Fils"), dad.names())
        son.family.sync()
        assertEquals(RelativeDoseStatus.TAKEN, son.lunchOf("Papa"))

        // The family can grow again.
        dad.invites(mum, "Maman")
        son.family.sync()
        assertEquals(setOf("Papa", "Maman"), son.names())
        assertFalse(mum.family.state().removed)
    }

    @Test
    fun `a phone away during two removals catches up`() {
        gather()
        repeat(2) {
            val guest = Phone("guest$it")
            son.invites(guest, "Invité")
            son.family.sync()
            son.family.remove(son.sees("Invité").id)
        }
        now = now.withHour(13)
        dad.reminders.take(lunch)
        assertTrue(dad.family.sync())
        son.family.sync()
        assertEquals(RelativeDoseStatus.TAKEN, son.lunchOf("Papa"))
        assertEquals(setOf("Fils", "Maman"), dad.names())
    }

    @Test
    fun `an invitation works once, and a phone stays in one family`() {
        gather()
        val link = son.family.invite("Invité", false, CODE_LIFETIME)
        Phone("guest").family.join(link, "")
        assertThrows(RefusedException::class.java) { Phone("thief").family.join(link, "") }
        assertThrows(IllegalStateException::class.java) { dad.family.join(link, "") }
    }

    @Test
    fun `an endless answer is cut`() {
        assertEquals(1000, ByteArray(1000).inputStream().readAtMost(1000).size)
        assertThrows(IOException::class.java) { ByteArray(1001).inputStream().readAtMost(1000) }
    }

    @Test
    fun `an incomplete link is refused and leaves no phone behind`() {
        gather()
        val guest = Phone("guest")
        val cut = son.family.invite("Invité", false, CODE_LIFETIME).copy(key = null)
        assertThrows(RefusedException::class.java) { guest.family.join(cut, "Invité") }
        val wrong = son.family.invite("Invité", false, CODE_LIFETIME).copy(key = InviteKey.create().text)
        assertThrows(RefusedException::class.java) { guest.family.join(wrong, "") }
        assertNull(guest.family.state().me)
        son.family.sync()
        assertEquals(2, son.family.state().relatives.size)
    }

    @Test
    fun `a phone that only follows never looks late`() {
        gather()
        mum.reminders.chooseUse(Use.FOLLOW)
        now = now.plusDays(1).withHour(14).withMinute(1)
        assertNull(mum.reminders.onAlarm())
        mum.family.sync()
        dad.reminders.onAlarm()
        dad.family.sync()
        son.family.sync()
        val seen = son.sees("Maman")
        assertTrue(seen.shared!!.follows)
        assertEquals(emptyList<RelativeDose>(), seen.dosesToday(now.toInstant()))
        mum.family.sync()
        assertEquals(RelativeDoseStatus.MISSED, mum.lunchOf("Papa", day = 1))
        assertEquals(1, notifications().size)
    }

    @Test
    fun `leaving erases the family from the phone`() {
        gather()
        dad.family.leave()
        assertEquals(FamilyState(now.toInstant(), null, emptyList(), alerts = false, removed = false), dad.family.state())
        son.family.sync()
        assertEquals(setOf("Maman"), son.names())
    }

    @Test
    fun `the server receives nothing readable`() {
        gather()
        son.family.remove(son.sees("Maman").id)
        assertTrue(server.received.size > 5)
        server.received.forEach { sent ->
            // With its quote, no word can appear by chance in encrypted text.
            listOf("Papa", "TAKEN", "LATER", "GMT").forEach { assertFalse("\"$it" in sent) }
        }
    }

    @Test
    fun `a change is sent in the background as soon as there is a network`() {
        gather()
        val jobs = app.getSystemService(JobScheduler::class.java)
        jobs.cancelAll()
        dad.reminders.undo(lunch)
        assertEquals(FamilyJob::class.java.name, jobs.allPendingJobs.single().service.className)
    }

    @Test
    fun `an old message replayed by the server is ignored`() {
        gather()
        val before = server.received.size
        dad.family.sync()
        val old = server.received[before]
        now = now.withHour(13)
        dad.reminders.take(lunch)
        dad.family.sync()
        son.family.sync()
        val id = son.sees("Papa").id
        val replaying = object : TestServer by server {
            override fun family(token: String) = server.family(token).run {
                copy(phones = phones.map { if (it.id == id) it.copy(state = old) else it })
            }
        }
        val store = DoseStore(object : ContextWrapper(app) {
            override fun createDeviceProtectedStorageContext(): Context = this
            override fun getDatabasePath(file: String): File = super.getDatabasePath("son-$file")
        })
        val shared = SharedDoses(now.toInstant(), Place("GMT"), emptyList())
        val fooled = Family(app, store, { now.toInstant() }, { shared }, { replaying })
        now = now.plus(Duration.ofMinutes(1))
        assertTrue(fooled.sync())
        assertEquals(RelativeDoseStatus.TAKEN, son.lunchOf("Papa"))
    }
}
