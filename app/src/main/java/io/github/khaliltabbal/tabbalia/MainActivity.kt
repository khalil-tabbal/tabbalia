package io.github.khaliltabbal.tabbalia

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.time.LocalDate

private enum class Page { HOME, HISTORY, SETTINGS }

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
                BackHandler(page != Page.HOME) { page = Page.HOME }
                if (page == Page.SETTINGS) {
                    var schedule by remember { mutableStateOf(reminders.weeklySchedule()) }
                    SettingsScreen(
                        schedule,
                        today = remember { LocalDate.now().dayOfWeek },
                        onChange = {
                            schedule = it
                            reminders.saveSchedule(it)
                            AlarmService.stopIfDone(this)
                        },
                        onBack = { page = Page.HOME },
                    )
                    return@TabbaliaTheme
                }
                val state = rememberHomeState(reminders)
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

    override fun onResume() {
        super.onResume()
        // Une autorisation a pu changer dans les réglages du téléphone.
        reminders.schedule()
    }
}
