package io.github.khaliltabbal.tabbalia

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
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
            TabbaliaTheme { SettingsScreen(schedule, THURSDAY, "Maroc", "1.2.3", onChange = { schedule = it }, onCountry = {}, onThoughts = {}, onMusic = {}, onAlarmLog = {}, onBack = {}) }
        }
    }

    private fun tap(description: String) = compose.onNodeWithContentDescription(description).performScrollTo().performClick()

    @Test
    fun `chaque jour se regle separement`() {
        show()
        compose.onNodeWithText("Horaires du jeudi").assertIsDisplayed()
        tap("vendredi")
        tap("7h, 15 minutes plus tard")
        tap("Rappel de 22h")
        assertEquals(Slot(LocalTime.of(7, 15)), schedule.slots.getValue(FRIDAY).first())
        assertEquals(Slot(LocalTime.of(22, 0), enabled = false), schedule.slots.getValue(FRIDAY).last())
        assertEquals(WeeklySchedule.DEFAULT.slots[THURSDAY], schedule.slots[THURSDAY])
        compose.capture("reglages")
    }

    @Test
    fun `les horaires du jour se copient sur toute la semaine`() {
        show()
        tap("7h, 15 minutes plus tôt")
        compose.onNodeWithText("Copier sur tous les jours").performScrollTo().performClick()
        compose.onNodeWithText("Copié sur tous les jours").assertIsDisplayed()
        assertEquals(LocalTime.of(6, 45), schedule.slots.getValue(MONDAY).first().time)
    }

    @Test
    fun `tout reste atteignable avec la plus grande taille de texte`() {
        show(fontScale = 2f)
        compose.capture("reglages-grand-texte")
        tap("22h, 15 minutes plus tôt")
        compose.onNodeWithText("Copier sur tous les jours").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h772dp-xxhdpi")
    fun `un telephone etroit au texte un peu agrandi reste lisible`() {
        schedule = schedule.with(THURSDAY, 2, Slot(LocalTime.of(12, 45)))
        show(fontScale = 1.1f)
        compose.capture("etroit-reglages")
        compose.onNodeWithText("12h45").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Version 1.2.3").performScrollTo().assertIsDisplayed()
        compose.capture("etroit-reglages-bas")
    }
}
