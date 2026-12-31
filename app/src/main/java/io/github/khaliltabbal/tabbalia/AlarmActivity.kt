package io.github.khaliltabbal.tabbalia

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect

/** L'alarme en grand, par-dessus l'écran verrouillé. */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        enableEdgeToEdge()
        setContent {
            TabbaliaTheme {
                val state = rememberHomeState(reminders)
                AlarmScreen(
                    state,
                    onTake = {
                        reminders.take(it)
                        AlarmService.stop(this)
                    },
                    onSnooze = {
                        reminders.snooze(it)
                        AlarmService.stop(this)
                        finish()
                    },
                    onUndo = reminders::undo,
                    onClose = ::finish,
                )
                // La prise vient d'être notée oubliée : il n'y a plus rien à demander.
                if (state.headline is Headline.Waiting) LaunchedEffect(Unit) { finish() }
            }
        }
    }

    @Suppress("DEPRECATION") // Seul moyen avant Android 8.1.
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
