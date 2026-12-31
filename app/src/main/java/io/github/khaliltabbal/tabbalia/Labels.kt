package io.github.khaliltabbal.tabbalia

import android.icu.util.TimeZone
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** « 13h » pour une heure pile, « 13h02 » sinon. */
fun LocalTime.asHour(): String = if (minute == 0) "${hour}h" else "%dh%02d".format(Locale.ROOT, hour, minute)

/** « Jeudi 14 janvier », « Vendredi 1er janvier » */
fun LocalDate.asDay(): String = "${french("EEEE")} ${asDate()}".capitalized()

/** « Du 11 au 17 janvier », « Du 28 décembre au 3 janvier » : la semaine qui commence ce jour-là. */
fun LocalDate.asWeek(): String {
    val end = plusDays(6)
    return "Du ${if (month == end.month) ordinal() else asDate()} au ${end.asDate()}"
}

/** « Janvier 2027 » */
fun LocalDate.asMonth(): String = french("MMMM yyyy").capitalized()

/** « Jeu. 14 » */
fun LocalDate.asShortDay(): String = "${french("EEEE").take(3)}. $dayOfMonth".capitalized()

private fun LocalDate.asDate() = "${ordinal()} ${french("MMMM")}"

private fun LocalDate.ordinal() = if (dayOfMonth == 1) "1er" else "$dayOfMonth"

private fun LocalDate.french(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, Locale.FRENCH))

private fun String.capitalized() = replaceFirstChar { it.uppercase(Locale.FRENCH) }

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
