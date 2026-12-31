package io.github.khaliltabbal.tabbalia

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import java.time.LocalDateTime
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
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class AlarmScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = ZonedDateTime.of(2027, 1, 14, 13, 2, 0, 0, ZoneId.of("GMT"))
    private val lunch = LocalDateTime.of(2027, 1, 14, 13, 0)
    private val calls = mutableListOf<String>()

    private fun show(headline: Headline, fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TabbaliaTheme {
                AlarmScreen(
                    HomeState(now, headline, emptyList(), thought = "Les étoiles brillent aussi quand on ne les voit pas.", sound = Sound.Included(Tune.WINTER)),
                    onTake = { calls += "pris $it" },
                    onSnooze = { calls += "plus tard $it" },
                    onUndo = { calls += "annule $it" },
                    onClose = { calls += "ferme" },
                )
            }
        }
    }

    @Test
    fun `one tap confirms or snoozes the alarm`() {
        show(Headline.TakeNow(Dose(lunch, DoseStatus.DUE)))
        compose.capture("alarm")
        compose.onNodeWithText("J’ai pris mon médicament").performClick()
        compose.onNodeWithText("Rappeler dans 10 minutes").performClick()
        assertEquals(listOf("pris $lunch", "plus tard $lunch"), calls)
    }

    @Test
    fun `after confirming one can undo or close`() {
        show(Headline.JustTaken(Dose(lunch, DoseStatus.TAKEN, now.toLocalTime()), now.withHour(16).withMinute(0)))
        compose.capture("alarm-taken")
        compose.onNodeWithText("Annuler, je me suis trompé").performClick()
        compose.onNodeWithText("Fermer").performClick()
        assertEquals(listOf("annule $lunch", "ferme"), calls)
    }

    @Test
    fun `buttons stay reachable at the largest text size`() {
        show(Headline.TakeNow(Dose(lunch.withMinute(30), DoseStatus.DUE)), fontScale = 2f)
        compose.capture("alarm-large-text")
        compose.onNodeWithText("J’ai pris mon médicament").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Rappeler dans 10 minutes").performScrollTo().assertIsDisplayed()
    }
}
