package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** [playing] est le son en cours d'écoute, au volume réel des alarmes. */
@Composable
fun MusicScreen(
    chosen: Sound,
    playing: Sound?,
    unreadable: Boolean,
    onPick: (Tune) -> Unit,
    onListen: (Sound?) -> Unit,
    onBrowse: () -> Unit,
    onBack: () -> Unit,
) {
    val sounds = listOfNotNull(chosen as? Sound.Own) + Tune.entries.map(Sound::Included)
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle(R.string.music, onBack)
            sounds.forEach { sound ->
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoundButton(sound, sound == chosen, Modifier.weight(1f)) {
                        if (sound is Sound.Included) onPick(sound.tune)
                    }
                    val isPlaying = sound == playing
                    val action = stringResource(if (isPlaying) R.string.stop else R.string.listen)
                    val description = "$action, ${sound.title()}"
                    Choice(
                        action,
                        selected = isPlaying,
                        18.sp.atMost(1f),
                        Modifier.width(92.dp).fillMaxHeight().semantics { contentDescription = description },
                    ) { onListen(sound.takeUnless { isPlaying }) }
                }
            }
            SecondaryButton(R.string.browse, Palette.Blue, onClick = onBrowse)
            if (unreadable) {
                Text(
                    stringResource(R.string.unreadable),
                    fontSize = 20.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(stringResource(R.string.music_ramp), fontSize = 18.sp, lineHeight = 26.sp)
            Text(
                AnnotatedString.fromHtml(
                    stringResource(R.string.credits),
                    TextLinkStyles(SpanStyle(Palette.Blue, textDecoration = TextDecoration.Underline)),
                ),
                fontSize = 16.sp,
                lineHeight = 24.sp,
            )
        }
    }
}

@Composable
private fun SoundButton(sound: Sound, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 84.dp).semantics { selected = chosen },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(2.dp, Palette.Blue),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (chosen) Palette.Blue else Color.White,
            contentColor = if (chosen) Color.White else Palette.Blue,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(sound.title(), fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)
            Text(sound.by(), fontSize = 18.sp, lineHeight = 24.sp)
        }
    }
}

@Composable
private fun Sound.title(): String = when (this) {
    is Sound.Own -> name
    is Sound.Included -> stringResource(tune.title)
}

@Composable
private fun Sound.by(): String = when (this) {
    is Sound.Own -> stringResource(R.string.own_music)
    is Sound.Included -> stringResource(tune.by)
}

/** « Vivaldi, L'Hiver », ou null pour la sonnerie simple. */
@Composable
fun Sound.label(): String? = when (this) {
    is Sound.Own -> name
    is Sound.Included -> if (tune == Tune.CHIME) null else "${stringResource(tune.by)}, ${stringResource(tune.title)}"
}
