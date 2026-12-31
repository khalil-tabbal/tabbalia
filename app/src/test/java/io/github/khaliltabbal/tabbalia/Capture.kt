package io.github.khaliltabbal.tabbalia

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import java.io.File

/** Images dans app/build/captures, pour comparer un écran à la maquette. */
fun ComposeTestRule.capture(name: String) {
    val file = File("build/captures/$name.png").apply { parentFile!!.mkdirs() }
    file.outputStream().use {
        onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}
