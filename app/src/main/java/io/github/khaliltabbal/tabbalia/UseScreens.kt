package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZonedDateTime

/** What this phone is for. */
enum class Use(val label: Int, val explained: Int) {
    MEDICINE(R.string.use_medicine, R.string.use_medicine_explained),

    /** Follows relatives: no dose, no alarm. */
    FOLLOW(R.string.use_follow, R.string.use_follow_explained),
}

/** [chosen] is null on first launch: nothing is preselected, and there is no way back without an answer. */
@Composable
fun UseScreen(chosen: Use?, onPick: (Use) -> Unit, onBack: () -> Unit) = Screen {
    var stopping by rememberSaveable { mutableStateOf(false) }
    if (chosen != null) ScreenTitle(R.string.use_title, onBack)
    BigText(stringResource(R.string.use_question), 28.sp, Modifier.semantics { heading() })
    Use.entries.forEach { use ->
        if (use == Use.FOLLOW && stopping) {
            Confirmation(
                stringResource(R.string.use_follow_question),
                R.string.use_follow_yes,
                onYes = { onPick(use) },
                onNo = { stopping = false },
            )
        } else {
            Choice(
                stringResource(use.label),
                selected = use == chosen,
                26.sp,
                Modifier.fillMaxWidth().heightIn(min = 96.dp).semantics { selected = use == chosen },
                padding = 16.dp,
            ) {
                // A slip of the finger must not silence someone's reminders.
                if (chosen == Use.MEDICINE && use == Use.FOLLOW) stopping = true else onPick(use)
            }
            Paragraph(stringResource(use.explained))
        }
    }
}

/** Home screen of a phone that follows relatives: their doses, and nothing to take. */
@Composable
fun FollowScreen(
    state: FamilyState,
    now: ZonedDateTime,
    country: String?,
    problem: Problem?,
    onFix: (Problem) -> Unit,
    onAlerts: (Boolean) -> Unit,
    onFamily: () -> Unit,
    onSettings: () -> Unit,
) = Screen {
    Column {
        BigText(now.toLocalDate().asDay(), 28.sp, Modifier.semantics { heading() })
        Text(now.asClock(country), fontSize = 18.sp, lineHeight = 24.sp)
    }
    if (problem != null) ProblemCard(problem) { onFix(problem) }
    if (state.me == null) {
        NoFamily(state)
    } else {
        // Another phone that only follows has nothing to show here.
        val followed = state.relatives.filter { it.shared?.follows != true }
        if (followed.isEmpty()) Paragraph(stringResource(R.string.family_alone))
        followed.forEach { RelativeCard(it, state) }
        if (followed.any { it.dosesToday(state.now).isNotEmpty() }) FamilyLegend()
        YesNo(R.string.family_alerts, state.alerts, onAlerts)
    }
    Navigation(R.string.family, onFamily, onSettings)
}

/** Settings of a phone that follows relatives: nothing about alarms. */
@Composable
fun FollowSettingsScreen(version: String, onUse: () -> Unit, onFamily: () -> Unit, onBack: () -> Unit) = Page(R.string.settings, onBack) {
    SecondaryButton(R.string.family, Palette.Blue, onClick = onFamily)
    SecondaryButton(R.string.use_title, Palette.Blue, onClick = onUse)
    About(version)
}

@Composable
private fun Screen(content: @Composable ColumnScope.() -> Unit) = Surface(Modifier.fillMaxSize()) {
    Column(
        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        content = content,
    )
}
