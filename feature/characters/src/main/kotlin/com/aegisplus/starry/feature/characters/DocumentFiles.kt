package com.aegisplus.starry.feature.characters

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Reading and writing Storage Access Framework documents off the main thread. */
internal object DocumentFiles {
    /** Card files larger than this are refused (protects memory). */
    private const val MAX_BYTES = 64L * 1024 * 1024

    /** MIME types offered by the import picker: PNG/JSON cards and CharX archives. */
    val CARD_MIME_TYPES = arrayOf(
        "image/png",
        "application/json",
        "text/plain",
        "application/zip",
        "application/x-zip-compressed",
        "application/octet-stream",
    )

    class Document(val bytes: ByteArray, val name: String?)

    suspend fun read(context: Context, uri: Uri): Document = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > MAX_BYTES) throw IOException("File is too large")
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        } ?: throw IOException("Cannot open the file")
        Document(bytes, name)
    }

    suspend fun write(context: Context, uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot write the file")
        output.use { it.write(bytes) }
    }

    /** A file name safe for SAF from a character name. */
    fun safeFileName(name: String, extension: String): String {
        val base = name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().trim('.').ifEmpty { "character" }
        return "$base.$extension"
    }
}
