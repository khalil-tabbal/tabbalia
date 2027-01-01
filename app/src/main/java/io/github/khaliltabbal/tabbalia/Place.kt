package io.github.khaliltabbal.tabbalia

import android.icu.text.TimeZoneNames
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.text.Collator
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** The place whose time the reminders follow. */
data class Place(val id: String) {
    /** "Maroc", or null when the zone belongs to no country, like GMT. */
    val country: String? = region(id)?.let(::countryName)

    val zone: ZoneId = ZoneId.of(id).let { if (id in MOROCCO && it.isOutdated()) GMT else it }

    /** "Montréal": only useful in countries with several time zones. */
    val city: String
        get() = TimeZoneNames.getInstance(ULocale.FRENCH).getExemplarLocationName(id)
            ?: id.substringAfterLast('/').replace('_', ' ')

    companion object {
        val MOROCCO_PLACE = Place("Africa/Casablanca")
        val FRANCE = Place("Europe/Paris")

        /** Country codes, in alphabetical order of their French names. */
        fun countries(): List<Pair<String, String>> = Locale.getISOCountries()
            .filter { inCountry(it).isNotEmpty() }
            .map { it to countryName(it) }
            .sortedWith(compareBy(Collator.getInstance(Locale.FRENCH)) { it.second })

        /** One place per distinct time: all of mainland France shares the same one. */
        fun inCountry(region: String): List<Place> =
            TimeZone.getAvailableIDs(region)
                // Without old names for the same place, like "Canada/Eastern" for Toronto.
                .filter { TimeZone.getCanonicalID(it) == it }
                .filter { runCatching { ZoneId.of(it) }.isSuccess }
                .map(::Place)
                .distinctBy { it.zone.rules }
                .sortedBy { it.city }
    }
}

// Morocco went back to GMT all year on September 20, 2026 (tzdata 2026c). A phone without that
// rule still adds an hour. A rule newer than ours is followed.
private val MOROCCO = setOf("Africa/Casablanca", "Africa/El_Aaiun")
private val BACK_TO_GMT = Instant.parse("2026-12-01T00:00:00Z")
private val GMT = ZoneId.of("GMT")

private fun ZoneId.isOutdated() = rules.getOffset(BACK_TO_GMT).totalSeconds != 0

/** "001" means the whole world: the answer for GMT or UTC. */
private fun region(id: String) = runCatching { TimeZone.getRegion(id) }.getOrNull()?.takeIf { it.length == 2 }

private fun countryName(region: String): String =
    Locale.Builder().setRegion(region).build().getDisplayCountry(Locale.FRENCH)
