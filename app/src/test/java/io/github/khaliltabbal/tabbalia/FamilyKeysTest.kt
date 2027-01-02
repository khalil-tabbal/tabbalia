package io.github.khaliltabbal.tabbalia

import java.security.GeneralSecurityException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class FamilyKeysTest {
    private fun refused(action: () -> Unit) = assertThrows(GeneralSecurityException::class.java, action)

    @Test
    fun `a message opens with the same key and the same purpose only`() {
        val key = FamilyKey.create()
        val sealed = key.seal("à 7h", "state|family|dad")
        assertFalse("à 7h" in sealed)
        assertEquals("à 7h", FamilyKey.import(key.export()).open(sealed, "state|family|dad"))
        refused { key.open(sealed, "state|family|mum") }
        refused { FamilyKey.create().open(sealed, "state|family|dad") }
    }

    @Test
    fun `after a renewal the old key reads nothing new, and the new one still reads old messages`() {
        val old = FamilyKey.create()
        val renewed = old.renewed()
        assertEquals("before", renewed.open(old.seal("before", "p"), "p"))
        val after = renewed.seal("after", "p")
        refused { old.open(after, "p") }
        assertEquals("after", renewed.renewed().open(after, "p"))
    }

    @Test
    fun `only the last keys are kept`() {
        val first = FamilyKey.create()
        val second = first.renewed()
        val fourth = second.renewed().renewed()
        assertEquals("recent", fourth.open(second.seal("recent", "p"), "p"))
        refused { fourth.open(first.seal("old", "p"), "p") }
    }

    @Test
    fun `a new family key only opens on the phone it was sent to`() {
        val dad = PhoneKey.create()
        val sealed = PhoneKey.sealFor(dad.public, "new key", "key|2")
        assertEquals("new key", PhoneKey.import(dad.export()).open(sealed, "key|2"))
        refused { dad.open(sealed, "key|3") }
        refused { PhoneKey.create().open(sealed, "key|2") }
    }

    @Test
    fun `an invitation opens with the key of its link`() {
        val key = InviteKey.create()
        assertEquals(43, key.text.length)
        assertEquals("family key", InviteKey(key.text).open(key.seal("family key")))
        refused { InviteKey.create().open(key.seal("family key")) }
    }
}
