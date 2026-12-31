package io.github.khaliltabbal.tabbalia

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h772dp-xhdpi")
class CountryScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private var picked: Place? = null

    private fun show(chosen: Place?, fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TabbaliaTheme {
                val now = ZonedDateTime.of(2027, 1, 14, 13, 2, 0, 0, ZoneId.of("GMT"))
                CountryScreen(now, chosen, Place("America/Guadeloupe"), onPick = { picked = it }, onBack = {})
            }
        }
    }

    private fun tap(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).performClick()
    }

    @Test
    fun `the first launch requires an answer`() {
        show(chosen = null)
        compose.onNodeWithText("Retour").assertDoesNotExist()
        compose.onNodeWithText("14h02").assertIsDisplayed()
        compose.capture("country-first-launch")
        tap("Maroc")
        assertEquals(Place.MOROCCO_PLACE, picked)
    }

    @Test
    fun `another country is picked from the list`() {
        show(chosen = Place.MOROCCO_PLACE)
        tap("Autre pays")
        tap("Belgique")
        assertEquals("Belgique", picked?.country)
    }

    @Test
    fun `a country with several time zones asks for the city`() {
        show(chosen = Place.MOROCCO_PLACE, fontScale = 1.3f)
        compose.capture("country-settings")
        tap("Autre pays")
        tap("Canada")
        compose.capture("country-cities")
        tap("Toronto")
        assertEquals("America/Toronto", picked?.id)
    }
}
