package io.github.khaliltabbal.tabbalia

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Page { HOME, HISTORY, SETTINGS, COUNTRY, THOUGHTS, MUSIC, ALARM_LOG }

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        reminders.schedule()
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android n'affiche la question qu'une ou deux fois ; ensuite, l'accueil guide vers le réglage.
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            TabbaliaTheme {
                var page by rememberSaveable { mutableStateOf(Page.HOME) }
                BackHandler(page != Page.HOME) { page = if (page == Page.HISTORY || page == Page.SETTINGS) Page.HOME else Page.SETTINGS }
                val state = rememberHomeState(reminders)
                if (state.chosen == null || page == Page.COUNTRY) {
                    CountryScreen(
                        state.now,
                        state.chosen,
                        phone = reminders.phonePlace(),
                        onPick = {
                            choosePlace(it)
                            if (page == Page.COUNTRY) page = Page.SETTINGS
                        },
                        onBack = { page = Page.SETTINGS },
                    )
                    return@TabbaliaTheme
                }
                if (page == Page.SETTINGS) {
                    var schedule by remember { mutableStateOf(reminders.weeklySchedule()) }
                    SettingsScreen(
                        schedule,
                        today = remember { state.now.dayOfWeek },
                        country = state.country,
                        version = remember { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() },
                        onChange = {
                            schedule = it
                            reminders.saveSchedule(it)
                            AlarmService.stopIfDone(this)
                        },
                        onCountry = { page = Page.COUNTRY },
                        onThoughts = { page = Page.THOUGHTS },
                        onMusic = { page = Page.MUSIC },
                        onAlarmLog = { page = Page.ALARM_LOG },
                        onBack = { page = Page.HOME },
                    )
                    return@TabbaliaTheme
                }
                if (page == Page.ALARM_LOG) {
                    AlarmLogScreen(remember(state) { reminders.alarmLog() }, onBack = { page = Page.SETTINGS })
                    return@TabbaliaTheme
                }
                if (page == Page.MUSIC) {
                    MusicPage(reminders.music, onBack = { page = Page.SETTINGS })
                    return@TabbaliaTheme
                }
                if (page == Page.THOUGHTS) {
                    var own by remember { mutableStateOf(reminders.thoughts.own()) }
                    ThoughtsScreen(
                        own,
                        onAdd = {
                            reminders.thoughts.add(it)
                            own = reminders.thoughts.own()
                        },
                        onRemove = {
                            reminders.thoughts.remove(it)
                            own = reminders.thoughts.own()
                        },
                        onBack = { page = Page.SETTINGS },
                    )
                    return@TabbaliaTheme
                }
                if (page == Page.HISTORY) {
                    HistoryScreen(
                        state.now,
                        start = remember(state) { reminders.historyStart() },
                        days = reminders::history,
                        onBack = { page = Page.HOME },
                    )
                    return@TabbaliaTheme
                }
                HomeScreen(
                    state,
                    problem = remember(state) { Problem.first(this) },
                    onFix = { startActivity(it.fix(this)) },
                    onMove = ::choosePlace,
                    onStay = {
                        reminders.stayHere()
                        TravelNotification.cancel(this)
                    },
                    onTake = {
                        reminders.take(it)
                        AlarmService.stop(this)
                    },
                    onUndo = reminders::undo,
                    onHistory = { page = Page.HISTORY },
                    onSettings = { page = Page.SETTINGS },
                )
            }
        }
    }

    private fun choosePlace(place: Place) {
        reminders.choosePlace(place)
        AlarmService.stopIfDone(this)
        TravelNotification.cancel(this)
    }

    override fun onResume() {
        super.onResume()
        // Une autorisation a pu changer dans les réglages du téléphone.
        reminders.schedule()
    }
}

@Composable
private fun MusicPage(music: Music, onBack: () -> Unit) {
    var chosen by remember { mutableStateOf(music.chosen()) }
    var unreadable by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf<Sound?>(null) }
    val scope = rememberCoroutineScope()
    val browse = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) {
            scope.launch {
                unreadable = !withContext(Dispatchers.IO) { music.choose(file) }
                chosen = music.chosen()
            }
        }
    }
    DisposableEffect(playing) {
        val player = playing?.let(music::player)?.apply { start() }
        onDispose { player?.release() }
    }
    // Pas de musique qui continue une fois l'application quittée.
    LifecycleStartEffect(Unit) { onStopOrDispose { playing = null } }
    MusicScreen(
        chosen,
        playing,
        unreadable,
        onPick = {
            music.choose(it)
            chosen = music.chosen()
            unreadable = false
        },
        onListen = { playing = it },
        onBrowse = {
            playing = null
            browse.launch(arrayOf("audio/*"))
        },
        onBack = onBack,
    )
}
