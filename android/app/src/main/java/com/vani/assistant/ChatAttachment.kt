package com.vani.assistant

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream

internal data class ChatAttachment(val uri: Uri, val name: String, val type: String) {
    val canReadAsText: Boolean get() = type in textAttachmentTypes
}

private val textAttachmentTypes = setOf("text/plain", "text/markdown", "text/csv", "application/json")
private const val MAX_ATTACHMENT_BYTES = 12_288
private const val MAX_ATTACHMENT_CHARS = 1_800

internal suspend fun inspectAttachment(resolver: ContentResolver, uri: Uri): ChatAttachment =
    withContext(Dispatchers.IO) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val type = resolver.getType(uri)?.substringBefore(';') ?: "application/octet-stream"
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0)?.take(100) else null }
        ChatAttachment(uri, name?.takeIf(String::isNotBlank) ?: "Selected file", type)
    }

internal suspend fun readAttachment(resolver: ContentResolver, attachment: ChatAttachment): AttachmentText =
    withContext(Dispatchers.IO) {
        require(attachment.canReadAsText)
        resolver.openInputStream(attachment.uri)?.use(::readAttachmentText)
            ?: throw IOException("The selected file could not be opened.")
    }

internal data class AttachmentText(val text: String, val excerpt: Boolean)

internal fun readAttachmentText(input: InputStream): AttachmentText {
    val bytes = ByteArray(MAX_ATTACHMENT_BYTES + 1)
    var size = 0
    while (size < bytes.size) {
        val count = input.read(bytes, size, bytes.size - size)
        if (count <= 0) break
        size += count
    }
    val text = bytes.decodeToString(0, size).trimStart('\uFEFF').trim()
    require(text.isNotBlank() && '\u0000' !in text) { "The selected file has no readable text." }
    return AttachmentText(text.take(MAX_ATTACHMENT_CHARS), size > MAX_ATTACHMENT_BYTES || text.length > MAX_ATTACHMENT_CHARS)
}
