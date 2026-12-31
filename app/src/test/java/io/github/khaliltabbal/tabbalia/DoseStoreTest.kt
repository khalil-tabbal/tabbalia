package io.github.khaliltabbal.tabbalia

import android.app.Application
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DoseStoreTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val store = DoseStore(context)
    private val day = LocalDate.of(2027, 1, 14)
    private val lunch = LocalDateTime.of(2027, 1, 14, 13, 0)
    private val now = Instant.parse("2027-01-14T13:02:00Z")

    @After
    fun close() = store.close()

    @Test
    fun `une prise survit a la fermeture de l'application`() {
        store.take(lunch, now)
        store.close()
        val reopened = DoseStore(context)
        assertEquals(mapOf(lunch to now), reopened.taken(day, day))
        reopened.close()
    }

    @Test
    fun `un double appui garde la premiere heure`() {
        store.take(lunch, now)
        store.take(lunch, now.plusSeconds(30))
        assertEquals(mapOf(lunch to now), store.taken(day, day))
    }

    @Test
    fun `une confirmation peut etre annulee`() {
        store.take(lunch, now)
        store.undo(lunch)
        assertEquals(emptyMap<LocalDateTime, Instant>(), store.taken(day, day))
    }

    @Test
    fun `seuls les jours demandes sont lus`() {
        listOf(13L, 14L, 15L).forEach { store.take(lunch.plusDays(it - 14), now) }
        assertEquals(setOf(lunch), store.taken(day, day).keys)
    }
}
