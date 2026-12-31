package io.github.khaliltabbal.tabbalia

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h772dp-xhdpi")
class MusicTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val store = DoseStore(context)
    private val music = Music(context, store)
    private val files = context.createDeviceProtectedStorageContext().filesDir
    private val song = Uri.parse("content://musique/1")

    @After
    fun close() = store.close()

    private fun phoneFile(readable: Boolean) {
        shadowOf(context.contentResolver).registerInputStream(song, ByteArrayInputStream(ByteArray(10)))
        if (readable) {
            val source = DataSource.toDataSource(File(files, "alarme.nouveau").path)
            ShadowMediaPlayer.addMediaInfo(source, ShadowMediaPlayer.MediaInfo(60_000, 0))
        }
    }

    @Test
    fun `un morceau choisi est retenu`() {
        assertEquals(Sound.Included(Tune.WINTER), music.chosen())
        music.choose(Tune.GYMNOPEDIE)
        assertEquals(Sound.Included(Tune.GYMNOPEDIE), Music(context, store).chosen())
    }

    @Test
    fun `un fichier du telephone est copie puis remplace par la sonnerie simple s'il disparait`() {
        phoneFile(readable = true)
        assertTrue(music.choose(song))
        assertTrue(music.chosen() is Sound.Own)
        assertTrue(File(files, "alarme").delete())
        assertEquals(Sound.Included(Tune.CHIME), music.chosen())
    }

    @Test
    fun `un fichier illisible ne change rien`() {
        music.choose(Tune.GYMNOPEDIE)
        phoneFile(readable = false)
        assertFalse(music.choose(song))
        assertEquals(Sound.Included(Tune.GYMNOPEDIE), music.chosen())
    }

    @Test
    fun `chaque morceau s'ecoute avant d'etre choisi`() {
        val calls = mutableListOf<Any?>()
        compose.setContent {
            TabbaliaTheme {
                MusicScreen(
                    chosen = Sound.Own("Notre chanson"),
                    playing = Sound.Included(Tune.GYMNOPEDIE),
                    unreadable = false,
                    onPick = { calls += it },
                    onListen = { calls += it },
                    onBrowse = { calls += "parcourir" },
                    onBack = {},
                )
            }
        }
        compose.capture("musique")
        compose.onNodeWithContentDescription("Écouter, L’Hiver, largo").performClick()
        compose.onNodeWithContentDescription("Arrêter, Gymnopédie n°\u00A01").performClick()
        compose.onNodeWithText("L’Hiver, largo").performClick()
        compose.onNodeWithText("Choisir dans le téléphone").performScrollTo().performClick()
        assertEquals(listOf(Sound.Included(Tune.WINTER), null, Tune.WINTER, "parcourir"), calls)
        compose.onNodeWithText("Enregistrements", substring = true).performScrollTo()
        compose.capture("musique-bas")
    }
}
