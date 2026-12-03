package com.vani.assistant

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

enum class LocalModel(val label: String, val bytes: Long, val sha256: String, val downloadUrl: String? = null) {
    GEMMA_4(
        "Gemma 4 E2B",
        2_588_147_712L,
        "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/6e5c4f1e395deb959c494953478fa5cec4b8008f/gemma-4-E2B-it.litertlm",
    ),
    QWEN(
        "Qwen 2.5 1.5B",
        1_597_922_856L,
        "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e",
        "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
    ),
    GEMMA(
        "Gemma 3 1B",
        584_417_280L,
        "1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be",
    ),
}

class LocalModelFiles(context: Context) {
    private val app = context.applicationContext
    private val directory = File(app.noBackupFilesDir, "models")
    private val preferences = app.getSharedPreferences("offline_model", Context.MODE_PRIVATE)

    fun installed(): LocalModel? {
        val preferred = preferences.getString("selected", null)
        return LocalModel.entries.firstOrNull { it.name == preferred && isInstalled(it) }
            ?: LocalModel.entries.firstOrNull(::isInstalled)
    }

    fun isInstalled(model: LocalModel): Boolean = file(model).length() == model.bytes

    fun select(model: LocalModel) {
        check(isInstalled(model))
        preferences.edit().putString("selected", model.name).apply()
    }

    fun file(model: LocalModel): File = File(directory, "${model.name.lowercase()}.litertlm")

    suspend fun download(model: LocalModel, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        val connection = URL(checkNotNull(model.downloadUrl)).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 20_000
            connection.readTimeout = 20_000
            check(connection.responseCode == 200) { "Model download could not start." }
            connection.inputStream.use { install(model, it, progress) }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun importGemma(uri: Uri, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        checkNotNull(app.contentResolver.openInputStream(uri)).use { install(LocalModel.GEMMA, it, progress) }
    }

    private suspend fun install(model: LocalModel, source: InputStream, progress: (Int) -> Unit) {
        check(directory.isDirectory || directory.mkdirs())
        val partial = File.createTempFile("install-", ".partial", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var received = 0L
            var percent = -1
            val buffer = ByteArray(65_536)
            partial.outputStream().use { target ->
                while (true) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    val count = source.read(buffer)
                    if (count < 0) break
                    received += count
                    check(received <= model.bytes) { "Unexpected model size." }
                    target.write(buffer, 0, count)
                    digest.update(buffer, 0, count)
                    val next = (received * 100 / model.bytes).toInt()
                    if (next != percent) {
                        progress(next)
                        percent = next
                    }
                }
            }
            check(received == model.bytes && digest.digest().joinToString("") { "%02x".format(it) } == model.sha256) {
                "The file did not match the approved model."
            }
            kotlin.coroutines.coroutineContext.ensureActive()
            Files.move(partial.toPath(), file(model).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            partial.delete()
        }
    }
}
