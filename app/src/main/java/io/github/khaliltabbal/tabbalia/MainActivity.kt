package io.github.khaliltabbal.tabbalia

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember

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
                val state = rememberHomeState(reminders)
                HomeScreen(
                    state,
                    problem = remember(state) { Problem.first(this) },
                    onFix = { startActivity(it.fix(this)) },
                    onTake = {
                        reminders.take(it)
                        AlarmService.stop(this)
                    },
                    onUndo = reminders::undo,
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
