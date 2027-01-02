package io.github.khaliltabbal.tabbalia

import io.github.khaliltabbal.tabbalia.RelativeDoseStatus.DUE
import io.github.khaliltabbal.tabbalia.RelativeDoseStatus.LATER
import io.github.khaliltabbal.tabbalia.RelativeDoseStatus.MISSED
import io.github.khaliltabbal.tabbalia.RelativeDoseStatus.NO_NEWS
import io.github.khaliltabbal.tabbalia.RelativeDoseStatus.TAKEN
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Dad's phone sent its last message at 12:00 on January 14, Moroccan time (GMT). */
@RunWith(RobolectricTestRunner::class)
class RelativeTest {
    private fun at(hour: Int, minute: Int = 0, day: Int = 14) = LocalDateTime.of(2027, 1, day, hour, minute)
    private fun instant(hour: Int, minute: Int = 0, day: Int = 14): Instant = at(hour, minute, day).toInstant(ZoneOffset.UTC)
    private fun dose(hour: Int, status: DoseStatus, day: Int = 14) = SharedDose(at(hour, day = day), instant(hour, day = day), status)

    private fun dad(vararg doses: SharedDose) = Relative("dad", "Papa", "key", SharedDoses(instant(12), Place("GMT"), doses.toList()))

    private val usual = dad(
        dose(7, DoseStatus.TAKEN),
        dose(10, DoseStatus.MISSED),
        dose(13, DoseStatus.LATER),
        dose(16, DoseStatus.LATER),
        dose(7, DoseStatus.LATER, day = 15),
    )

    private fun statuses(now: Instant) = usual.dosesToday(now).map { it.status }

    @Test
    fun `a silent phone is never shown as a missed dose`() {
        assertEquals(listOf(TAKEN, MISSED, LATER, LATER), statuses(instant(12, 30)))
        assertEquals(listOf(TAKEN, MISSED, DUE, LATER), statuses(instant(14, 9)))
        assertFalse(usual.isSilent(instant(14, 9)))
        assertEquals(listOf(TAKEN, MISSED, NO_NEWS, LATER), statuses(instant(14, 10)))
        assertTrue(usual.isSilent(instant(14, 10)))
        assertEquals(listOf(NO_NEWS), statuses(instant(9, day = 15)))
    }

    @Test
    fun `a phone without reminders has nothing to say, and an unknown one is silent`() {
        assertFalse(dad().isSilent(instant(12, day = 31)))
        assertTrue(Relative("new").isSilent(instant(12)))
        assertTrue(dad(dose(7, DoseStatus.TAKEN)).isSilent(instant(13, day = 21)))
    }

    @Test
    fun `the next dose is the next one on their clock`() {
        assertEquals(at(13), usual.next(instant(12))?.at)
        assertEquals(at(7, day = 15), usual.next(instant(20))?.at)
    }

    @Test
    fun `missed doses are announced once, and not after a day`() {
        assertEquals(listOf(at(10)), usual.toAnnounce(instant(12)).map { it.at })
        assertEquals(emptyList<SharedDose>(), usual.copy(announced = at(10)).toAnnounce(instant(12)))
        assertEquals(emptyList<SharedDose>(), usual.toAnnounce(instant(10, day = 15)))
    }

    @Test
    fun `the server is asked shortly after each dose could be missed`() {
        assertEquals(instant(14, 3), usual.nextCheck(instant(12)))
        assertEquals(instant(14, 20), usual.nextCheck(instant(14, 3)))
        assertEquals(instant(15), usual.nextCheck(instant(14, 20)))
        assertEquals(instant(17, 3), usual.nextCheck(instant(15)))
        assertNull(dad(dose(7, DoseStatus.TAKEN)).nextCheck(instant(12)))
    }

    @Test
    fun `a message reads back as it was written`() {
        val shared = SharedDoses(
            instant(12),
            Place("Africa/Casablanca"),
            listOf(SharedDose(at(7), instant(7), DoseStatus.TAKEN, LocalTime.of(7, 2)), dose(10, DoseStatus.MISSED)),
        )
        assertEquals(shared, org.json.JSONObject(shared.toJson().toString()).toSharedDoses())
    }

    @Test
    fun `only complete invitation links are accepted`() {
        val code = "a".repeat(43)
        val key = "b-_".repeat(14) + "b"
        val link = InviteLink("tabbalia.example.org", code, key)
        assertEquals(link, InviteLink.parse(link.toString()))
        assertEquals(link, InviteLink.parse("tabbalia://tabbalia.example.org/join#$code.$key"))
        assertEquals(InviteLink("example.org:8443", code, null), InviteLink.parse("https://example.org:8443/join#$code"))
        listOf("", "http://example.org/join#$code", "https://example.org/join#short", "https://user@example.org/join#$code", "https://example.org/join#$code.$key?x")
            .forEach { assertNull(it, InviteLink.parse(it)) }
    }
}
