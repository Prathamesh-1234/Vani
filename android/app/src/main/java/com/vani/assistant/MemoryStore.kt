package com.vani.assistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import java.security.KeyStore
import java.time.Clock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Entity(tableName = "saved_memory", primaryKeys = ["owner", "id"])
data class MemoryRow(
    val owner: String,
    val id: String,
    val ciphertext: ByteArray,
    val createdAt: Long,
    val updatedAt: Long,
    val expiresAt: Long,
)

@Dao
interface MemoryDao {
    @Insert
    suspend fun insert(row: MemoryRow)

    @Query("SELECT * FROM saved_memory WHERE owner = :owner AND expiresAt > :now ORDER BY updatedAt DESC, id")
    suspend fun recent(owner: String, now: Long): List<MemoryRow>

    @Query("UPDATE saved_memory SET ciphertext = :data, updatedAt = :now WHERE owner = :owner AND id = :id AND expiresAt > :now")
    suspend fun edit(owner: String, id: String, data: ByteArray, now: Long): Int

    @Query("DELETE FROM saved_memory WHERE owner = :owner AND id = :id")
    suspend fun delete(owner: String, id: String): Int

    @Query("DELETE FROM saved_memory WHERE owner = :owner AND expiresAt <= :now")
    suspend fun purgeExpired(owner: String, now: Long)
}

@Database(entities = [MemoryRow::class], version = 1)
abstract class MemoryDatabase : RoomDatabase() {
    abstract fun memories(): MemoryDao

    companion object {
        @Volatile private var instance: MemoryDatabase? = null

        fun get(context: Context): MemoryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                MemoryDatabase::class.java,
                "vani-memory.db",
            ).build().also { instance = it }
        }
    }
}

internal class MemoryCipher(private val key: SecretKey) {
    fun seal(text: String, owner: String, id: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(aad(owner, id))
        return cipher.iv + cipher.doFinal(text.encodeToByteArray())
    }

    fun open(data: ByteArray, owner: String, id: String): String {
        require(data.size >= IV_BYTES + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data.copyOfRange(0, IV_BYTES)))
        cipher.updateAAD(aad(owner, id))
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES).decodeToString()
    }

    private fun aad(owner: String, id: String) = "$owner\u0000$id".encodeToByteArray()

    private companion object { const val IV_BYTES = 12 }
}

data class SavedMemory(val id: String, val text: String, val updated: Instant)

internal const val MAX_MEMORY_CHARS = 32_000

internal class MemoryRepository(
    private val dao: MemoryDao,
    private val cipher: MemoryCipher,
    private val clock: Clock = Clock.systemUTC(),
    private val owner: String = "device-owner",
) {
    suspend fun save(text: String): String {
        val value = validated(text)
        val id = UUID.randomUUID().toString()
        val now = clock.millis()
        dao.insert(MemoryRow(owner, id, cipher.seal(value, owner, id), now, now, now + TimeUnit.DAYS.toMillis(90)))
        return id
    }

    suspend fun edit(id: String, text: String): Boolean =
        dao.edit(owner, id, cipher.seal(validated(text), owner, id), clock.millis()) == 1

    suspend fun delete(id: String): Boolean = dao.delete(owner, id) == 1

    suspend fun recent(): List<SavedMemory> {
        val now = clock.millis()
        dao.purgeExpired(owner, now)
        return dao.recent(owner, now).map {
            SavedMemory(it.id, cipher.open(it.ciphertext, owner, it.id), Instant.ofEpochMilli(it.updatedAt))
        }
    }

    private fun validated(text: String): String = text.trim().also { require(it.length in 1..MAX_MEMORY_CHARS) }

    companion object {
        private const val KEY_ALIAS = "vani.memory.v1"

        @Synchronized
        fun create(context: Context): MemoryRepository {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
            val key = existing ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(
                    KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build(),
                )
                generateKey()
            }
            return MemoryRepository(MemoryDatabase.get(context).memories(), MemoryCipher(key))
        }
    }
}
