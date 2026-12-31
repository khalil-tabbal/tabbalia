package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Chaque appui est enregistré aussitôt : il n'y a pas de bouton « Enregistrer » à oublier. */
@Composable
fun SettingsScreen(
    schedule: WeeklySchedule,
    today: DayOfWeek,
    onChange: (WeeklySchedule) -> Unit,
    onBack: () -> Unit,
) {
    var day by rememberSaveable { mutableStateOf(today) }
    var copied by rememberSaveable { mutableStateOf(false) }
    val largeText = LocalDensity.current.fontScale > 1.3f

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Choice(stringResource(R.string.back), selected = false, 20.sp, padding = 18.dp, onClick = onBack)
                BigText(stringResource(R.string.settings), 30.sp, Modifier.semantics { heading() })
            }
            Text(
                stringResource(R.string.schedule_of, day.getDisplayName(TextStyle.FULL, Locale.FRENCH)),
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.SemiBold,
            )
            DayPicker(day, perRow = if (largeText) 3 else 7) {
                day = it
                copied = false
            }
            schedule.slots[day].orEmpty().forEachIndexed { index, slot ->
                SlotRow(slot, largeText) {
                    copied = false
                    onChange(schedule.with(day, index, it))
                }
            }
            Button(
                onClick = {
                    onChange(schedule.copyToAllDays(day))
                    copied = true
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Blue, contentColor = Color.White),
            ) {
                val label = if (copied) R.string.copied_to_all_days else R.string.copy_to_all_days
                ButtonText(stringResource(label), 20.sp, FontWeight.ExtraBold)
            }
        }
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
                        18.sp,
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
private fun SlotRow(slot: Slot, largeText: Boolean, onChange: (Slot) -> Unit) {
    val time = slot.time.asHour()
    Surface(shape = RoundedCornerShape(14.dp), color = Palette.Mist, contentColor = Palette.Ink) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Step("−", stringResource(R.string.slot_earlier, time)) { onChange(slot.shift(-1)) }
                Text(
                    time,
                    Modifier.weight(1f),
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    textDecoration = if (slot.enabled) null else TextDecoration.LineThrough,
                )
                Step("+", stringResource(R.string.slot_later, time)) { onChange(slot.shift(1)) }
                if (!largeText) SlotToggle(slot, Modifier.weight(1.1f), onChange)
            }
            if (largeText) SlotToggle(slot, Modifier.fillMaxWidth(), onChange)
        }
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
        // Un signe, pas du texte : il n'a pas besoin de grandir avec le reste.
        30.sp / LocalDensity.current.fontScale,
        Modifier.size(52.dp).semantics { contentDescription = description },
        onClick = onClick,
    )
}

/** Bouton blanc bordé de bleu, plein quand il est choisi. */
@Composable
private fun Choice(
    text: String,
    selected: Boolean,
    size: TextUnit,
    modifier: Modifier = Modifier,
    padding: Dp = 0.dp,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(2.dp, Palette.Blue),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Palette.Blue else Color.White,
            contentColor = if (selected) Color.White else Palette.Blue,
        ),
        contentPadding = PaddingValues(horizontal = padding),
    ) {
        ButtonText(text, size, FontWeight.SemiBold)
    }
}
