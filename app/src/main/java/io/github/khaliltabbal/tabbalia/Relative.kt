package io.github.khaliltabbal.tabbalia

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.json.JSONArray
import org.json.JSONObject

/** Time left to a phone to say that a dose is missed, before its silence counts as "no news". */
val NEWS_MARGIN: Duration = Duration.ofMinutes(10)

/** A dose as its owner's phone sees it. [due] is the same instant everywhere, unlike [at]. */
data class SharedDose(val at: LocalDateTime, val due: Instant, val status: DoseStatus, val takenAt: LocalTime? = null)

/** What a phone tells its family: yesterday's doses, today's, and those of the week ahead. [follows]: nobody takes medicine here. */
data class SharedDoses(val sentAt: Instant, val place: Place, val doses: List<SharedDose>, val follows: Boolean = false)

enum class RelativeDoseStatus { TAKEN, MISSED, DUE, LATER, NO_NEWS }

data class RelativeDose(val at: LocalDateTime, val status: RelativeDoseStatus)

/** Another phone of the family. [name] and [shared] are null until its first message. */
data class Relative(
    val id: String,
    val name: String? = null,
    val publicKey: String? = null,
    val shared: SharedDoses? = null,
    /** Last missed dose already announced on this phone. */
    val announced: LocalDateTime? = null,
) {
    /** The day on this person's clock. */
    fun today(now: Instant): LocalDate? = shared?.let { now.atZone(it.place.zone).toLocalDate() }

    fun dosesToday(now: Instant): List<RelativeDose> =
        shared?.doses.orEmpty().filter { it.at.toLocalDate() == today(now) }.map { RelativeDose(it.at, it.statusAt(now)) }

    /** Silence is never a missed dose: the phone may be off, or away from the Internet. */
    fun isSilent(now: Instant): Boolean = when {
        shared == null -> true
        // No reminder at all: nothing to tell.
        shared.doses.isEmpty() -> false
        else -> shared.doses.any { it.statusAt(now) == RelativeDoseStatus.NO_NEWS } || now > shared.sentAt + LONGEST_SILENCE
    }

    fun next(now: Instant): SharedDose? = shared?.doses?.firstOrNull { it.due > now && it.status == DoseStatus.LATER }

    /** Missed doses not announced yet. Old ones learnt after a long silence would only worry. */
    fun toAnnounce(now: Instant): List<SharedDose> = shared?.doses.orEmpty().filter {
        it.status == DoseStatus.MISSED && (announced == null || it.at > announced) && it.due > now - ANNOUNCED_FOR
    }

    /** When to ask the server whether an expected dose was missed: soon after, then twice more in case the other phone is late. */
    fun nextCheck(now: Instant): Instant? = shared?.doses.orEmpty()
        .filter { it.status == DoseStatus.LATER || it.status == DoseStatus.DUE }
        .flatMap { dose -> CHECKS.map { dose.due + MISSED_AFTER + it } }
        .filter { it > now }
        .minOrNull()

    private fun SharedDose.statusAt(now: Instant) = when {
        status == DoseStatus.TAKEN -> RelativeDoseStatus.TAKEN
        status == DoseStatus.MISSED -> RelativeDoseStatus.MISSED
        now < due -> RelativeDoseStatus.LATER
        now < due + MISSED_AFTER + NEWS_MARGIN -> RelativeDoseStatus.DUE
        else -> RelativeDoseStatus.NO_NEWS
    }

    companion object {
        /** Days of doses sent ahead: a phone that stays silent longer has nothing left to show. */
        const val DAYS_AHEAD = 7L

        private val LONGEST_SILENCE = Duration.ofDays(DAYS_AHEAD)
        private val ANNOUNCED_FOR = Duration.ofHours(24)
        private val CHECKS = listOf(3L, 20L, 60L).map(Duration::ofMinutes)
    }
}

fun SharedDoses.toJson(): JSONObject = json(
    "sentAt" to sentAt.toEpochMilli(),
    "place" to place.id,
    "follows" to follows,
    "doses" to JSONArray(
        doses.map { json("at" to it.at.toString(), "due" to it.due.toEpochMilli(), "status" to it.status.name, "takenAt" to it.takenAt?.toString()) },
    ),
)

fun JSONObject.toSharedDoses() = SharedDoses(
    Instant.ofEpochMilli(getLong("sentAt")),
    Place(getString("place")),
    getJSONArray("doses").objects().map {
        SharedDose(
            LocalDateTime.parse(it.getString("at")),
            Instant.ofEpochMilli(it.getLong("due")),
            DoseStatus.valueOf(it.getString("status")),
            it.textOrNull("takenAt")?.let(LocalTime::parse),
        )
    },
    optBoolean("follows"),
)
