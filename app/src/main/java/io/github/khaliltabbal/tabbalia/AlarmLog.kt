package io.github.khaliltabbal.tabbalia

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

/** An alarm expected at [due] for the dose [at]. [rang] is null when the phone never rang. */
data class AlarmEntry(val at: LocalDateTime, val due: Instant, val rang: Instant?) {
    val result: AlarmResult
        get() = when {
            rang == null -> AlarmResult.SILENT
            lateMinutes > 0 -> AlarmResult.LATE
            else -> AlarmResult.ON_TIME
        }

    /** Whole minutes: a few seconds late do not count. */
    val lateMinutes: Long get() = rang?.let { Duration.between(due, it).toMinutes() } ?: 0
}

enum class AlarmResult { ON_TIME, LATE, SILENT }
