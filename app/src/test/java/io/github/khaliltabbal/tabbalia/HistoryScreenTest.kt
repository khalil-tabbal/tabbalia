package io.github.khaliltabbal.tabbalia

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class HistoryScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = ZonedDateTime.of(2027, 1, 14, 13, 0, 0, 0, ZoneId.of("GMT"))
    private val start = LocalDate.of(2026, 12, 30)

    /** As in the mockup: one missed dose on January 5, 9 and 12, everything else taken. */
    private val book = DoseBook(
        WeeklySchedule.DEFAULT,
        generateSequence(start) { it.plusDays(1) }.takeWhile { it <= now.toLocalDate() }
            .flatMap { day -> listOf(7, 10, 13, 16, 19, 22).map { day.atTime(it, 0) } }
            .filter { it.atZone(now.zone) < now }
            .associateWith {
                val missed = it.year == 2027 && (it.dayOfMonth to it.hour) in setOf(5 to 19, 9 to 22, 12 to 16)
                DoseRecord(if (missed) DoseEvent.MISSED else DoseEvent.TAKEN, it.plusMinutes(4).atZone(now.zone).toInstant())
            },
        start.atStartOfDay(now.zone).toInstant(),
    )

    private fun show(fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TabbaliaTheme {
                HistoryScreen(
                    now,
                    start,
                    days = { from, to ->
                        generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.map { book.historyOf(it, now) }.toList()
                    },
                    onBack = {},
                )
            }
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    @Test
    fun `the day tells what was taken and when`() {
        show()
        compose.onNodeWithText("Jeudi 14 janvier").assertIsDisplayed()
        compose.onNodeWithText("Pris à\u00A07h04").assertIsDisplayed()
        compose.onNodeWithText("Suivant").assertIsNotEnabled()
        compose.capture("history-day")
    }

    @Test
    fun `tapping a day of the week opens its details`() {
        show()
        tap("Semaine")
        compose.onNodeWithText("Du 11 au 17 janvier").assertIsDisplayed()
        compose.capture("history-week")
        compose.onNodeWithContentDescription("Vendredi 15 janvier, à venir").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Mardi 12 janvier, 1 oubli").performClick()
        compose.onNodeWithText("Mardi 12 janvier").assertIsDisplayed()
        compose.onNodeWithText("Oublié").assertIsDisplayed()
    }

    @Test
    fun `the previous month can be browsed back to the first recorded day`() {
        show()
        tap("Mois")
        compose.capture("history-month")
        compose.onNodeWithContentDescription("Samedi 9 janvier, 1 oubli").assertIsDisplayed()
        tap("Précédent")
        compose.onNodeWithText("Décembre 2026").assertIsDisplayed()
        compose.onNodeWithText("Précédent").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Mercredi 30 décembre, tout est pris").performClick()
        compose.onNodeWithText("Mercredi 30 décembre").assertIsDisplayed()
    }

    @Test
    fun `everything stays readable at the largest text size`() {
        show(fontScale = 2f)
        compose.capture("history-day-large-text")
        tap("Semaine")
        compose.capture("history-week-large-text")
        tap("Mois")
        compose.capture("history-month-large-text")
        compose.onNodeWithText("Précédent").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h772dp-xxhdpi")
    fun `a narrow phone with slightly larger text stays readable`() {
        show(fontScale = 1.1f)
        tap("Semaine")
        compose.capture("narrow-week")
        tap("Mois")
        compose.capture("narrow-month")
        compose.onNodeWithText("Précédent").performScrollTo().assertIsDisplayed()
    }
}
