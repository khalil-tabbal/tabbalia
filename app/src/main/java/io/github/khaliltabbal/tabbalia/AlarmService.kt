package io.github.khaliltabbal.tabbalia

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import java.time.LocalDateTime

/**
 * Fait sonner et vibrer le téléphone jusqu'à une réponse, ou pendant trois minutes. La notification
 * reste ensuite affichée, et [Reminders] fait sonner de nouveau dix minutes après.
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
        // Relancé par Android après un arrêt forcé : retrouver la prise en cours.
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
        val session = getSystemService(AudioManager::class.java).generateAudioSessionId()
        // Le son vient de l'application : la sonnerie du téléphone peut être illisible avant déverrouillage.
        player = MediaPlayer.create(this, R.raw.chime, ALARM, session)?.apply {
            isLooping = true
            setVolume(MIN_VOLUME, MIN_VOLUME)
            start()
        }
        handler.post(louder)
    }

    @Suppress("DEPRECATION") // L'équivalent récent n'existe pas sur Android 8 à 12.
    private fun vibrate() {
        val pattern = VibrationEffect.createWaveform(longArrayOf(0, 600, 900), 0)
        getSystemService(Vibrator::class.java).vibrate(pattern, ALARM)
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

        private val ALARM: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        fun ring(context: Context, dose: LocalDateTime) {
            context.startForegroundService(
                Intent(context, AlarmService::class.java).putExtra(ReminderReceiver.DOSE, dose.toString()),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AlarmService::class.java))
            context.getSystemService(NotificationManager::class.java).cancel(AlarmNotification.ID)
        }

        /** Retire l'alarme d'une prise devenue oubliée. */
        fun stopIfDone(context: Context) {
            if (context.reminders.home().headline !is Headline.TakeNow) stop(context)
        }
    }
}
