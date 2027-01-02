package io.github.khaliltabbal.tabbalia

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.lifecycleScope
import java.io.IOException
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REFRESH_MS = 20_000L
private const val WAITING_MS = 4_000L

/** Actions that wait for the server: one at a time, away from the main thread. */
private class ServerCalls(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var failure by mutableStateOf<IOException?>(null)
        private set

    fun <T> run(call: () -> T, then: (T) -> Unit = {}) {
        if (busy) return
        busy = true
        failure = null
        scope.launch {
            try {
                then(withContext(Dispatchers.IO) { call() })
            } catch (e: IOException) {
                failure = e
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun rememberServerCalls(): ServerCalls {
    val scope = rememberCoroutineScope()
    return remember { ServerCalls(scope) }
}

/** Family as last known, refreshed from the server every [everyMs] while on screen. */
@Composable
private fun rememberFamilyState(family: Family, everyMs: Long): FamilyState {
    var state by remember { mutableStateOf(family.state()) }
    LifecycleStartEffect(family) {
        val refresh = lifecycleScope.launch {
            launch { family.changes.collect { state = family.state() } }
            while (true) {
                withContext(Dispatchers.IO) { family.sync() }
                // Time passes too: a silent phone must not look up to date.
                state = family.state()
                delay(everyMs)
            }
        }
        onStopOrDispose { refresh.cancel() }
    }
    return state
}

@Composable
fun FamilyPage(family: Family, onAdd: () -> Unit, onBack: () -> Unit) {
    val calls = rememberServerCalls()
    FamilyScreen(
        rememberFamilyState(family, REFRESH_MS),
        calls.busy,
        failed = calls.failure != null,
        onAlerts = family::setAlerts,
        onAdd = onAdd,
        onRemove = { calls.run({ family.remove(it.id) }) },
        onLeave = { calls.run({ family.leave() }) },
        onBack = onBack,
    )
}

@Composable
fun FollowPage(
    family: Family,
    now: ZonedDateTime,
    country: String?,
    problem: Problem?,
    onFix: (Problem) -> Unit,
    onFamily: () -> Unit,
    onSettings: () -> Unit,
) = FollowScreen(rememberFamilyState(family, REFRESH_MS), now, country, problem, onFix, family::setAlerts, onFamily, onSettings)

@Composable
fun AddPhonePage(family: Family, onDone: () -> Unit) {
    val calls = rememberServerCalls()
    val context = LocalContext.current
    val resources = LocalResources.current
    var code by remember { mutableStateOf<InviteLink?>(null) }
    val state = rememberFamilyState(family, WAITING_MS)
    // The phone that scans the code appears in the family: no need to wait here any longer.
    val before = remember(code) { family.state().relatives.map { it.id }.toSet() }
    val arrived = code != null && state.relatives.any { it.id !in before && it.name != null }
    LaunchedEffect(arrived) { if (arrived) onDone() }
    AddPhoneScreen(
        code,
        calls.busy,
        failed = calls.failure != null,
        onCode = { name, alerts -> calls.run({ family.invite(name, alerts, CODE_LIFETIME) }) { code = it } },
        onLink = { name, alerts ->
            calls.run({ family.invite(name, alerts, LINK_LIFETIME) }) {
                val message = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, resources.getString(R.string.link_message, it.toString()))
                context.startActivity(Intent.createChooser(message, null))
            }
        },
        onBack = onDone,
    )
}

@Composable
fun JoinPage(family: Family, link: InviteLink, onJoined: () -> Unit, onBack: () -> Unit) {
    val calls = rememberServerCalls()
    val state = remember { family.state() }
    JoinScreen(
        link,
        alreadyIn = state.me != null,
        state.follows,
        calls.busy,
        failed = calls.failure != null,
        refused = calls.failure is RefusedException,
        onJoin = { name -> calls.run({ family.join(link, name) }) { onJoined() } },
        onBack = onBack,
    )
}
