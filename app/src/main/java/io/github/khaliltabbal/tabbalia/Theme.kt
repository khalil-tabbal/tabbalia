package io.github.khaliltabbal.tabbalia

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

object Palette {
    val Blue = Color(0xFF1747B5)
    val Yellow = Color(0xFFFFC531)
    val Ink = Color(0xFF10233F)
    val Mist = Color(0xFFD5E0F5)
}

@OptIn(ExperimentalTextApi::class)
private fun atkinson(weight: FontWeight) = Font(
    R.font.atkinson_hyperlegible_next,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** Police dessinée pour les personnes malvoyantes. */
private val Atkinson = FontFamily(
    atkinson(FontWeight.Normal),
    atkinson(FontWeight.SemiBold),
    atkinson(FontWeight.ExtraBold),
)

// Les deux styles que Material applique ici : texte courant et boutons.
private val AtkinsonTypography = Typography().run {
    copy(
        bodyLarge = bodyLarge.copy(fontFamily = Atkinson),
        labelLarge = labelLarge.copy(fontFamily = Atkinson),
    )
}

/** Toujours clair : les couleurs disent l'état d'une prise et ne doivent pas changer la nuit. */
@Composable
fun TabbaliaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Palette.Blue,
            background = Color.White,
            surface = Color.White,
            onBackground = Palette.Ink,
            onSurface = Palette.Ink,
        ),
        typography = AtkinsonTypography,
        content = content,
    )
}
