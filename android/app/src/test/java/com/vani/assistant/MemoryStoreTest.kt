package com.vani.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator

class MemoryStoreTest {
    private val cipher = MemoryCipher(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey())

    @Test
    fun ciphertextIsRandomizedAndBoundToOwnerAndRecord() {
        val first = cipher.seal("private note", "owner", "id")
        val second = cipher.seal("private note", "owner", "id")
        assertFalse(first.contentEquals(second))
        assertEquals("private note", cipher.open(first, "owner", "id"))
        assertThrows(AEADBadTagException::class.java) { cipher.open(first, "someone else", "id") }
        assertThrows(AEADBadTagException::class.java) { cipher.open(first, "owner", "different") }
    }

    @Test
    fun editingDeletingAndExpiringNotesRespectsOwnerScope() = runBlocking {
        val db = FakeMemoryDao()
        val now = Instant.parse("2026-12-03T10:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val owner = MemoryRepository(db, cipher, clock, "owner")
        val guest = MemoryRepository(db, cipher, clock, "guest")
        val id = owner.save(" morning ")
        assertEquals("morning", owner.recent().single().text)
        assertTrue(guest.recent().isEmpty())
        assertFalse(guest.edit(id, "changed"))
        assertFalse(guest.delete(id))
        assertTrue(owner.edit(id, "evening"))
        assertEquals("evening", owner.recent().single().text)
        assertTrue(owner.delete(id))
        assertTrue(owner.recent().isEmpty())
        val expired = owner.save("expires")
        val later = MemoryRepository(db, cipher, Clock.fixed(now.plusSeconds(100 * 86_400L), ZoneOffset.UTC), "owner")
        assertFalse(later.edit(expired, "cannot revive"))
        assertTrue(later.recent().isEmpty())
        assertFalse(db.rows.containsKey("owner" to expired))
    }

    private class FakeMemoryDao : MemoryDao {
        val rows = mutableMapOf<Pair<String, String>, MemoryRow>()
        override suspend fun insert(row: MemoryRow) { rows[row.owner to row.id] = row }
        override suspend fun recent(owner: String, now: Long) =
            rows.values.filter { it.owner == owner && it.expiresAt > now }
        override suspend fun edit(owner: String, id: String, data: ByteArray, now: Long): Int {
            val key = owner to id
            val row = rows[key]?.takeIf { it.expiresAt > now } ?: return 0
            rows[key] = row.copy(ciphertext = data, updatedAt = now)
            return 1
        }
        override suspend fun delete(owner: String, id: String) = if (rows.remove(owner to id) != null) 1 else 0
        override suspend fun purgeExpired(owner: String, now: Long) {
            rows.values.removeIf { it.owner == owner && it.expiresAt <= now }
        }
    }
}
