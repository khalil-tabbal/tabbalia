package io.github.khaliltabbal.tabbalia

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import java.time.LocalDateTime

/**
 * Rings and vibrates until someone answers, or for three minutes. The notification then stays,
 * and [Reminders] rings again ten minutes later.
 */
class AlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var startedAt = 0L

    private val louder = object : Runnable {
        override fun run() {
            val progress = (System.currentTimeMillis() - startedAt) / RAMP_MS.toFloat()
            val volume = (MIN_VOLUME + (1 - MIN_VOLUME) * progress).coerceIn(MIN_VOLUME, 1f)
            player?.setVolume(volume, volume)
            if (volume < 1f) handler.postDelayed(this, 500)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Restarted by Android after being killed: find the current dose again.
        val dose = intent?.getStringExtra(ReminderReceiver.DOSE)?.let(LocalDateTime::parse)
            ?: (reminders.home().headline as? Headline.TakeNow)?.dose?.at
        if (dose == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(AlarmNotification.ID, AlarmNotification.build(this, dose))
        silence()
        startedAt = System.currentTimeMillis()
        play()
        vibrate()
        reminders.onRinging()
        handler.postDelayed({
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }, RING_MS)
        return START_STICKY
    }

    override fun onDestroy() {
        silence()
        super.onDestroy()
    }

    private fun play() {
        start(reminders.music.player())
        handler.post(louder)
    }

    private fun start(sound: MediaPlayer?) {
        player?.release()
        player = sound?.apply {
            setVolume(MIN_VOLUME, MIN_VOLUME)
            // Playback failed midway: finish with the simple chime.
            setOnErrorListener { _, _, _ ->
                start(reminders.music.player(Sound.Included(Tune.CHIME)))
                true
            }
            start()
        }
    }

    @Suppress("DEPRECATION") // The newer equivalent does not exist on Android 8 to 12.
    private fun vibrate() {
        val pattern = VibrationEffect.createWaveform(longArrayOf(0, 600, 900), 0)
        getSystemService(Vibrator::class.java).vibrate(pattern, Music.ALARM)
    }

    private fun silence() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        getSystemService(Vibrator::class.java).cancel()
    }

    companion object {
        private const val RING_MS = 3 * 60_000L
        private const val RAMP_MS = 30_000L
        private const val MIN_VOLUME = 0.2f

        fun ring(context: Context, dose: LocalDateTime) {
            context.startForegroundService(
                Intent(context, AlarmService::class.java).putExtra(ReminderReceiver.DOSE, dose.toString()),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AlarmService::class.java))
            context.getSystemService(NotificationManager::class.java).cancel(AlarmNotification.ID)
        }

        /** Removes the alarm of a dose that is now missed. */
        fun stopIfDone(context: Context) {
            if (context.reminders.home().headline !is Headline.TakeNow) stop(context)
        }
    }
}
