package io.github.khaliltabbal.tabbalia

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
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
    fun `an invitation stays open when the app is opened again from its icon`() {
        RuntimeEnvironment.getApplication().reminders.choosePlace(Place("Europe/Paris"))
        val invited = Intent(Intent.ACTION_VIEW, Uri.parse(link.toString()))
        Robolectric.buildActivity(MainActivity::class.java, invited).use { phone ->
            phone.setup()
            compose.onNodeWithText("tabbalia.example.org", substring = true).assertIsDisplayed()
            phone.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            compose.onNodeWithText("tabbalia.example.org", substring = true).assertIsDisplayed()
        }
    }
}
