package com.vani.assistant

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import javax.crypto.KeyGenerator

@RunWith(AndroidJUnit4::class)
class RoomMemoryDeviceTest {
    @Test
    fun androidDatabaseKeepsNotesEncryptedAndIsolatesEditsByOwner() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, MemoryDatabase::class.java).build()
        try {
            val dao = database.memories()
            val cipher = MemoryCipher(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey())
            val owner = MemoryRepository(dao, cipher, owner = "test-owner")
            val guest = MemoryRepository(dao, cipher, owner = "test-guest")
            val id = owner.save("fixture note")
            val persisted = dao.recent("test-owner", 0).single()
            assertFalse(persisted.ciphertext.decodeToString().contains("fixture note"))
            assertTrue(guest.recent().isEmpty())
            assertFalse(guest.delete(id))
            assertTrue(owner.edit(id, "corrected note"))
            assertEquals("corrected note", owner.recent().single().text)
            repeat(51) { owner.save("Newer fixture $it") }
            assertEquals(id, recalledMemories(owner.recent(), "corrected").single().id)
            assertTrue(owner.delete(id))
            assertTrue(owner.recent().none { it.id == id })
        } finally {
            database.close()
        }
    }
}
