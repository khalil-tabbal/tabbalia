package io.github.khaliltabbal.tabbalia

import android.content.res.Resources
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "13h" on the hour, "13h02" otherwise. */
fun LocalTime.asHour(): String = if (minute == 0) "${hour}h" else "%dh%02d".format(Locale.ROOT, hour, minute)

/** "Jeudi 14 janvier", "Vendredi 1er janvier" */
fun LocalDate.asDay(): String = "${french("EEEE")} ${asDate()}".capitalized()

/** "Du 11 au 17 janvier", "Du 28 décembre au 3 janvier": the week starting that day. */
fun LocalDate.asWeek(resources: Resources): String {
    val end = plusDays(6)
    return resources.getString(R.string.week_range, if (month == end.month) ordinal() else asDate(), end.asDate())
}

/** "Janvier 2027" */
fun LocalDate.asMonth(): String = french("MMMM yyyy").capitalized()

/** "Jeu. 14" */
fun LocalDate.asShortDay(): String = "${french("EEEE").take(3)}. $dayOfMonth".capitalized()

private fun LocalDate.asDate() = "${ordinal()} ${french("MMMM")}"

private fun LocalDate.ordinal() = if (dayOfMonth == 1) "1er" else "$dayOfMonth"

private fun LocalDate.french(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, Locale.FRENCH))

private fun String.capitalized() = replaceFirstChar { it.uppercase(Locale.FRENCH) }

/** "16h", "demain à 7h" or "lundi à 7h": the day is only said when it changes. */
fun ZonedDateTime.asNext(resources: Resources, now: ZonedDateTime): String {
    val hour = toLocalTime().asHour()
    return when (toLocalDate()) {
        now.toLocalDate() -> hour
        now.toLocalDate().plusDays(1) -> resources.getString(R.string.tomorrow_at, hour)
        else -> resources.getString(R.string.day_at, toLocalDate().french("EEEE"), hour)
    }
}

/** "Maroc : 13h02 (GMT)": leaves no doubt about the time the reminders follow. */
fun ZonedDateTime.asClock(country: String?): String {
    val offset = format(DateTimeFormatter.ofPattern("O", Locale.ROOT))
    return listOfNotNull(country, "${toLocalTime().asTime()} ($offset)").joinToString(" : ")
}

/** "13h00": minutes are always there, as on a clock. */
fun LocalTime.asTime(): String = "%dh%02d".format(Locale.ROOT, hour, minute)
