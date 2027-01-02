package io.github.khaliltabbal.tabbalia

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * What happened to each dose, kept on the phone.
 *
 * The file lives in storage readable before the first unlock: after a reboot at night,
 * the morning alarm must know what to do even if nobody has entered the PIN.
 */
class DoseStore(context: Context) :
    SQLiteOpenHelper(context.createDeviceProtectedStorageContext(), "tabbalia.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE dose (at TEXT PRIMARY KEY, event TEXT NOT NULL, moment INTEGER NOT NULL, offset INTEGER)")
        db.execSQL(SETTING)
        db.execSQL(ALARM)
        db.execSQL("CREATE TABLE tracking (since INTEGER NOT NULL)")
        db.insertOrThrow("tracking", null, ContentValues().apply { put("since", System.currentTimeMillis()) })
        db.execSQL(
            "CREATE TABLE slot (day INTEGER, position INTEGER, minute INTEGER NOT NULL, enabled INTEGER NOT NULL, " +
                "PRIMARY KEY (day, position))",
        )
        db.writeSlots(WeeklySchedule.DEFAULT)
        // Only on a new phone: one that already has the app keeps its reminders, without a question.
        db.execSQL("INSERT INTO setting VALUES ('$USE', '')")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE dose ADD COLUMN offset INTEGER")
            db.execSQL(SETTING)
        }
        if (oldVersion < 3) db.execSQL(ALARM)
    }

    /** What this phone is for, or null until someone answers. */
    fun use(): Use? = when (val use = setting(USE)) {
        null -> Use.MEDICINE
        "" -> null
        else -> Use.valueOf(use)
    }

    /** From now on: doses planned before [since] are neither due nor missed. */
    fun saveUse(use: Use, since: Instant) {
        saveSettings(USE to use.name)
        saveSchedule(schedule(), since)
    }

    fun setting(name: String): String? =
        readableDatabase.rawQuery("SELECT value FROM setting WHERE name = ?", arrayOf(name)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    /** All settings are written together, or none. */
    fun saveSettings(vararg settings: Pair<String, String>) = writableDatabase.transaction {
        settings.forEach { (name, value) ->
            val row = ContentValues().apply {
                put("name", name)
                put("value", value)
            }
            replaceOrThrow("setting", null, row)
        }
    }

    fun trackedSince(): Instant =
        readableDatabase.rawQuery("SELECT since FROM tracking", null).use {
            it.moveToFirst()
            Instant.ofEpochMilli(it.getLong(0))
        }

    fun schedule(): WeeklySchedule =
        readableDatabase.rawQuery("SELECT day, minute, enabled FROM slot ORDER BY day, position", null).use {
            val slots = mutableMapOf<DayOfWeek, MutableList<Slot>>()
            while (it.moveToNext()) {
                slots.getOrPut(DayOfWeek.of(it.getInt(0)), ::mutableListOf)
                    .add(Slot(LocalTime.ofSecondOfDay(it.getLong(1) * 60), it.getInt(2) == 1))
            }
            WeeklySchedule(slots)
        }

    /** The new schedule applies from [since]: it creates no missed doses in the past. */
    fun saveSchedule(schedule: WeeklySchedule, since: Instant) = writableDatabase.transaction {
        delete("slot", null, null)
        writeSlots(schedule)
        update("tracking", ContentValues().apply { put("since", since.toEpochMilli()) }, null, null)
    }

    private fun SQLiteDatabase.writeSlots(schedule: WeeklySchedule) {
        schedule.slots.forEach { (day, slots) ->
            slots.forEachIndexed { position, slot ->
                val row = ContentValues().apply {
                    put("day", day.value)
                    put("position", position)
                    put("minute", slot.time.toSecondOfDay() / 60)
                    put("enabled", slot.enabled)
                }
                insertOrThrow("slot", null, row)
            }
        }
    }

    /** Day of the oldest recorded dose, or null when there is none yet. */
    fun firstDay(): LocalDate? =
        readableDatabase.rawQuery("SELECT MIN(at) FROM dose", null).use {
            it.moveToFirst()
            it.getString(0)?.let(LocalDateTime::parse)?.toLocalDate()
        }

    /** Doses planned from the day [from]. */
    fun records(from: LocalDate): Map<LocalDateTime, DoseRecord> =
        readableDatabase.rawQuery("SELECT at, event, moment, offset FROM dose WHERE at >= ?", arrayOf(from.toString())).use {
            buildMap {
                while (it.moveToNext()) {
                    put(
                        LocalDateTime.parse(it.getString(0)),
                        DoseRecord(
                            DoseEvent.valueOf(it.getString(1)),
                            Instant.ofEpochMilli(it.getLong(2)),
                            if (it.isNull(3)) null else ZoneOffset.ofTotalSeconds(it.getInt(3)),
                        ),
                    )
                }
            }
        }

    /** A confirmed dose stays confirmed, with the time of the first tap, until [undo]. */
    fun record(at: LocalDateTime, event: DoseEvent, moment: Instant, offset: ZoneOffset? = null) {
        val row = ContentValues().apply {
            put("at", at.toString())
            put("event", event.name)
            put("moment", moment.toEpochMilli())
            put("offset", offset?.totalSeconds)
        }
        // No "ON CONFLICT DO UPDATE": SQLite on Android 8 to 10 does not support it.
        writableDatabase.transaction {
            val added = insertWithOnConflict("dose", null, row, SQLiteDatabase.CONFLICT_IGNORE)
            if (added == -1L) update("dose", row, "at = ? AND event != 'TAKEN'", arrayOf(at.toString()))
        }
    }

    /** The dose can be confirmed again. The alarm waits ten minutes instead of ringing at once. */
    fun undo(at: LocalDateTime, moment: Instant) {
        val row = ContentValues().apply {
            put("event", DoseEvent.REMINDED.name)
            put("moment", moment.toEpochMilli())
        }
        writableDatabase.update("dose", row, "at = ?", arrayOf(at.toString()))
    }

    /** Only the first ring counts: repeats change nothing. */
    fun logAlarm(entry: AlarmEntry) {
        val row = ContentValues().apply {
            put("at", entry.at.toString())
            put("due", entry.due.toEpochMilli())
            put("rang", entry.rang?.toEpochMilli())
        }
        writableDatabase.insertWithOnConflict("alarm", null, row, SQLiteDatabase.CONFLICT_IGNORE)
    }

    /** Alarms expected from the day [from], latest first. */
    fun alarmLog(from: LocalDate): List<AlarmEntry> =
        readableDatabase.rawQuery("SELECT at, due, rang FROM alarm WHERE at >= ? ORDER BY at DESC", arrayOf(from.toString())).use {
            buildList {
                while (it.moveToNext()) {
                    add(
                        AlarmEntry(
                            LocalDateTime.parse(it.getString(0)),
                            Instant.ofEpochMilli(it.getLong(1)),
                            if (it.isNull(2)) null else Instant.ofEpochMilli(it.getLong(2)),
                        ),
                    )
                }
            }
        }

    private fun SQLiteDatabase.transaction(block: SQLiteDatabase.() -> Unit) {
        beginTransaction()
        try {
            block()
            setTransactionSuccessful()
        } finally {
            endTransaction()
        }
    }

    private companion object {
        const val USE = "use"
        const val SETTING = "CREATE TABLE setting (name TEXT PRIMARY KEY, value TEXT NOT NULL)"
        const val ALARM = "CREATE TABLE alarm (at TEXT PRIMARY KEY, due INTEGER NOT NULL, rang INTEGER)"
    }
}
