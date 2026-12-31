package io.github.khaliltabbal.tabbalia

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val store by lazy { DoseStore(this) }
    private var state by mutableStateOf<HomeState?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TabbaliaTheme {
                state?.let { home ->
                    HomeScreen(
                        home,
                        onTake = { store.take(it, Instant.now()); refresh() },
                        onUndo = { store.undo(it); refresh() },
                    )
                }
            }
            LaunchedEffect(Unit) {
                // L'heure affichée suit l'horloge, et l'écran se met à jour en revenant dans l'application.
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        refresh()
                        delay(MINUTE - System.currentTimeMillis() % MINUTE)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        store.close()
        super.onDestroy()
    }

    private fun refresh() {
        val now = ZonedDateTime.now()
        val today = now.toLocalDate()
        val book = DoseBook(WeeklySchedule.DEFAULT, store.taken(today.minusDays(1), today), store.trackedSince())
        state = HomeState(now, book.headline(now), book.dosesOn(today, now))
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
