package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pour savoir si ce téléphone fait bien sonner toutes les alarmes. [entries] commence par la plus récente. */
@Composable
fun AlarmLogScreen(entries: List<AlarmEntry>, onBack: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.safeDrawingPadding(),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ScreenTitle(R.string.alarm_log, onBack)
                    Text(stringResource(R.string.alarm_log_explained), fontSize = 20.sp, lineHeight = 28.sp)
                    if (entries.isEmpty()) {
                        Text(stringResource(R.string.alarm_log_empty), fontSize = 20.sp, lineHeight = 28.sp)
                    } else {
                        Summary(entries)
                    }
                }
            }
            entries.groupBy { it.at.toLocalDate() }.forEach { (day, alarms) ->
                item { BigText(day.asDay(), 22.sp, Modifier.padding(top = 10.dp).semantics { heading() }) }
                items(alarms) { AlarmRow(it) }
            }
        }
    }
}

@Composable
private fun Summary(entries: List<AlarmEntry>) {
    Column {
        AlarmResult.entries.forEach { result ->
            val label = when (result) {
                AlarmResult.ON_TIME -> R.string.alarms_on_time
                AlarmResult.LATE -> R.string.alarms_late
                AlarmResult.SILENT -> R.string.alarms_silent
            }
            Text(
                stringResource(label, entries.count { it.result == result }),
                fontSize = 20.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun AlarmRow(entry: AlarmEntry) {
    val good = entry.result == AlarmResult.ON_TIME
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (good) Palette.Mist else Palette.Yellow,
        contentColor = Palette.Ink,
    ) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            BigText(entry.at.toLocalTime().asHour(), 24.sp)
            Text(
                when (entry.result) {
                    AlarmResult.ON_TIME -> stringResource(R.string.alarm_on_time)
                    AlarmResult.LATE -> stringResource(R.string.alarm_late, entry.lateMinutes)
                    AlarmResult.SILENT -> stringResource(R.string.alarm_silent)
                },
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = if (good) FontWeight.Normal else FontWeight.SemiBold,
            )
        }
    }
}
