package io.github.khaliltabbal.tabbalia

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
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
@Config(qualifiers = "w360dp-h1100dp-xxhdpi")
class UseScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = LocalDateTime.of(2027, 1, 14, 14, 30).atZone(ZoneOffset.UTC)

    private fun show(fontScale: Float = 1.1f, content: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TabbaliaTheme { content() }
        }
    }

    private fun relative(name: String, doses: List<SharedDose>, follows: Boolean) =
        Relative(name, name, "key", SharedDoses(now.toInstant().minusSeconds(1200), Place("GMT"), doses, follows))

    private val family = FamilyState(
        now.toInstant(),
        "Maman",
        listOf(
            relative(
                "Papa",
                listOf(7 to DoseStatus.TAKEN, 10 to DoseStatus.TAKEN, 13 to DoseStatus.MISSED, 16 to DoseStatus.LATER).map { (hour, status) ->
                    now.toLocalDateTime().withHour(hour).withMinute(0).let { SharedDose(it, it.toInstant(ZoneOffset.UTC), status) }
                },
                follows = false,
            ),
            relative("Fils", emptyList(), follows = true),
        ),
        alerts = true,
        removed = false,
        follows = true,
    )

    @Composable
    private fun Follow() = FollowScreen(family, now, "Maroc", problem = null, onFix = {}, onAlerts = {}, onFamily = {}, onSettings = {})

    @Test
    fun `the first question has two answers`() {
        show { UseScreen(null, onPick = {}, onBack = {}) }
        compose.onNodeWithText("Suivre un proche").assertIsDisplayed()
        compose.capture("use")
    }

    @Test
    fun `the first question still fits with large text`() {
        show(1.6f) { UseScreen(null, onPick = {}, onBack = {}) }
        compose.onNodeWithText("Il montre si", substring = true).performScrollTo().assertIsDisplayed()
        compose.capture("use-large")
    }

    @Test
    fun `the home screen shows only those who take medicine`() {
        show { Follow() }
        compose.onNodeWithText("Oubli à\u00A013h").assertIsDisplayed()
        compose.onNodeWithText("Fils").assertDoesNotExist()
        compose.onNodeWithText("Retirer").assertDoesNotExist()
        compose.capture("follow")
    }

    @Test
    fun `the home screen still fits with large text`() {
        show(1.6f) { Follow() }
        compose.onNodeWithText("Réglages").performScrollTo().assertIsDisplayed()
        compose.capture("follow-large")
    }

    @Test
    fun `the others know that this phone only follows`() {
        show {
            FamilyScreen(family, busy = false, failed = false, onAlerts = {}, onAdd = {}, onRemove = {}, onLeave = {}, onBack = {})
        }
        compose.onNodeWithText("Suit les prises de ses proches").performScrollTo().assertIsDisplayed()
        compose.capture("family-follows")
    }
}
