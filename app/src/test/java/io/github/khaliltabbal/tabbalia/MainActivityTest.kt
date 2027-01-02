package io.github.khaliltabbal.tabbalia

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1100dp-xxhdpi")
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val link = InviteLink("tabbalia.example.org", "a".repeat(43), "b".repeat(43))

    @Test
    fun `an invitation opened on first launch leads to the relatives, in one answer`() {
        val invited = Intent(Intent.ACTION_VIEW, Uri.parse(link.toString()))
        Robolectric.buildActivity(MainActivity::class.java, invited).use { phone ->
            phone.setup()
            compose.onNodeWithText("Suivre un proche").performClick()
            compose.onNodeWithText("Vous verrez si", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Non, plus tard").performClick()
            compose.onNodeWithText("rejoignez sa famille", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun `stopping the reminders asks first, and they come back`() {
        val reminders = RuntimeEnvironment.getApplication().reminders
        Robolectric.buildActivity(MainActivity::class.java).use { phone ->
            phone.setup()
            compose.onNodeWithText("Prendre mes médicaments").performClick()
            compose.onNodeWithText("France").performClick()
            compose.onNodeWithText("Réglages").performClick()
            compose.onNodeWithText("Usage de ce téléphone").performScrollTo().performClick()
            compose.onNodeWithText("Suivre un proche").performClick()
            assertEquals(Use.MEDICINE, reminders.use())
            compose.onNodeWithText("Oui, arrêter les rappels").performClick()
            assertEquals(Use.FOLLOW, reminders.use())
            compose.onNodeWithText("Réglages").performClick()
            compose.onNodeWithText("Usage de ce téléphone").performClick()
            compose.onNodeWithText("Prendre mes médicaments").performClick()
            compose.onNodeWithText("Historique").assertIsDisplayed()
            assertEquals(WeeklySchedule.DEFAULT, reminders.weeklySchedule())
        }
    }

    @Test
    fun `an invitation stays open when the app is opened again from its icon`() {
        RuntimeEnvironment.getApplication().reminders.run {
            chooseUse(Use.MEDICINE)
            choosePlace(Place("Europe/Paris"))
        }
        val invited = Intent(Intent.ACTION_VIEW, Uri.parse(link.toString()))
        Robolectric.buildActivity(MainActivity::class.java, invited).use { phone ->
            phone.setup()
            compose.onNodeWithText("tabbalia.example.org", substring = true).assertIsDisplayed()
            phone.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            compose.onNodeWithText("tabbalia.example.org", substring = true).assertIsDisplayed()
        }
    }
}
