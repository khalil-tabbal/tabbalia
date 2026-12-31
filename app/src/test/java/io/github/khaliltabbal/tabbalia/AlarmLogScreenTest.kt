package io.github.khaliltabbal.tabbalia

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h772dp-xxhdpi")
class AlarmLogScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun alarm(day: Int, hour: Int, late: Long?): AlarmEntry {
        val at = LocalDateTime.of(2027, 1, day, hour, 0)
        val due = at.toInstant(ZoneOffset.UTC)
        return AlarmEntry(at, due, late?.let { due.plusSeconds(it * 60 + 4) })
    }

    private fun show(entries: List<AlarmEntry>, fontScale: Float = 1.1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TabbaliaTheme { AlarmLogScreen(entries, onBack = {}) }
        }
    }

    @Test
    fun `late or silent alarms stand out`() {
        show(listOf(alarm(14, 13, 0), alarm(14, 10, 24), alarm(14, 7, null), alarm(13, 22, 0)))
        compose.capture("alarm-log")
        compose.onNodeWithText("À l’heure\u00A0: 2").assertIsDisplayed()
        compose.onNodeWithText("24\u00A0min de retard").assertIsDisplayed()
        compose.onNodeWithText("N’a pas sonné").assertIsDisplayed()
    }

    @Test
    fun `the page says when there is no alarm`() {
        show(emptyList(), fontScale = 2f)
        compose.onNodeWithText("Aucune alarme pour l’instant.").assertExists()
    }
}
