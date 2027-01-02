package io.github.khaliltabbal.tabbalia

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private var schedule by mutableStateOf(WeeklySchedule.DEFAULT)

    private fun show(fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TabbaliaTheme { SettingsScreen(schedule, THURSDAY, "Maroc", "1.2.3", onChange = { schedule = it }, onCountry = {}, onThoughts = {}, onMusic = {}, onAlarmLog = {}, onFamily = {}, onUse = {}, onBack = {}) }
        }
    }

    private fun tapText(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun times(day: DayOfWeek) = schedule.slots.getValue(day).map { it.time.asHour() }

    private fun tap(description: String) = compose.onNodeWithContentDescription(description).performScrollTo().performClick()

    @Test
    fun `each day is set separately`() {
        show()
        compose.onNodeWithText("Horaires du jeudi").assertIsDisplayed()
        tap("vendredi")
        tap("7h, 15 minutes plus tard")
        tap("Rappel de 22h")
        assertEquals(Slot(LocalTime.of(7, 15)), schedule.slots.getValue(FRIDAY).first())
        assertEquals(Slot(LocalTime.of(22, 0), enabled = false), schedule.slots.getValue(FRIDAY).last())
        assertEquals(WeeklySchedule.DEFAULT.slots[THURSDAY], schedule.slots[THURSDAY])
        compose.capture("settings")
    }

    @Test
    fun `the times of one day are copied to the whole week`() {
        show()
        tap("7h, 15 minutes plus tôt")
        compose.onNodeWithText("Copier sur tous les jours").performScrollTo().performClick()
        compose.onNodeWithText("Copié sur tous les jours").assertIsDisplayed()
        assertEquals(LocalTime.of(6, 45), schedule.slots.getValue(MONDAY).first().time)
    }

    @Test
    fun `everything stays reachable at the largest text size`() {
        show(fontScale = 2f)
        compose.capture("settings-large-text")
        tap("22h, 15 minutes plus tôt")
        compose.onNodeWithText("Copier sur tous les jours").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h772dp-xxhdpi")
    fun `a narrow phone with slightly larger text stays readable`() {
        schedule = schedule.with(THURSDAY, 2, Slot(LocalTime.of(12, 45)))
        show(fontScale = 1.1f)
        compose.capture("narrow-settings")
        compose.onNodeWithText("12h45").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Version 1.2.3").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("ne remplace pas l’avis d’un médecin", substring = true).assertIsDisplayed()
        compose.capture("narrow-settings-bottom")
    }

    @Test
    fun `a time is added to the day on screen only`() {
        show()
        tapText("Ajouter une prise")
        tap("Une heure plus tard")
        tap("15 minutes plus tard")
        compose.capture("settings-add")
        tapText("Ajouter à 9h15")
        assertEquals(listOf("7h", "9h15", "10h", "13h", "16h", "19h", "22h"), times(THURSDAY))
        assertEquals(WeeklySchedule.DEFAULT.slots[FRIDAY], schedule.slots[FRIDAY])
        compose.onNodeWithText("Ajouter une prise").assertExists()
    }

    @Test
    fun `the same time cannot be added twice`() {
        show()
        tapText("Ajouter une prise")
        tap("Une heure plus tôt")
        compose.onNodeWithText("Il y a déjà une prise à 7h").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ajouter à 7h").assertIsNotEnabled()
        tapText("Annuler")
        assertEquals(WeeklySchedule.DEFAULT, schedule)
    }

    @Test
    fun `the new time goes around the clock`() {
        show()
        tapText("Ajouter une prise")
        repeat(9) { tap("Une heure plus tôt") }
        tap("15 minutes plus tôt")
        tapText("Ajouter à 22h45")
        assertEquals("22h45", times(THURSDAY).last())
    }

    @Test
    fun `removing a time asks for confirmation`() {
        show()
        tap("Supprimer la prise de 13h")
        assertEquals(WeeklySchedule.DEFAULT, schedule)
        compose.onNodeWithText("Supprimer la prise de 13h\u00A0?").performScrollTo().assertIsDisplayed()
        compose.capture("settings-remove")
        tapText("Non, garder")
        assertEquals(WeeklySchedule.DEFAULT, schedule)
        tap("Supprimer la prise de 13h")
        tapText("Oui, supprimer")
        assertEquals(listOf("7h", "10h", "16h", "19h", "22h"), times(THURSDAY))
        assertEquals(WeeklySchedule.DEFAULT.slots[FRIDAY], schedule.slots[FRIDAY])
    }

    @Test
    fun `changing day forgets the pending removal`() {
        show()
        tap("Supprimer la prise de 13h")
        tap("vendredi")
        compose.onNodeWithText("Oui, supprimer").assertDoesNotExist()
    }

    @Test
    fun `a day can lose all its times`() {
        schedule = WeeklySchedule(schedule.slots + (THURSDAY to emptyList()))
        show()
        compose.onNodeWithText("Aucune prise ce jour-là").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `the default times come back after confirmation`() {
        val changed = schedule.remove(THURSDAY, 0).add(FRIDAY, LocalTime.of(8, 0))
        schedule = changed
        show()
        tapText("Rétablir les horaires par défaut")
        assertEquals(changed, schedule)
        compose.capture("settings-reset")
        tapText("Non, garder")
        assertEquals(changed, schedule)
        tapText("Rétablir les horaires par défaut")
        tapText("Oui, rétablir")
        assertEquals(WeeklySchedule.DEFAULT, schedule)
        compose.onNodeWithText("Horaires par défaut rétablis").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h1800dp-xxhdpi")
    fun `adding and removing stay readable on a narrow phone with larger text`() {
        show(fontScale = 1.3f)
        tap("Supprimer la prise de 10h")
        tapText("Ajouter une prise")
        compose.capture("narrow-settings-edit")
        compose.onNodeWithText("Ajouter à 8h").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `what opens under the finger is shown whole`() {
        show()
        tapText("Rétablir les horaires par défaut")
        compose.onNodeWithText("Oui, rétablir").assertIsDisplayed()
        tapText("Ajouter une prise")
        compose.onNodeWithText("Nouvelle prise").assertIsDisplayed()
        compose.onNodeWithText("Annuler").assertIsDisplayed()
        compose.capture("settings-add-form")
    }
}
