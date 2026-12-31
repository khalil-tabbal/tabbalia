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
 * Ce qui est arrivé à chaque prise, gardé sur le téléphone.
 *
 * Le fichier est dans l'espace lisible avant le premier déverrouillage : après un redémarrage
 * nocturne, l'alarme du matin doit savoir quoi faire même si personne n'a saisi le code.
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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE dose ADD COLUMN offset INTEGER")
            db.execSQL(SETTING)
        }
        if (oldVersion < 3) db.execSQL(ALARM)
    }

    fun setting(name: String): String? =
        readableDatabase.rawQuery("SELECT value FROM setting WHERE name = ?", arrayOf(name)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    /** Tous les réglages sont écrits ensemble, ou aucun. */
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

    /** Les nouveaux horaires valent à partir de [since] : ils ne créent pas d'oublis dans le passé. */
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

    /** Jour de la plus ancienne prise notée, ou null si rien ne l'est encore. */
    fun firstDay(): LocalDate? =
        readableDatabase.rawQuery("SELECT MIN(at) FROM dose", null).use {
            it.moveToFirst()
            it.getString(0)?.let(LocalDateTime::parse)?.toLocalDate()
        }

    /** Prises prévues à partir du jour [from]. */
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

    /** Une prise confirmée le reste, avec l'heure du premier appui, jusqu'à [undo]. */
    fun record(at: LocalDateTime, event: DoseEvent, moment: Instant, offset: ZoneOffset? = null) {
        val row = ContentValues().apply {
            put("at", at.toString())
            put("event", event.name)
            put("moment", moment.toEpochMilli())
            put("offset", offset?.totalSeconds)
        }
        // Pas de « ON CONFLICT DO UPDATE » : le SQLite d'Android 8 à 10 ne le connaît pas.
        writableDatabase.transaction {
            val added = insertWithOnConflict("dose", null, row, SQLiteDatabase.CONFLICT_IGNORE)
            if (added == -1L) update("dose", row, "at = ? AND event != 'TAKEN'", arrayOf(at.toString()))
        }
    }

    /** La prise redevient à confirmer. L'alarme attend dix minutes, elle ne sonne pas aussitôt. */
    fun undo(at: LocalDateTime, moment: Instant) {
        val row = ContentValues().apply {
            put("event", DoseEvent.REMINDED.name)
            put("moment", moment.toEpochMilli())
        }
        writableDatabase.update("dose", row, "at = ?", arrayOf(at.toString()))
    }

    /** Seule la première sonnerie compte : les relances ne changent rien. */
    fun logAlarm(entry: AlarmEntry) {
        val row = ContentValues().apply {
            put("at", entry.at.toString())
            put("due", entry.due.toEpochMilli())
            put("rang", entry.rang?.toEpochMilli())
        }
        writableDatabase.insertWithOnConflict("alarm", null, row, SQLiteDatabase.CONFLICT_IGNORE)
    }

    /** Alarmes attendues à partir du jour [from], la plus récente en premier. */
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
        const val SETTING = "CREATE TABLE setting (name TEXT PRIMARY KEY, value TEXT NOT NULL)"
        const val ALARM = "CREATE TABLE alarm (at TEXT PRIMARY KEY, due INTEGER NOT NULL, rang INTEGER)"
    }
}
