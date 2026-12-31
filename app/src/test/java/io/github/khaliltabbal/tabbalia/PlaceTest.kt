package io.github.khaliltabbal.tabbalia

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaceTest {
    private fun offsetHours(place: Place, instant: String) = place.zone.rules.getOffset(Instant.parse(instant)).totalSeconds / 3600

    @Test
    fun `le Maroc est a GMT toute l'annee`() {
        listOf("2026-12-31T12:00:00Z", "2027-02-20T12:00:00Z", "2027-07-14T12:00:00Z").forEach {
            assertEquals(0, offsetHours(Place.MOROCCO_PLACE, it))
        }
        assertEquals("Maroc", Place.MOROCCO_PLACE.country)
    }

    @Test
    fun `la France garde ses heures d'ete et d'hiver`() {
        assertEquals(1, offsetHours(Place.FRANCE, "2027-01-14T12:00:00Z"))
        assertEquals(2, offsetHours(Place.FRANCE, "2027-07-14T12:00:00Z"))
    }

    @Test
    fun `chaque pays propose au moins une heure et les noms sont en francais`() {
        val names = Place.countries().map { it.second }
        assertTrue(names.size > 200)
        assertTrue(names.indexOf("Algérie") < names.indexOf("Allemagne") && names.indexOf("États-Unis") < names.indexOf("France"))
        assertEquals(1, Place.inCountry("FR").size)
        assertTrue(Place.inCountry("CA").any { it.city == "Toronto" })
        assertNull(Place("GMT").country)
    }
}
