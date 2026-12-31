package io.github.khaliltabbal.tabbalia

import android.content.Context
import java.time.LocalDateTime
import kotlin.random.Random

/** Une pensée par prise. Aucune ne revient avant que toutes soient passées. */
class Thoughts(private val context: Context, private val store: DoseStore, private val random: Random = Random) {
    /** La même sur l'alarme et après la confirmation. */
    fun of(dose: LocalDateTime): String {
        store.setting(CURRENT)?.takeIf { store.setting(DOSE) == dose.toString() }?.let { return it }

        val all = context.resources.getStringArray(R.array.thoughts).toList() + own()
        val last = store.setting(CURRENT)
        val seen = lines(SEEN)
        val unseen = all - seen.toSet()
        // Nouveau tour : seule la dernière affichée est écartée, pour ne pas la voir deux fois de suite.
        val picked = unseen.ifEmpty { all.filter { it != last } }.random(random)
        val nowSeen = if (unseen.isEmpty()) listOf(picked) else seen + picked
        store.saveSettings(CURRENT to picked, DOSE to dose.toString(), SEEN to nowSeen.joinToString("\n"))
        return picked
    }

    /** Phrases ajoutées par la personne ou ses proches, la plus récente en premier. */
    fun own(): List<String> = lines(OWN)

    fun add(text: String) {
        val line = text.split(Regex("\\s+")).joinToString(" ").trim()
        if (line.isNotEmpty()) saveOwn((listOf(line) + own()).distinct())
    }

    fun remove(text: String) = saveOwn(own() - text)

    private fun saveOwn(all: List<String>) = store.saveSettings(OWN to all.joinToString("\n"))

    private fun lines(name: String) = store.setting(name)?.lines()?.filter { it.isNotEmpty() }.orEmpty()

    companion object {
        /** Au-delà, la phrase ne tiendrait plus à côté du bouton de confirmation. */
        const val MAX_LENGTH = 90

        private const val CURRENT = "thought"
        private const val DOSE = "thought_dose"
        private const val SEEN = "thoughts_seen"
        private const val OWN = "thoughts_own"
    }
}
