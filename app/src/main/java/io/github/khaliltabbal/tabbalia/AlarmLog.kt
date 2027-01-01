package io.github.khaliltabbal.tabbalia

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

/** Une alarme attendue à [due] pour la prise [at]. [rang] est null si le téléphone n'a jamais sonné. */
data class AlarmEntry(val at: LocalDateTime, val due: Instant, val rang: Instant?) {
    val result: AlarmResult
        get() = when {
            rang == null -> AlarmResult.SILENT
            lateMinutes > 0 -> AlarmResult.LATE
            else -> AlarmResult.ON_TIME
        }

    /** Minutes entières : quelques secondes de retard ne comptent pas. */
    val lateMinutes: Long get() = rang?.let { Duration.between(due, it).toMinutes() } ?: 0
}

enum class AlarmResult { ON_TIME, LATE, SILENT }
