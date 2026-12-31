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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.lifecycleScope
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Displayed state, reread every minute, after each confirmation and when returning to the app. */
@Composable
fun rememberHomeState(reminders: Reminders): HomeState {
    var state by remember { mutableStateOf(reminders.home()) }
    LifecycleStartEffect(reminders) {
        val refresh = lifecycleScope.launch {
            launch { reminders.changes.collect { state = reminders.home() } }
            while (true) {
                delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
                state = reminders.home()
            }
        }
        onStopOrDispose { refresh.cancel() }
    }
    return state
}

private const val MINUTE_MS = 60_000L

data class HomeState(
    val now: ZonedDateTime,
    val headline: Headline,
    val today: List<Dose>,
    val country: String? = null,
    /** Null until someone chooses the country. */
    val chosen: Place? = null,
    val clockAlert: ClockAlert? = null,
    /** Thought for the highlighted dose. */
    val thought: String? = null,
    /** Alarm music. */
    val sound: Sound? = null,
)

/** The time shown by the phone is not the one the reminders follow. */
sealed interface ClockAlert {
    /** The phone switched to the time of [place]. */
    data class Travel(val place: Place, val shown: LocalTime) : ClockAlert

    /** The phone shows the wrong time for its own country. */
    data class WrongHour(val shown: LocalTime) : ClockAlert
}

@Composable
fun HomeScreen(
    state: HomeState,
    problem: Problem?,
    onFix: (Problem) -> Unit,
    onMove: (Place) -> Unit,
    onStay: () -> Unit,
    onTake: (LocalDateTime) -> Unit,
    onUndo: (LocalDateTime) -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            // Fills the screen when there is room, scrolls when text is very large.
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .height(IntrinsicSize.Max)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column {
                    BigText(state.now.toLocalDate().asDay(), 28.sp, Modifier.semantics { heading() })
                    Text(state.now.asClock(state.country), fontSize = 18.sp, lineHeight = 24.sp)
                }
                if (problem != null) ProblemCard(problem) { onFix(problem) }
                state.clockAlert?.let { ClockCard(it, state, onMove, onStay) }
                HeadlineCard(state, onTake, onUndo, Modifier.weight(1f))
                if (state.today.isNotEmpty()) DayGrid(state.today)
                Navigation(onHistory, onSettings)
            }
        }
    }
}

@Composable
private fun Navigation(onHistory: () -> Unit, onSettings: () -> Unit) {
    if (isCramped()) {
        SecondaryButton(R.string.history, Palette.Blue, onClick = onHistory)
        SecondaryButton(R.string.settings, Palette.Blue, onClick = onSettings)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton(R.string.history, Palette.Blue, Modifier.weight(1f), onHistory)
            SecondaryButton(R.string.settings, Palette.Blue, Modifier.weight(1f), onSettings)
        }
    }
}

/** A reminder that cannot ring is the worst failure: say it before anything else. */
@Composable
private fun ProblemCard(problem: Problem, onFix: () -> Unit) {
    Notice(stringResource(problem.message)) { NoticeButton(stringResource(R.string.fix), onFix) }
}

@Composable
private fun ClockCard(alert: ClockAlert, state: HomeState, onMove: (Place) -> Unit, onStay: () -> Unit) {
    val here = state.country ?: stringResource(R.string.chosen_country)
    when (alert) {
        is ClockAlert.Travel -> {
            val there = alert.place.country ?: alert.place.city
            Notice(stringResource(R.string.travel_question, there, alert.shown.asTime(), here)) {
                NoticeButton(stringResource(R.string.travel_yes, there)) { onMove(alert.place) }
                SecondaryButton(stringResource(R.string.travel_no, here), Palette.Ink, onClick = onStay)
            }
        }

        is ClockAlert.WrongHour ->
            Notice(stringResource(R.string.wrong_hour, alert.shown.asTime(), state.now.toLocalTime().asTime(), here)) {}
    }
}

@Composable
private fun Notice(text: String, actions: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        contentColor = Palette.Ink,
        border = BorderStroke(3.dp, Palette.Ink),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
            actions()
        }
    }
}

@Composable
private fun NoticeButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Ink, contentColor = Color.White),
    ) {
        ButtonText(text, 20.sp, FontWeight.SemiBold)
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
                val time = headline.dose.takenAt!!.asHour()
                BigText(stringResource(R.string.taken_at, time), 34.sp)
                NextDose(headline.next, state.now)
                state.thought?.let { Thought(it) }
            }
            Spacer(Modifier.height(24.dp))
            SecondaryButton(R.string.undo, Color.White) { onUndo(headline.dose.at) }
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
fun SecondaryButton(label: Int, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) =
    SecondaryButton(stringResource(label), color, modifier, onClick)

@Composable
fun SecondaryButton(label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, color),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) {
        ButtonText(label, 20.sp, FontWeight.SemiBold)
    }
}

@Composable
fun TakeButton(textSize: TextUnit = 30.sp, minHeight: Dp = 124.dp, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Blue, contentColor = Color.White),
        contentPadding = PaddingValues(16.dp),
    ) {
        ButtonText(stringResource(R.string.take), textSize, FontWeight.ExtraBold)
    }
}

@Composable
fun NextDose(next: ZonedDateTime?, now: ZonedDateTime) {
    val text = next?.let { stringResource(R.string.next_dose, it.asNext(LocalResources.current, now)) } ?: stringResource(R.string.no_reminder)
    Text(text, fontSize = 24.sp, lineHeight = 32.sp)
}

/** Thought shown after confirming, on blue. */
@Composable
fun Thought(text: String) {
    Text(
        text,
        Modifier.padding(top = 14.dp),
        color = Palette.Yellow,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold,
    )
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

/** Three doses per row, two when space is tight: the longest status must fit whole. */
@Composable
private fun DayGrid(doses: List<Dose>) {
    val perRow = if (isCramped()) 2 else 3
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

/** Background, text and word for a dose. */
fun DoseStatus.look(): Triple<Color, Color, Int> = when (this) {
    DoseStatus.TAKEN -> Triple(Palette.Blue, Color.White, R.string.status_taken)
    DoseStatus.MISSED -> Triple(Palette.Yellow, Palette.Ink, R.string.status_missed)
    DoseStatus.DUE -> Triple(Palette.Yellow, Palette.Ink, R.string.status_due)
    DoseStatus.LATER -> Triple(Color.White, Palette.Ink, R.string.status_later)
    DoseStatus.UNKNOWN -> Triple(Color.Transparent, Palette.Ink, R.string.status_unknown)
}

@Composable
private fun DoseCell(dose: Dose, modifier: Modifier) {
    val (background, content, word) = dose.status.look()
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
fun BigText(text: String, size: TextUnit, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = size, lineHeight = size * 1.15f, fontWeight = FontWeight.ExtraBold)
}

@Composable
fun ButtonText(text: String, size: TextUnit, weight: FontWeight) {
    Text(text, fontSize = size, lineHeight = size * 1.2f, fontWeight = weight, textAlign = TextAlign.Center)
}

/** Header of the screens opened from the home screen. */
@Composable
fun ScreenTitle(title: Int, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Choice(stringResource(R.string.back), selected = false, 20.sp, padding = 18.dp, onClick = onBack)
        BigText(stringResource(title), 30.sp.atMost(1.15f), Modifier.semantics { heading() })
    }
}

/** White button with a blue border, filled when selected. */
@Composable
fun Choice(
    text: String,
    selected: Boolean,
    size: TextUnit,
    modifier: Modifier = Modifier,
    padding: Dp = 0.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(2.dp, if (enabled) Palette.Blue else Palette.Mist),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Palette.Blue else Color.White,
            contentColor = if (selected) Color.White else Palette.Blue,
        ),
        contentPadding = PaddingValues(horizontal = padding),
    ) {
        ButtonText(text, size, FontWeight.SemiBold)
    }
}

/** Short text in a narrow cell only grows up to [scale] times its size. */
@Composable
fun TextUnit.atMost(scale: Float): TextUnit = this * minOf(1f, scale / LocalDensity.current.fontScale)

/**
 * True when the screen is too narrow for the chosen text size. A 360 dp phone with slightly
 * enlarged text, a common Samsung setting, is already affected.
 */
@Composable
fun isCramped(comfortableWidth: Int = 345): Boolean {
    val width = LocalWindowInfo.current.containerDpSize.width.value
    return width / LocalDensity.current.fontScale < comfortableWidth
}
