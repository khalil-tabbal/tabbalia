package io.github.khaliltabbal.tabbalia

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import java.time.LocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h772dp-xhdpi")
class ThoughtsTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val store = DoseStore(context)
    private val thoughts = Thoughts(context, store)
    private val first = LocalDateTime.of(2027, 1, 14, 7, 0)

    @After
    fun close() = store.close()

    @Test
    fun `aucune pensee ne revient avant que toutes soient passees`() {
        thoughts.add("  Ta petite-fille\n t’embrasse. ")
        val round = List(61) { thoughts.of(first.plusHours(it.toLong())) }
        assertEquals(61, round.toSet().size)
        assertTrue("Ta petite-fille t’embrasse." in round)
        assertNotEquals(round.last(), thoughts.of(first.plusHours(61)))
    }

    @Test
    fun `la pensee reste la meme pour une prise`() {
        assertEquals(thoughts.of(first), thoughts.of(first))
        assertEquals(thoughts.of(first), Thoughts(context, store).of(first))
    }

    @Test
    fun `une phrase s'ajoute et se retire`() {
        var own by mutableStateOf(emptyList<String>())
        compose.setContent {
            TabbaliaTheme { ThoughtsScreen(own, onAdd = { own = own + it }, onRemove = { own = own - it }, onBack = {}) }
        }
        compose.onNodeWithText("Ajouter cette phrase").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("Bonne journée !")
        compose.onNodeWithText("Ajouter cette phrase").performClick()
        assertEquals(listOf("Bonne journée !"), own)
        compose.capture("pensees")
        compose.onNodeWithContentDescription("Retirer\u00A0: Bonne journée !").performClick()
        assertTrue(own.isEmpty())
    }
}
