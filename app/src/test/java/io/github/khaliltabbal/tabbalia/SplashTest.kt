package io.github.khaliltabbal.tabbalia

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class SplashTest {
    @Test
    fun `l'ecran de demarrage montre le logo sur fond bleu`() {
        val context: Application = RuntimeEnvironment.getApplication()
        val image = Bitmap.createBitmap(780, 1688, Bitmap.Config.ARGB_8888)
        context.getDrawable(R.drawable.splash_window)!!.apply {
            setBounds(0, 0, image.width, image.height)
            draw(Canvas(image))
        }
        File("build/captures/demarrage.png").apply { parentFile!!.mkdirs() }.outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertEquals(Color.parseColor("#1747B5"), image.getPixel(10, 10))
        assertEquals(Color.parseColor("#FFC531"), image.getPixel(390, 844 - 110))
        // La version, sous le nom : cadre de 80 dp posé à 60 dp du bas, texte entre 60 et 76 dp dans ce cadre.
        val top = image.height - (60 + 80 - 60) * 2
        assertTrue((top until top + 32).any { y -> (190 until 590).any { x -> image.getPixel(x, y) == Color.WHITE } })
    }
}
