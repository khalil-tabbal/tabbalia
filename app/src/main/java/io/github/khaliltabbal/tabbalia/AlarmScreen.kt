package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime

@Composable
fun AlarmScreen(
    state: HomeState,
    onTake: (LocalDateTime) -> Unit,
    onSnooze: (LocalDateTime) -> Unit,
    onUndo: (LocalDateTime) -> Unit,
    onClose: () -> Unit,
) {
    when (val headline = state.headline) {
        is Headline.TakeNow -> Page(Palette.Yellow, Palette.Ink) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                // Déjà immense : ne pas l'agrandir encore, « 13h30 » sortirait de l'écran.
                val hour = headline.dose.at.toLocalTime().asHour()
                val size = if (hour.length > 3) 110.sp else 150.sp
                BigText(hour, size / LocalDensity.current.fontScale)
                Text(
                    stringResource(R.string.time_for_medicine),
                    fontSize = 34.sp,
                    lineHeight = 42.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                state.sound?.label()?.let {
                    Text(
                        stringResource(R.string.music_is, it),
                        Modifier.padding(top = 10.dp),
                        fontSize = 20.sp,
                        lineHeight = 26.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            state.thought?.let {
                Surface(Modifier.fillMaxWidth().padding(vertical = 18.dp), RoundedCornerShape(20.dp), Color.White, Palette.Ink) {
                    Text(
                        it,
                        Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        fontSize = 24.sp,
                        lineHeight = 32.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                TakeButton(textSize = 40.sp, minHeight = 180.dp) { onTake(headline.dose.at) }
                SecondaryButton(R.string.snooze, Palette.Ink) { onSnooze(headline.dose.at) }
            }
        }

        is Headline.JustTaken -> Page(Palette.Blue, Color.White) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                BigText(stringResource(R.string.taken_at, headline.dose.takenAt!!.asHour()), 44.sp)
                NextDose(headline.next, state.now)
                state.thought?.let { Thought(it) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                SecondaryButton(R.string.undo, Color.White) { onUndo(headline.dose.at) }
                SecondaryButton(R.string.close, Color.White, onClick = onClose)
            }
        }

        is Headline.Waiting -> Unit
    }
}

/** Contenu en haut, boutons en bas ; défile si le texte agrandi ne tient pas. */
@Composable
private fun Page(background: Color, content: Color, body: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = background, contentColor = content) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(24.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) { body() }
        }
    }
}
