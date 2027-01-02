package io.github.khaliltabbal.tabbalia

import android.Manifest
import android.content.Intent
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
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Page { HOME, HISTORY, SETTINGS, COUNTRY, THOUGHTS, MUSIC, ALARM_LOG, FAMILY, ADD_PHONE, JOIN, USE }

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private var page by mutableStateOf(Page.HOME)
    private var invitation by mutableStateOf<InviteLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        reminders.schedule()
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android only asks once or twice; after that, the home screen leads to the setting.
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (savedInstanceState == null) {
            open(intent)
        } else {
            page = Page.entries[savedInstanceState.getInt(PAGE)]
            invitation = savedInstanceState.getString(INVITATION)?.let(InviteLink::parse)
        }
        setContent { TabbaliaTheme { CurrentPage() } }
    }

    /** From an invitation or a missed dose notification. */
    private fun open(intent: Intent) {
        val received = intent.dataString?.let(InviteLink::parse)
        when {
            received != null -> {
                invitation = received
                page = Page.JOIN
            }
            intent.action == SHOW_FAMILY -> page = Page.FAMILY
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(PAGE, page.ordinal)
        outState.putString(INVITATION, invitation?.toString())
    }

    private fun goBack() {
        page = when (page) {
            Page.HISTORY, Page.SETTINGS, Page.JOIN -> Page.HOME
            Page.ADD_PHONE -> Page.FAMILY
            Page.FAMILY -> if (reminders.use() == Use.FOLLOW) Page.HOME else Page.SETTINGS
            else -> Page.SETTINGS
        }
    }

    @Composable
    private fun CurrentPage() {
        BackHandler(page != Page.HOME, ::goBack)
        val state = rememberHomeState(reminders)
        val link = invitation
        val use = remember(state) { reminders.use() }
        when {
            use == null || page == Page.USE -> UseScreen(
                use,
                onPick = {
                    reminders.chooseUse(it)
                    AlarmService.stopIfDone(this)
                    if (page == Page.USE) page = Page.HOME
                },
                onBack = ::goBack,
            )
            page == Page.JOIN && link != null && use == Use.FOLLOW -> {
                JoinPage(reminders.family, link, onJoined = { page = Page.HOME }, onBack = ::goBack)
            }
            use == Use.FOLLOW && page != Page.FAMILY && page != Page.ADD_PHONE -> FollowPages()
            use == Use.MEDICINE && state.chosen == null || page == Page.COUNTRY -> {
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
            }
            page == Page.SETTINGS -> {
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
                    onFamily = { page = Page.FAMILY },
                    onUse = { page = Page.USE },
                    onBack = { page = Page.HOME },
                )
            }
            page == Page.FAMILY -> FamilyPage(reminders.family, onAdd = { page = Page.ADD_PHONE }, onBack = ::goBack)
            page == Page.ADD_PHONE -> AddPhonePage(reminders.family, onDone = { page = Page.FAMILY })
            page == Page.JOIN && link != null -> JoinPage(reminders.family, link, onJoined = { page = Page.FAMILY }, onBack = ::goBack)
            page == Page.ALARM_LOG -> {
                AlarmLogScreen(remember(state) { reminders.alarmLog() }, onBack = { page = Page.SETTINGS })
            }
            page == Page.MUSIC -> {
                MusicPage(reminders.music, onBack = { page = Page.SETTINGS })
            }
            page == Page.THOUGHTS -> {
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
            }
            page == Page.HISTORY -> {
                HistoryScreen(
                    state.now,
                    start = remember(state) { reminders.historyStart() },
                    days = reminders::history,
                    onBack = { page = Page.HOME },
                )
            }
            else -> HomeScreen(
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

    @Composable
    private fun FollowPages() {
        val state = rememberHomeState(reminders)
        if (page == Page.SETTINGS) {
            FollowSettingsScreen(
                version = remember { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() },
                onUse = { page = Page.USE },
                onFamily = { page = Page.FAMILY },
                onBack = ::goBack,
            )
        } else {
            FollowPage(
                reminders.family,
                state.now,
                state.country,
                problem = remember(state) { Problem.first(this, Use.FOLLOW) },
                onFix = { startActivity(it.fix(this)) },
                onFamily = { page = Page.FAMILY },
                onSettings = { page = Page.SETTINGS },
            )
        }
    }

    private fun choosePlace(place: Place) {
        reminders.choosePlace(place)
        AlarmService.stopIfDone(this)
        TravelNotification.cancel(this)
    }

    override fun onResume() {
        super.onResume()
        // A permission may have changed in the phone settings.
        reminders.schedule()
        reminders.family.wake()
    }

    companion object {
        const val SHOW_FAMILY = "io.github.khaliltabbal.tabbalia.SHOW_FAMILY"
        private const val PAGE = "page"
        private const val INVITATION = "invitation"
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
    // No music left playing once the app is closed.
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
