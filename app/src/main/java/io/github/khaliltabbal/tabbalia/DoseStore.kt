package io.github.khaliltabbal.tabbalia

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Prises confirmées, gardées sur le téléphone.
 *
 * Le fichier est dans l'espace lisible avant le premier déverrouillage : après un redémarrage
 * nocturne, l'alarme du matin doit savoir quoi faire même si personne n'a saisi le code.
 */
class DoseStore(context: Context) :
    SQLiteOpenHelper(context.createDeviceProtectedStorageContext(), "tabbalia.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE dose (at TEXT PRIMARY KEY, taken_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE tracking (since INTEGER NOT NULL)")
        db.insertOrThrow("tracking", null, ContentValues().apply { put("since", System.currentTimeMillis()) })
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun trackedSince(): Instant =
        readableDatabase.rawQuery("SELECT since FROM tracking", null).use {
            it.moveToFirst()
            Instant.ofEpochMilli(it.getLong(0))
        }

    /** Prises confirmées prévues entre [from] et [to], ces deux jours compris. */
    fun taken(from: LocalDate, to: LocalDate): Map<LocalDateTime, Instant> =
        readableDatabase.rawQuery(
            "SELECT at, taken_at FROM dose WHERE at >= ? AND at < ?",
            arrayOf(from.toString(), to.plusDays(1).toString()),
        ).use {
            buildMap {
                while (it.moveToNext()) put(LocalDateTime.parse(it.getString(0)), Instant.ofEpochMilli(it.getLong(1)))
            }
        }

    /** Un second appui garde l'heure du premier. */
    fun take(at: LocalDateTime, now: Instant) {
        val row = ContentValues().apply {
            put("at", at.toString())
            put("taken_at", now.toEpochMilli())
        }
        writableDatabase.insertWithOnConflict("dose", null, row, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun undo(at: LocalDateTime) {
        writableDatabase.delete("dose", "at = ?", arrayOf(at.toString()))
    }
}
