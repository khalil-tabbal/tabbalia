package io.github.khaliltabbal.tabbalia

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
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
class HomeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private var now by mutableStateOf(ZonedDateTime.of(2027, 1, 14, 13, 2, 0, 0, ZoneId.of("Europe/Paris")))
    private var taken by mutableStateOf(mapOf<LocalDateTime, DoseRecord>())
    private var clockAlert by mutableStateOf<ClockAlert?>(null)
    private var problem by mutableStateOf<Problem?>(null)

    private fun show(fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TabbaliaTheme {
                val book = DoseBook(WeeklySchedule.DEFAULT, taken, Instant.EPOCH)
                HomeScreen(
                    HomeState(now, book.headline(now), book.dosesOn(now.toLocalDate(), now), "France", clockAlert = clockAlert, thought = "Le vent passe, l’arbre reste."),
                    problem = problem,
                    onFix = { problem = null },
                    onMove = { clockAlert = null },
                    onStay = { clockAlert = null },
                    onTake = { taken = taken + (it to DoseRecord(DoseEvent.TAKEN, now.toInstant())) },
                    onUndo = { taken = taken - it },
                    onHistory = {},
                    onSettings = {},
                )
            }
        }
    }

    @Test
    fun `un seul appui confirme et l'annulation revient en arriere`() {
        show()
        capture("accueil-a-prendre")
        compose.onNodeWithText("J’ai pris mon médicament").performClick()
        compose.onNodeWithText("C’est noté, pris à\u00A013h02").assertIsDisplayed()
        compose.onNodeWithText("Prochain médicament\u00A0: 16h").assertIsDisplayed()
        capture("accueil-pris")
        compose.onNodeWithText("Annuler, je me suis trompé").performClick()
        compose.onNodeWithText("J’ai pris mon médicament").assertIsDisplayed()
    }

    @Test
    fun `hors des heures de prise il n'y a rien a confirmer`() {
        now = now.withHour(15)
        show()
        compose.onNodeWithText("Rien à prendre maintenant").assertIsDisplayed()
        compose.onNodeWithText("J’ai pris mon médicament").assertDoesNotExist()
        capture("accueil-attente")
    }

    @Test
    fun `tout reste atteignable avec la plus grande taille de texte`() {
        show(fontScale = 2f)
        capture("accueil-grand-texte")
        compose.onNodeWithText("J’ai pris mon médicament").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("22h").performScrollTo().assertIsDisplayed()
        capture("accueil-grand-texte-bas")
    }

    @Test
    @Config(qualifiers = "w360dp-h772dp-xxhdpi")
    fun `un telephone etroit au texte un peu agrandi reste lisible`() {
        show(fontScale = 1.1f)
        compose.onNodeWithText("Historique").performScrollTo()
        capture("etroit-accueil")
        compose.onNodeWithText("Réglages").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `un reglage qui bloque les rappels est signale et se corrige`() {
        problem = Problem.NOTIFICATIONS
        show()
        compose.onNodeWithText("Les rappels ne peuvent pas s’afficher. Autorisez les notifications.").assertIsDisplayed()
        capture("accueil-reglage-manquant")
        compose.onNodeWithText("Corriger").performClick()
        compose.onNodeWithText("Corriger").assertDoesNotExist()
    }

    @Test
    fun `un voyage se regle en un appui`() {
        clockAlert = ClockAlert.Travel(Place.MOROCCO_PLACE, LocalTime.of(12, 2))
        show()
        capture("accueil-voyage")
        compose.onNodeWithText("Garder\u00A0: France").assertIsDisplayed()
        compose.onNodeWithText("Changer pour\u00A0: Maroc").performClick()
        compose.onNodeWithText("Garder\u00A0: France").assertDoesNotExist()
    }

    @Test
    fun `une heure de telephone fausse est signalee`() {
        clockAlert = ClockAlert.WrongHour(LocalTime.of(14, 2))
        show()
        capture("accueil-heure-fausse")
        compose.onNodeWithText("Votre téléphone affiche 14h02, mais il est 13h02 (France). Les rappels sonnent à la bonne heure.")
            .assertIsDisplayed()
    }

    private fun capture(name: String) = compose.capture(name)
}
