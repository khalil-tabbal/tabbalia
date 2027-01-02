package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Today's doses of each relative. [failed]: the last action could not reach the server. */
@Composable
fun FamilyScreen(
    state: FamilyState,
    busy: Boolean,
    failed: Boolean,
    onAlerts: (Boolean) -> Unit,
    onAdd: () -> Unit,
    onRemove: (Relative) -> Unit,
    onLeave: () -> Unit,
    onBack: () -> Unit,
) = Page(R.string.family, onBack) {
    if (state.me == null) {
        NoFamily(state)
        return@Page
    }
    if (failed) Failure()
    if (state.relatives.isEmpty()) Paragraph(stringResource(R.string.family_alone))
    state.relatives.forEach { RelativeCard(it, state, enabled = !busy) { onRemove(it) } }
    if (state.relatives.any { it.dosesToday(state.now).isNotEmpty() }) FamilyLegend()
    SecondaryButton(R.string.phone_add, Palette.Blue, onClick = onAdd)
    YesNo(R.string.family_alerts, state.alerts, onAlerts)
    Paragraph(stringResource(R.string.family_me, state.me))
    Leave(enabled = !busy, onLeave)
}

@Composable
fun NoFamily(state: FamilyState) {
    Paragraph(
        stringResource(
            when {
                state.removed && state.follows -> R.string.follow_removed
                state.removed -> R.string.family_removed
                state.follows -> R.string.follow_none
                else -> R.string.family_none
            },
        ),
    )
    Paragraph(stringResource(R.string.family_how_to_join))
}

/** Screen with a title, whose content scrolls. */
@Composable
fun Page(title: Int, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ScreenTitle(title, onBack)
            content()
        }
    }
}

@Composable
fun Paragraph(text: String) = Text(text, fontSize = 20.sp, lineHeight = 28.sp)

@Composable
fun Failure() = Surface(
    shape = RoundedCornerShape(14.dp),
    color = Color.White,
    contentColor = Palette.Ink,
    border = BorderStroke(3.dp, Palette.Ink),
) {
    Text(
        stringResource(R.string.family_failure),
        Modifier.fillMaxWidth().padding(14.dp).semantics { liveRegion = LiveRegionMode.Assertive },
        fontSize = 20.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
fun YesNo(label: Int, on: Boolean, onChange: (Boolean) -> Unit) {
    val description = stringResource(label)
    Panel {
        Text(description, Modifier.padding(6.dp).clearAndSetSemantics {}, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
        Choice(
            stringResource(if (on) R.string.slot_on else R.string.slot_off),
            selected = on,
            20.sp,
            Modifier.fillMaxWidth().semantics {
                contentDescription = description
                role = Role.Switch
                toggleableState = ToggleableState(on)
            },
        ) { onChange(!on) }
    }
}

/** Without [onRemove], the card only shows. */
@Composable
fun RelativeCard(relative: Relative, state: FamilyState, enabled: Boolean = true, onRemove: (() -> Unit)? = null) {
    val name = relative.name ?: stringResource(R.string.phone_new)
    Surface(shape = RoundedCornerShape(20.dp), color = Palette.Mist, contentColor = Palette.Ink) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val doses = relative.dosesToday(state.now)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                BigText(name, 30.sp)
                Summary(relative, doses, state)
            }
            if (doses.isNotEmpty()) Doses(doses)
            News(relative, state)
            if (onRemove != null) RemovePhone(relative, name, enabled, onRemove)
        }
    }
}

@Composable
private fun RemovePhone(relative: Relative, name: String, enabled: Boolean, onRemove: () -> Unit) {
    var removing by rememberSaveable(relative.id) { mutableStateOf(false) }
    if (removing) {
        Confirmation(
            stringResource(R.string.phone_remove_question, name),
            R.string.phone_remove_yes,
            onYes = {
                removing = false
                onRemove()
            },
            onNo = { removing = false },
        )
    } else {
        val description = stringResource(R.string.phone_remove_this, name)
        Choice(
            stringResource(R.string.phone_remove),
            selected = false,
            18.sp,
            Modifier.semantics { contentDescription = description },
            padding = 18.dp,
            enabled = enabled,
        ) { removing = true }
    }
}

@Composable
private fun Summary(relative: Relative, doses: List<RelativeDose>, state: FamilyState) {
    val missed = doses.filter { it.status == RelativeDoseStatus.MISSED }
    val (text, background, content) = when {
        missed.size == 1 -> Triple(stringResource(R.string.missed_at, missed.single().at.toLocalTime().asHour()), Palette.Yellow, Palette.Ink)
        missed.isNotEmpty() -> Triple(pluralStringResource(R.plurals.day_missed, missed.size, missed.size), Palette.Yellow, Palette.Ink)
        relative.isSilent(state.now) -> Triple(stringResource(R.string.no_news), Color.White, Palette.Ink)
        doses.isEmpty() -> return
        else -> Triple(
            stringResource(R.string.taken_out_of, doses.count { it.status == RelativeDoseStatus.TAKEN }, doses.size),
            Palette.Blue,
            Color.White,
        )
    }
    Surface(shape = RoundedCornerShape(12.dp), color = background, contentColor = content) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Silence first, since everything else shown may be out of date; otherwise, the next dose. */
@Composable
private fun News(relative: Relative, state: FamilyState) {
    val shared = relative.shared
    if (shared == null) {
        Paragraph(stringResource(R.string.phone_waiting))
        return
    }
    val here = state.now.atZone(shared.place.zone)
    val next = relative.next(state.now)?.at?.atZone(here.zone)
    Paragraph(
        when {
            relative.isSilent(state.now) -> {
                val last = shared.sentAt.atZone(here.zone)
                stringResource(R.string.last_news, last.toLocalDate().asDay(), last.toLocalTime().asTime())
            }

            shared.follows -> stringResource(R.string.relative_follows)
            next != null -> stringResource(R.string.next_dose, next.asNext(LocalResources.current, here))
            else -> stringResource(R.string.no_reminder)
        },
    )
    Text(here.asClock(shared.place.country), fontSize = 18.sp, lineHeight = 24.sp)
}

@Composable
private fun Doses(doses: List<RelativeDose>) {
    // "13h15" needs twice the room of "13h".
    val perRow = if (isCramped(300) || doses.any { it.at.minute != 0 }) 3 else 6
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        doses.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { DoseCell(it, Modifier.weight(1f)) }
                repeat(perRow - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** Same colours and signs as in the history. */
private fun RelativeDoseStatus.asDose(): Pair<DoseStatus, Int> = when (this) {
    RelativeDoseStatus.TAKEN -> DoseStatus.TAKEN to R.string.status_taken
    RelativeDoseStatus.MISSED -> DoseStatus.MISSED to R.string.status_missed
    RelativeDoseStatus.DUE -> DoseStatus.LATER to R.string.status_due
    RelativeDoseStatus.LATER -> DoseStatus.LATER to R.string.status_later
    RelativeDoseStatus.NO_NEWS -> DoseStatus.UNKNOWN to R.string.no_news
}

@Composable
private fun DoseCell(dose: RelativeDose, modifier: Modifier) {
    val (status, word) = dose.status.asDose()
    val (background, content) = status.look()
    val hour = dose.at.toLocalTime().asHour()
    val description = "$hour, ${stringResource(word)}"
    Surface(
        modifier.clearAndSetSemantics { contentDescription = description },
        RoundedCornerShape(10.dp),
        background,
        content,
        border = if (dose.status == RelativeDoseStatus.NO_NEWS) BorderStroke(2.dp, Palette.Ink) else null,
    ) {
        Column(
            Modifier.heightIn(min = 60.dp).padding(vertical = 6.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BigText(hour, 19.sp.atMost(1.3f))
            when (dose.status) {
                RelativeDoseStatus.TAKEN, RelativeDoseStatus.MISSED -> Mark(status)
                RelativeDoseStatus.NO_NEWS -> BigText("?", 18.sp.atMost(1.3f))
                else -> Unit
            }
        }
    }
}

@Composable
fun FamilyLegend() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(DoseStatus.TAKEN to R.string.status_taken, DoseStatus.MISSED to R.string.legend_missed).forEach { (status, word) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Mark(status)
                Text(stringResource(word), fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Leave(enabled: Boolean, onLeave: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) {
        Confirmation(
            stringResource(R.string.family_leave_question),
            R.string.family_leave_yes,
            onYes = {
                asking = false
                onLeave()
            },
            onNo = { asking = false },
        )
    } else {
        SecondaryButton(R.string.family_leave, Palette.Blue) { if (enabled) asking = true }
    }
}
