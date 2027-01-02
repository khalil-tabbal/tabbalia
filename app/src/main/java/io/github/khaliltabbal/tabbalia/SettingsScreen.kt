package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** Every tap is saved at once: there is no "Save" button to forget. */
@Composable
fun SettingsScreen(
    schedule: WeeklySchedule,
    today: DayOfWeek,
    country: String?,
    version: String,
    onChange: (WeeklySchedule) -> Unit,
    onCountry: () -> Unit,
    onThoughts: () -> Unit,
    onMusic: () -> Unit,
    onAlarmLog: () -> Unit,
    onFamily: () -> Unit,
    onUse: () -> Unit,
    onBack: () -> Unit,
) {
    var day by rememberSaveable { mutableStateOf(today) }
    var copied by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf<Int?>(null) }
    val change = { changed: WeeklySchedule ->
        copied = false
        removing = null
        onChange(changed)
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ScreenTitle(R.string.settings, onBack)
            Text(
                stringResource(R.string.schedule_of, day.getDisplayName(TextStyle.FULL, Locale.FRENCH)),
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.SemiBold,
            )
            DayPicker(day, perRow = if (isCramped(300)) 3 else 7) {
                day = it
                copied = false
                removing = null
            }
            val slots = schedule.slots[day].orEmpty()
            if (slots.isEmpty()) Text(stringResource(R.string.no_slot), fontSize = 20.sp, lineHeight = 26.sp)
            slots.forEachIndexed { index, slot ->
                if (index == removing) {
                    Confirmation(
                        stringResource(R.string.slot_remove_question, slot.time.asHour()),
                        R.string.slot_remove_yes,
                        onYes = { change(schedule.remove(day, index)) },
                        onNo = { removing = null },
                    )
                } else {
                    SlotRow(slot, onChange = { change(schedule.with(day, index, it)) }, onRemove = { removing = index })
                }
            }
            // A new day starts with the form closed.
            key(day) { NewSlot(taken = slots.map { it.time }) { change(schedule.add(day, it)) } }
            Button(
                onClick = {
                    change(schedule.copyToAllDays(day))
                    copied = true
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Blue, contentColor = Color.White),
            ) {
                val label = if (copied) R.string.copied_to_all_days else R.string.copy_to_all_days
                ButtonText(stringResource(label), 20.sp, FontWeight.ExtraBold)
            }
            SecondaryButton(
                stringResource(R.string.country_of, country ?: stringResource(R.string.country_unknown)),
                Palette.Blue,
                onClick = onCountry,
            )
            SecondaryButton(R.string.music, Palette.Blue, onClick = onMusic)
            SecondaryButton(R.string.thoughts, Palette.Blue, onClick = onThoughts)
            SecondaryButton(R.string.family, Palette.Blue, onClick = onFamily)
            SecondaryButton(R.string.alarm_log, Palette.Blue, onClick = onAlarmLog)
            ResetSchedule(isDefault = schedule == WeeklySchedule.DEFAULT) { change(WeeklySchedule.DEFAULT) }
            SecondaryButton(R.string.use_title, Palette.Blue, onClick = onUse)
            About(version)
        }
    }
}

@Composable
fun About(version: String) {
    listOf(stringResource(R.string.not_medical_advice), stringResource(R.string.version, version)).forEach {
        Text(it, Modifier.fillMaxWidth(), fontSize = 18.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DayPicker(selected: DayOfWeek, perRow: Int, onPick: (DayOfWeek) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DayOfWeek.entries.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { day ->
                    val name = day.getDisplayName(TextStyle.FULL, Locale.FRENCH)
                    Choice(
                        name.take(3).replaceFirstChar { it.uppercase(Locale.FRENCH) },
                        day == selected,
                        if (perRow == 7) 18.sp.atMost(1f) else 18.sp,
                        Modifier.weight(1f).semantics {
                            contentDescription = name
                            this.selected = day == selected
                        },
                    ) { onPick(day) }
                }
                repeat(perRow - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SlotRow(slot: Slot, onChange: (Slot) -> Unit, onRemove: () -> Unit) {
    val time = slot.time.asHour()
    val removal = stringResource(R.string.slot_remove_this, time)
    Panel {
        TimeStepper(
            time,
            earlier = stringResource(R.string.slot_earlier, time),
            later = stringResource(R.string.slot_later, time),
            struck = !slot.enabled,
        ) { onChange(slot.shift(it)) }
        SideBySide(
            { SlotToggle(slot, it, onChange) },
            {
                Choice(
                    stringResource(R.string.slot_remove),
                    selected = false,
                    18.sp,
                    it.semantics { contentDescription = removal },
                    onClick = onRemove,
                )
            },
        )
    }
}

/** Opens in place, so the other times of the day stay in view. */
@Composable
private fun NewSlot(taken: List<LocalTime>, onAdd: (LocalTime) -> Unit) {
    var time by rememberSaveable { mutableStateOf<LocalTime?>(null) }
    val chosen = time
    if (chosen == null) {
        SecondaryButton(R.string.slot_add, Palette.Blue) { time = LocalTime.of(8, 0) }
        return
    }
    OpenedPanel {
        Text(stringResource(R.string.slot_new), fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
        TimeStepper("${chosen.hour}h", stringResource(R.string.hour_earlier), stringResource(R.string.hour_later)) {
            time = chosen.plusHours(it.toLong())
        }
        TimeStepper("%02d min".format(Locale.ROOT, chosen.minute), stringResource(R.string.minutes_earlier), stringResource(R.string.minutes_later)) {
            time = chosen.plusMinutes(it * 15L)
        }
        val free = chosen !in taken
        if (!free) {
            Text(stringResource(R.string.slot_exists, chosen.asHour()), fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
        }
        Choice(stringResource(R.string.slot_add_at, chosen.asHour()), selected = free, 20.sp, Modifier.fillMaxWidth(), enabled = free) {
            onAdd(chosen)
            time = null
        }
        Choice(stringResource(R.string.cancel), selected = false, 20.sp, Modifier.fillMaxWidth()) { time = null }
    }
}

@Composable
private fun ResetSchedule(isDefault: Boolean, onReset: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    var done by rememberSaveable { mutableStateOf(false) }
    if (asking) {
        Confirmation(
            stringResource(R.string.reset_question),
            R.string.reset_yes,
            onYes = {
                onReset()
                asking = false
                done = true
            },
            onNo = { asking = false },
        )
    } else {
        SecondaryButton(if (done && isDefault) R.string.reset_done else R.string.reset, Palette.Blue) { asking = true }
    }
}

/** Asked in place of the button just tapped: a slip of the finger changes nothing. */
@Composable
fun Confirmation(question: String, yes: Int, onYes: () -> Unit, onNo: () -> Unit) = OpenedPanel {
    Text(
        question,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Choice(stringResource(R.string.keep), selected = true, 20.sp, Modifier.fillMaxWidth(), onClick = onNo)
    Choice(stringResource(yes), selected = false, 20.sp, Modifier.fillMaxWidth(), onClick = onYes)
}

/** Taller than the button it replaces: scrolls so that its last button is on screen. */
@Composable
fun OpenedPanel(content: @Composable ColumnScope.() -> Unit) {
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) { view.bringIntoView() }
    Panel(Modifier.bringIntoViewRequester(view), content)
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = Palette.Mist, contentColor = Palette.Ink) {
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Two buttons on one line, or one above the other when the text is too large. */
@Composable
private fun SideBySide(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (isCramped(300)) {
        first(Modifier.fillMaxWidth())
        second(Modifier.fillMaxWidth())
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

/** [onStep] receives -1 or 1. */
@Composable
private fun TimeStepper(text: String, earlier: String, later: String, struck: Boolean = false, onStep: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Step("−", earlier) { onStep(-1) }
        Text(
            text,
            Modifier.weight(1f),
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            textDecoration = if (struck) TextDecoration.LineThrough else null,
        )
        Step("+", later) { onStep(1) }
    }
}

@Composable
private fun SlotToggle(slot: Slot, modifier: Modifier, onChange: (Slot) -> Unit) {
    val description = stringResource(R.string.slot_reminder, slot.time.asHour())
    Choice(
        stringResource(if (slot.enabled) R.string.slot_on else R.string.slot_off),
        slot.enabled,
        18.sp,
        modifier.semantics {
            contentDescription = description
            role = Role.Switch
            toggleableState = ToggleableState(slot.enabled)
        },
    ) { onChange(slot.copy(enabled = !slot.enabled)) }
}

@Composable
private fun Step(sign: String, description: String, onClick: () -> Unit) {
    Choice(
        sign,
        selected = false,
        // A sign, not text: it does not need to grow with the rest.
        30.sp / LocalDensity.current.fontScale,
        Modifier.size(52.dp).semantics { contentDescription = description },
        onClick = onClick,
    )
}
