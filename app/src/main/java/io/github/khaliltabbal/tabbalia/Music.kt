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

/** Sons fournis avec l'application. Les noms sont enregistrés : ne pas les renommer. */
enum class Tune(val title: Int, val by: Int, val sound: Int) {
    WINTER(R.string.tune_winter, R.string.vivaldi, R.raw.tune_winter),
    GYMNOPEDIE(R.string.tune_gymnopedie, R.string.satie, R.raw.tune_gymnopedie),
    CHIME(R.string.tune_chime, R.string.no_music, R.raw.chime),
}

/** Ce que l'alarme joue. */
sealed interface Sound {
    data class Included(val tune: Tune) : Sound

    /** Fichier choisi dans le téléphone. */
    data class Own(val name: String) : Sound
}

/**
 * Musique de l'alarme. Un fichier choisi est copié dans l'application : l'alarme sonne même s'il est
 * effacé ensuite, et même avant le premier déverrouillage du téléphone.
 */
class Music(private val context: Context, private val store: DoseStore) {
    private val copy = File(context.createDeviceProtectedStorageContext().filesDir, "alarme")

    fun chosen(): Sound {
        val saved = store.setting(TUNE)
        val own = store.setting(OWN_NAME)
        if (saved == OWN && own != null && copy.exists()) return Sound.Own(own)
        return Sound.Included(Tune.entries.find { it.name == saved } ?: if (saved == OWN) Tune.CHIME else Tune.WINTER)
    }

    fun choose(tune: Tune) = store.saveSettings(TUNE to tune.name)

    /** Rend faux, sans rien changer, si le fichier est trop gros ou n'est pas un son lisible. */
    fun choose(file: Uri): Boolean {
        val incoming = File(copy.path + ".nouveau")
        try {
            val complete = context.contentResolver.openInputStream(file)?.use { input ->
                incoming.outputStream().use { output -> input.copyAtMost(output) }
            }
            if (complete != true || !isPlayable(incoming)) return false
            if (!incoming.renameTo(copy)) return false
        } catch (_: IOException) {
            return false
        } catch (_: SecurityException) {
            return false
        } finally {
            incoming.delete()
        }
        store.saveSettings(TUNE to OWN, OWN_NAME to nameOf(file))
        return true
    }

    /**
     * Lecteur prêt à démarrer, en boucle, au volume des alarmes. Un fichier illisible laisse la place à la
     * sonnerie simple : un rappel ne doit jamais rester muet.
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
            // MediaPlayer signale un fichier abîmé par des erreurs de types variés selon les téléphones.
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

        /** Rend faux si le fichier dépasse la taille permise. */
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
