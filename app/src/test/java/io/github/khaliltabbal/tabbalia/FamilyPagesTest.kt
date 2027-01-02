package io.github.khaliltabbal.tabbalia

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1100dp-xxhdpi")
class FamilyPagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val server = TestServer.create()

    private fun phone(name: String): Family {
        val context = object : ContextWrapper(app) {
            override fun createDeviceProtectedStorageContext(): Context = this
            override fun getDatabasePath(file: String): File = super.getDatabasePath("$name-$file")
        }
        return Reminders(context, { server }) { ZonedDateTime.now(ZoneId.of("GMT")) }.family
    }

    @Test
    fun `adding a phone ends when a code is scanned, not while typing`() {
        val son = phone("son")
        son.join(server.newFamily(), "Fils")
        val (early, scanned) = List(2) { son.invite("Invité $it", false, CODE_LIFETIME) }
        var done = false
        compose.setContent { TabbaliaTheme { AddPhonePage(son) { done = true } } }

        fun join(name: String, link: InviteLink) {
            phone(name).run {
                join(link, "")
                sync()
            }
            son.sync()
            compose.waitForIdle()
        }

        compose.onNodeWithText("Papa").performClick()
        join("early", early)
        assertFalse(done)
        compose.onNodeWithText("Afficher le code").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Afficher le code")).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        assertFalse(done)
        join("scanned", scanned)
        compose.waitUntil(10_000) { done }
        assertTrue(done)
    }
}
