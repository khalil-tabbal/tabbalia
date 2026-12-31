package io.github.khaliltabbal.tabbalia

import android.icu.text.TimeZoneNames
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.text.Collator
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** L'endroit dont les rappels suivent l'heure. */
data class Place(val id: String) {
    /** « Maroc », ou null si le fuseau n'est celui d'aucun pays, comme GMT. */
    val country: String? = region(id)?.let(::countryName)

    val zone: ZoneId = ZoneId.of(id).let { if (id in MOROCCO && it.isOutdated()) GMT else it }

    /** « Montréal », utile seulement dans les pays qui ont plusieurs heures. */
    val city: String
        get() = TimeZoneNames.getInstance(ULocale.FRENCH).getExemplarLocationName(id)
            ?: id.substringAfterLast('/').replace('_', ' ')

    companion object {
        val MOROCCO_PLACE = Place("Africa/Casablanca")
        val FRANCE = Place("Europe/Paris")

        /** Codes des pays, dans l'ordre alphabétique de leurs noms français. */
        fun countries(): List<Pair<String, String>> = Locale.getISOCountries()
            .filter { inCountry(it).isNotEmpty() }
            .map { it to countryName(it) }
            .sortedWith(compareBy(Collator.getInstance(Locale.FRENCH)) { it.second })

        /** Un seul endroit par heure différente : toute la France métropolitaine partage la même. */
        fun inCountry(region: String): List<Place> =
            TimeZone.getAvailableIDs(region)
                // Sans les anciens noms d'un même endroit, comme « Canada/Eastern » pour Toronto.
                .filter { TimeZone.getCanonicalID(it) == it }
                .filter { runCatching { ZoneId.of(it) }.isSuccess }
                .map(::Place)
                .distinctBy { it.zone.rules }
                .sortedBy { it.city }
    }
}

// Le Maroc est revenu à GMT toute l'année le 20 septembre 2026 (tzdata 2026c). Un téléphone qui
// n'a pas reçu cette règle ajoute encore une heure. Une règle plus récente que la nôtre est suivie.
private val MOROCCO = setOf("Africa/Casablanca", "Africa/El_Aaiun")
private val BACK_TO_GMT = Instant.parse("2026-12-01T00:00:00Z")
private val GMT = ZoneId.of("GMT")

private fun ZoneId.isOutdated() = rules.getOffset(BACK_TO_GMT).totalSeconds != 0

/** « 001 » désigne le monde entier : c'est la réponse pour GMT ou UTC. */
private fun region(id: String) = runCatching { TimeZone.getRegion(id) }.getOrNull()?.takeIf { it.length == 2 }

private fun countryName(region: String): String =
    Locale.Builder().setRegion(region).build().getDisplayCountry(Locale.FRENCH)
