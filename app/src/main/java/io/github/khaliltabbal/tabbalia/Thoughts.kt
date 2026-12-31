package io.github.khaliltabbal.tabbalia

import android.content.Context
import java.time.LocalDateTime
import kotlin.random.Random

/** One thought per dose. None comes back before all have been shown. */
class Thoughts(private val context: Context, private val store: DoseStore, private val random: Random = Random) {
    /** The same one on the alarm and after confirming. */
    fun of(dose: LocalDateTime): String {
        store.setting(CURRENT)?.takeIf { store.setting(DOSE) == dose.toString() }?.let { return it }

        val all = context.resources.getStringArray(R.array.thoughts).toList() + own()
        val last = store.setting(CURRENT)
        val seen = lines(SEEN)
        val unseen = all - seen.toSet()
        // New round: only the last one shown is left out, so it does not appear twice in a row.
        val picked = unseen.ifEmpty { all.filter { it != last } }.random(random)
        val nowSeen = if (unseen.isEmpty()) listOf(picked) else seen + picked
        store.saveSettings(CURRENT to picked, DOSE to dose.toString(), SEEN to nowSeen.joinToString("\n"))
        return picked
    }

    /** Sentences added by the person or their relatives, latest first. */
    fun own(): List<String> = lines(OWN)

    fun add(text: String) {
        val line = text.split(Regex("\\s+")).joinToString(" ").trim()
        if (line.isNotEmpty()) saveOwn((listOf(line) + own()).distinct())
    }

    fun remove(text: String) = saveOwn(own() - text)

    private fun saveOwn(all: List<String>) = store.saveSettings(OWN to all.joinToString("\n"))

    private fun lines(name: String) = store.setting(name)?.lines()?.filter { it.isNotEmpty() }.orEmpty()

    companion object {
        /** Any longer, and the sentence would not fit next to the confirm button. */
        const val MAX_LENGTH = 90

        private const val CURRENT = "thought"
        private const val DOSE = "thought_dose"
        private const val SEEN = "thoughts_seen"
        private const val OWN = "thoughts_own"
    }
}
