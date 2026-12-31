package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HistoryScreen(
    now: ZonedDateTime,
    start: LocalDate,
    days: (LocalDate, LocalDate) -> List<HistoryDay>,
    onBack: () -> Unit,
) {
    val today = now.toLocalDate()
    var view by rememberSaveable { mutableStateOf(HistoryView.DAY) }
    var day by rememberSaveable { mutableStateOf(today) }
    val first = view.first(day)
    val next = view.after(first)
    // Relu à chaque minute : une prise peut être confirmée depuis l'alarme.
    val shown = remember(now, first, next) { days(first, next.minusDays(1)) }
    val open = { picked: LocalDate ->
        day = picked
        view = HistoryView.DAY
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ScreenTitle(R.string.history, onBack)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryView.entries.forEach {
                    val tab = Modifier.weight(1f).semantics { selected = it == view }
                    Choice(stringResource(it.label), it == view, 20.sp.atMost(1f), tab) { view = it }
                }
            }
            BigText(view.title(first), 26.sp)
            when (view) {
                HistoryView.DAY -> DayDetail(shown.single(), now.zone)
                HistoryView.WEEK -> Week(shown, today, open)
                HistoryView.MONTH -> Month(shown, today, open)
            }
            if (view != HistoryView.DAY) Legend()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val size = 20.sp.atMost(1.3f)
                // Jamais plus loin qu'aujourd'hui, ni avant la première prise notée.
                Choice(stringResource(R.string.previous), false, size, Modifier.weight(1f), enabled = first > start) {
                    day = maxOf(start, first.minusDays(1))
                }
                Choice(stringResource(R.string.next), false, size, Modifier.weight(1f), enabled = next <= today) {
                    day = next
                }
            }
        }
    }
}

@Composable
private fun DayDetail(day: HistoryDay, zone: ZoneId) {
    if (day.doses.isEmpty()) {
        Text(stringResource(R.string.nothing_recorded), fontSize = 22.sp, lineHeight = 30.sp)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        day.doses.forEach { dose ->
            val (background, content, word) = dose.status.look()
            Surface(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                RoundedCornerShape(14.dp),
                if (dose.status == DoseStatus.LATER) Palette.Mist else background,
                content,
            ) {
                FlowRow(
                    Modifier.heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.Center,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    BigText(dose.at.toLocalTime().asHour(), 30.sp)
                    val detail = dose.takenAt?.let { stringResource(R.string.taken_at_short, it.hourIn(zone)) }
                    Text(
                        detail ?: stringResource(word),
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun Week(days: List<HistoryDay>, today: LocalDate, onOpen: (LocalDate) -> Unit) {
    val cramped = isCramped()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEach { day ->
            val description = day.describe(today)
            Surface(
                onClick = { onOpen(day.date) },
                modifier = Modifier.fillMaxWidth().described(description),
                enabled = day.date <= today,
                shape = RoundedCornerShape(14.dp),
                color = Palette.Mist,
                contentColor = Palette.Ink,
            ) {
                Column(
                    Modifier.heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Label(day.date.asShortDay(), Modifier.weight(0.8f))
                        when {
                            cramped -> Unit
                            day.date <= today -> Marks(day, Modifier.weight(1.5f), Alignment.CenterHorizontally)
                            else -> Box(Modifier.weight(1.5f))
                        }
                        Label(day.sum(today), Modifier.weight(0.8f), TextAlign.End)
                    }
                    if (cramped && day.date <= today) Marks(day, Modifier, Alignment.Start)
                }
            }
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier, align: TextAlign = TextAlign.Start) {
    Text(text, modifier, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = align)
}

@Composable
private fun Marks(day: HistoryDay, modifier: Modifier, align: Alignment.Horizontal) {
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp, align),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        day.doses.forEach { Mark(it.status) }
    }
}

@Composable
private fun Month(days: List<HistoryDay>, today: LocalDate, onOpen: (LocalDate) -> Unit) {
    val before = List(days.first().date.dayOfWeek.value - 1) { null }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            DayOfWeek.entries.forEach {
                Text(
                    it.getDisplayName(TextStyle.NARROW, Locale.FRENCH),
                    Modifier.weight(1f),
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
        }
        (before + days).chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                week.forEach { day ->
                    if (day == null) Box(Modifier.weight(1f)) else MonthCell(day, today, Modifier.weight(1f), onOpen)
                }
                repeat(7 - week.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MonthCell(day: HistoryDay, today: LocalDate, modifier: Modifier, onOpen: (LocalDate) -> Unit) {
    val mark = when (day.outcome(today)) {
        DayOutcome.TAKEN -> DoseStatus.TAKEN
        DayOutcome.MISSED -> DoseStatus.MISSED
        else -> null
    }
    val (background, content) = mark?.look() ?: Triple(Palette.Mist, Palette.Ink, 0)
    Surface(
        onClick = { onOpen(day.date) },
        modifier = modifier.described(day.describe(today)),
        enabled = day.date <= today,
        shape = RoundedCornerShape(10.dp),
        color = background,
        contentColor = content,
    ) {
        Column(
            Modifier.heightIn(min = 54.dp).padding(vertical = 4.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BigText("${day.date.dayOfMonth}", 20.sp.atMost(1.3f))
            if (mark != null) Mark(mark)
        }
    }
}

@Composable
private fun Legend() {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(DoseStatus.TAKEN to R.string.status_taken, DoseStatus.MISSED to R.string.legend_missed)
            .forEach { (status, word) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Mark(status)
                    Label(stringResource(word), Modifier)
                }
            }
        Label(stringResource(R.string.touch_a_day), Modifier)
    }
}

/** Coche ou croix : l'état se lit aussi sans distinguer le bleu du jaune. */
@Composable
private fun Mark(status: DoseStatus) {
    val (background, content) = status.look()
    Surface(shape = RoundedCornerShape(5.dp), color = background) {
        Canvas(Modifier.size(20.dp)) {
            val lines = when (status) {
                DoseStatus.TAKEN -> listOf(0.25f to 0.52f, 0.43f to 0.7f, 0.77f to 0.3f).zipWithNext()
                DoseStatus.MISSED -> listOf((0.28f to 0.28f) to (0.72f to 0.72f), (0.72f to 0.28f) to (0.28f to 0.72f))
                else -> emptyList()
            }
            lines.forEach { (from, to) ->
                drawLine(
                    content,
                    Offset(from.first * size.width, from.second * size.height),
                    Offset(to.first * size.width, to.second * size.height),
                    2.5.dp.toPx(),
                    StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun HistoryDay.sum(today: LocalDate): String = when (outcome(today)) {
    DayOutcome.FUTURE -> stringResource(R.string.day_future)
    DayOutcome.EMPTY -> "–"
    else -> stringResource(R.string.taken_out_of, taken, doses.size)
}

/** « Mardi 5 janvier, 1 oubli » : ce que lit le lecteur d'écran. */
@Composable
private fun HistoryDay.describe(today: LocalDate): String {
    val outcome = when (outcome(today)) {
        DayOutcome.FUTURE -> stringResource(R.string.day_future)
        DayOutcome.EMPTY -> stringResource(R.string.day_empty)
        DayOutcome.ONGOING -> stringResource(R.string.day_ongoing)
        DayOutcome.TAKEN -> stringResource(R.string.day_taken)
        DayOutcome.MISSED -> pluralStringResource(R.plurals.day_missed, missed, missed)
    }
    return "${date.asDay()}, ${outcome.lowercase(Locale.FRENCH)}"
}

/** Remplace, pour le lecteur d'écran, des textes et des signes qui n'ont pas de sens lus un par un. */
private fun Modifier.described(text: String) = semantics(mergeDescendants = true) { contentDescription = text }
