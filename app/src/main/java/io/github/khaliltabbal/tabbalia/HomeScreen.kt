package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import java.time.ZonedDateTime

data class HomeState(val now: ZonedDateTime, val headline: Headline, val today: List<Dose>)

@Composable
fun HomeScreen(state: HomeState, onTake: (LocalDateTime) -> Unit, onUndo: (LocalDateTime) -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            // Remplit l'écran quand la place suffit, défile quand le texte est très agrandi.
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .height(IntrinsicSize.Max)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column {
                    BigText(state.now.asDay(), 28.sp, Modifier.semantics { heading() })
                    Text(state.now.asClock(), fontSize = 18.sp, lineHeight = 24.sp)
                }
                HeadlineCard(state, onTake, onUndo, Modifier.weight(1f))
                if (state.today.isNotEmpty()) DayGrid(state.today)
            }
        }
    }
}

@Composable
private fun HeadlineCard(
    state: HomeState,
    onTake: (LocalDateTime) -> Unit,
    onUndo: (LocalDateTime) -> Unit,
    modifier: Modifier,
) {
    when (val headline = state.headline) {
        is Headline.TakeNow -> Card(Palette.Yellow, Palette.Ink, modifier) {
            Column {
                BigText(headline.dose.at.toLocalTime().asHour(), 76.sp)
                Text(
                    stringResource(R.string.time_for_medicine),
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(24.dp))
            TakeButton { onTake(headline.dose.at) }
        }

        is Headline.JustTaken -> Card(Palette.Blue, Color.White, modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val time = headline.dose.takenAt!!.hourIn(state.now.zone)
                BigText(stringResource(R.string.taken_at, time), 34.sp)
                NextDose(headline.next, state.now)
            }
            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                onClick = { onUndo(headline.dose.at) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(2.dp, Color.White),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) {
                ButtonText(stringResource(R.string.undo), 20.sp, FontWeight.SemiBold)
            }
        }

        is Headline.Waiting -> Card(Palette.Mist, Palette.Ink, modifier) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BigText(stringResource(R.string.nothing_now), 34.sp)
                NextDose(headline.next, state.now)
            }
        }
    }
}

@Composable
fun TakeButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 124.dp),
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Blue, contentColor = Color.White),
        contentPadding = PaddingValues(16.dp),
    ) {
        ButtonText(stringResource(R.string.take), 30.sp, FontWeight.ExtraBold)
    }
}

@Composable
private fun NextDose(next: ZonedDateTime?, now: ZonedDateTime) {
    val text = next?.let { stringResource(R.string.next_dose, it.asNext(now)) } ?: stringResource(R.string.no_reminder)
    Text(text, fontSize = 24.sp, lineHeight = 32.sp)
}

@Composable
private fun Card(background: Color, content: Color, modifier: Modifier, body: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(28.dp), background, content) {
        Column(
            Modifier.padding(22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) { body() }
    }
}

/** Trois prises par ligne, deux quand le texte est agrandi : « À prendre » doit tenir en entier. */
@Composable
private fun DayGrid(doses: List<Dose>) {
    val perRow = if (LocalDensity.current.fontScale > 1.3f) 2 else 3
    Column(
        Modifier.background(Palette.Mist, RoundedCornerShape(20.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        doses.chunked(perRow).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { DoseCell(it, Modifier.weight(1f)) }
                repeat(perRow - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DoseCell(dose: Dose, modifier: Modifier) {
    val (background, content, word) = when (dose.status) {
        DoseStatus.TAKEN -> Triple(Palette.Blue, Color.White, R.string.status_taken)
        DoseStatus.MISSED -> Triple(Palette.Yellow, Palette.Ink, R.string.status_missed)
        DoseStatus.DUE -> Triple(Palette.Yellow, Palette.Ink, R.string.status_due)
        DoseStatus.LATER -> Triple(Color.White, Palette.Ink, R.string.status_later)
        DoseStatus.UNKNOWN -> Triple(Color.Transparent, Palette.Ink, R.string.status_unknown)
    }
    Surface(
        modifier.fillMaxHeight().heightIn(min = 86.dp).semantics(mergeDescendants = true) {},
        RoundedCornerShape(12.dp),
        background,
        content,
    ) {
        Column(
            Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BigText(dose.at.toLocalTime().asHour(), 28.sp)
            Text(
                stringResource(word),
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun BigText(text: String, size: TextUnit, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = size, lineHeight = size * 1.15f, fontWeight = FontWeight.ExtraBold)
}

@Composable
private fun ButtonText(text: String, size: TextUnit, weight: FontWeight) {
    Text(text, fontSize = size, lineHeight = size * 1.2f, fontWeight = weight, textAlign = TextAlign.Center)
}
