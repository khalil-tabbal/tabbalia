package io.github.khaliltabbal.tabbalia

import android.icu.util.TimeZone
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** « 13h » pour une heure pile, « 13h02 » sinon. */
fun LocalTime.asHour(): String = if (minute == 0) "${hour}h" else "%dh%02d".format(Locale.ROOT, hour, minute)

/** « Jeudi 14 janvier » */
fun ZonedDateTime.asDay(): String =
    format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)).replaceFirstChar { it.uppercase(Locale.FRENCH) }

/** « 16h », « demain à 7h » ou « lundi à 7h » : le jour n'est dit que s'il change. */
fun ZonedDateTime.asNext(now: ZonedDateTime): String {
    val hour = toLocalTime().asHour()
    return when (toLocalDate()) {
        now.toLocalDate() -> hour
        now.toLocalDate().plusDays(1) -> "demain à $hour"
        else -> format(DateTimeFormatter.ofPattern("EEEE", Locale.FRENCH)) + " à $hour"
    }
}

/** « Maroc : 13h02 (GMT) » : lève le doute sur l'heure suivie par les rappels. */
fun ZonedDateTime.asClock(): String {
    val time = "%dh%02d".format(Locale.ROOT, hour, minute)
    val offset = format(DateTimeFormatter.ofPattern("O", Locale.ROOT))
    return listOfNotNull(zone.country(), "$time ($offset)").joinToString(" : ")
}

private fun ZoneId.country(): String? {
    // « 001 » désigne le monde entier : c'est la réponse pour GMT ou UTC.
    val region = runCatching { TimeZone.getRegion(id) }.getOrNull()?.takeIf { it.length == 2 } ?: return null
    return Locale.Builder().setRegion(region).build().getDisplayCountry(Locale.FRENCH)
}
