package io.github.khaliltabbal.tabbalia

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import io.github.khaliltabbal.tabbalia.DoseEvent.REMINDED
import io.github.khaliltabbal.tabbalia.DoseEvent.TAKEN
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DoseStoreTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val store = DoseStore(context)
    private val day = LocalDate.of(2027, 1, 14)
    private val lunch = LocalDateTime.of(2027, 1, 14, 13, 0)
    private val now = Instant.parse("2027-01-14T13:02:00Z")

    @After
    fun close() = store.close()

    @Test
    fun `a dose survives closing the app`() {
        store.record(lunch, TAKEN, now)
        store.close()
        val reopened = DoseStore(context)
        assertEquals(mapOf(lunch to DoseRecord(TAKEN, now)), reopened.records(day))
        reopened.close()
    }

    @Test
    fun `a confirmed dose keeps its first time`() {
        store.record(lunch, REMINDED, now.minusSeconds(120))
        store.record(lunch, TAKEN, now)
        store.record(lunch, TAKEN, now.plusSeconds(30))
        store.record(lunch, REMINDED, now.plusSeconds(60))
        assertEquals(mapOf(lunch to DoseRecord(TAKEN, now)), store.records(day))
    }

    @Test
    fun `an undone confirmation can be confirmed again`() {
        store.record(lunch, TAKEN, now)
        store.undo(lunch, now.plusSeconds(5))
        assertEquals(mapOf(lunch to DoseRecord(REMINDED, now.plusSeconds(5))), store.records(day))
    }

    @Test
    fun `previous days are not read`() {
        listOf(13L, 14L, 15L).forEach { store.record(lunch.plusDays(it - 14), TAKEN, now) }
        assertEquals(setOf(lunch, lunch.plusDays(1)), store.records(day).keys)
    }

    @Test
    fun `the history starts at the oldest recorded dose`() {
        assertEquals(null, store.firstDay())
        listOf(0L, -40L, -3L).forEach { store.record(lunch.plusDays(it), TAKEN, now) }
        assertEquals(day.minusDays(40), store.firstDay())
    }

    @Test
    fun `a schedule with more, fewer or no times survives closing the app`() {
        val times = List(8) { Slot(LocalTime.of(8 + it, 15)) }
        val schedule = WeeklySchedule(mapOf(DayOfWeek.MONDAY to times, DayOfWeek.FRIDAY to times.take(1)))
        listOf(schedule, WeeklySchedule(emptyMap())).forEach {
            store.saveSchedule(it, now)
            store.close()
            assertEquals(it, DoseStore(context).use(DoseStore::schedule))
        }
    }

    @Test
    fun `a database from the first version keeps its doses`() {
        store.close()
        val file = context.createDeviceProtectedStorageContext().getDatabasePath("tabbalia.db")
        context.createDeviceProtectedStorageContext().deleteDatabase("tabbalia.db")
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.execSQL("CREATE TABLE dose (at TEXT PRIMARY KEY, event TEXT NOT NULL, moment INTEGER NOT NULL)")
            it.execSQL("INSERT INTO dose VALUES ('$lunch', 'TAKEN', ${now.toEpochMilli()})")
            it.version = 1
        }
        val upgraded = DoseStore(context)
        assertEquals(mapOf(lunch to DoseRecord(TAKEN, now)), upgraded.records(day))
        assertEquals(null, upgraded.setting("place"))
        assertEquals("its reminders keep ringing", Use.MEDICINE, upgraded.use())
        upgraded.saveSettings("place" to "Europe/Paris")
        assertEquals("Europe/Paris", upgraded.setting("place"))
        upgraded.logAlarm(AlarmEntry(lunch, now, now))
        assertEquals(1, upgraded.alarmLog(day).size)
        upgraded.close()
    }
}
