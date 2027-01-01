package io.github.khaliltabbal.tabbalia

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Sounds shipped with the app. The names are saved on the phone: do not rename them. */
enum class Tune(val title: Int, val by: Int, val sound: Int) {
    WINTER(R.string.tune_winter, R.string.vivaldi, R.raw.tune_winter),
    NOCTURNE(R.string.tune_nocturne, R.string.chopin, R.raw.tune_nocturne),
    GYMNOPEDIE(R.string.tune_gymnopedie, R.string.satie, R.raw.tune_gymnopedie),
    CHIME(R.string.tune_chime, R.string.no_music, R.raw.chime),
}

/** What the alarm plays. */
sealed interface Sound {
    data class Included(val tune: Tune) : Sound

    /** File picked from the phone. */
    data class Own(val name: String) : Sound
}

/**
 * Alarm music. A picked file is copied into the app: the alarm rings even if the file is deleted
 * later, and even before the phone is first unlocked.
 */
class Music(private val context: Context, private val store: DoseStore) {
    private val copy = File(context.createDeviceProtectedStorageContext().filesDir, "alarm-sound")

    fun chosen(): Sound {
        val saved = store.setting(TUNE)
        val own = store.setting(OWN_NAME)
        if (saved == OWN && own != null && copy.exists()) return Sound.Own(own)
        return Sound.Included(Tune.entries.find { it.name == saved } ?: if (saved == OWN) Tune.CHIME else Tune.WINTER)
    }

    fun choose(tune: Tune) = store.saveSettings(TUNE to tune.name)

    /** Returns false, changing nothing, when the file is too big or is not a playable sound. */
    fun choose(file: Uri): Boolean {
        val incoming = File(copy.path + ".new")
        val copied = try {
            val complete = context.contentResolver.openInputStream(file)?.use { input ->
                incoming.outputStream().use { output -> input.copyAtMost(output) }
            }
            complete == true && isPlayable(incoming) && incoming.renameTo(copy)
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } finally {
            incoming.delete()
        }
        if (copied) store.saveSettings(TUNE to OWN, OWN_NAME to nameOf(file))
        return copied
    }

    /**
     * Player ready to start, looping, at alarm volume. An unreadable file gives way to the simple
     * chime: a reminder must never stay silent.
     */
    fun player(sound: Sound = chosen()): MediaPlayer? = when (sound) {
        is Sound.Own -> open { setDataSource(copy.path) } ?: included(Tune.CHIME)
        is Sound.Included -> included(sound.tune) ?: included(Tune.CHIME)
    }

    private fun included(tune: Tune): MediaPlayer? = open {
        context.resources.openRawResourceFd(tune.sound).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
    }

    private fun open(source: MediaPlayer.() -> Unit): MediaPlayer? {
        val player = MediaPlayer()
        return try {
            player.apply {
                setAudioAttributes(ALARM)
                source()
                isLooping = true
                prepare()
            }
        } catch (_: Exception) {
            // MediaPlayer reports a damaged file with different error types depending on the phone.
            player.release()
            null
        }
    }

    private fun isPlayable(file: File) = open { setDataSource(file.path) }?.run {
        val hasSound = duration > 0
        release()
        hasSound
    } == true

    private fun nameOf(file: Uri): String =
        context.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?.substringBeforeLast('.')
            ?: context.getString(R.string.own_music)

    companion object {
        private const val TUNE = "tune"
        private const val OWN = "OWN"
        private const val OWN_NAME = "tune_name"
        private const val MAX_BYTES = 50_000_000L

        val ALARM: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        /** Returns false when the file exceeds the allowed size. */
        private fun InputStream.copyAtMost(output: OutputStream): Boolean {
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = read(buffer)
                if (read < 0) return true
                total += read
                if (total > MAX_BYTES) return false
                output.write(buffer, 0, read)
            }
        }
    }
}
