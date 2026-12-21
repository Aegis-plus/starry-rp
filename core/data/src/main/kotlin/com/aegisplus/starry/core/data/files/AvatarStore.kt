package com.aegisplus.starry.core.data.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.aegisplus.starry.core.card.CharacterCards
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Image files under `filesDir`: `characters/<id>.png` (the original card PNG, so an unchanged
 * card exports byte-identical) and `personas/<id>.png`.
 */
@Singleton
class AvatarStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    enum class Kind(val dir: String) { Character("characters"), Persona("personas") }

    fun file(kind: Kind, id: String): File = File(File(context.filesDir, kind.dir), "$id.png")

    /** Writes [png] atomically and returns its absolute path. */
    suspend fun write(kind: Kind, id: String, png: ByteArray): String = withContext(Dispatchers.IO) {
        val target = file(kind, id)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(png)
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                throw IOException("Could not save ${target.name}")
            }
        }
        target.absolutePath
    }

    suspend fun read(path: String?): ByteArray? = withContext(Dispatchers.IO) {
        path?.let(::File)?.takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }
    }

    /** Deletes the file at [path] if it lives in Starry's own avatar folders. */
    suspend fun delete(path: String?) = withContext(Dispatchers.IO) {
        val file = path?.let(::File) ?: return@withContext
        val ownDirs = Kind.entries.map { File(context.filesDir, it.dir).canonicalPath }
        if (file.parentFile?.canonicalPath in ownDirs) file.delete()
    }

    /**
     * Any image Android can decode (PNG, JPEG, WebP, GIF, HEIF...) as a PNG no larger than
     * [maxSize] px on its longest side. A PNG that is small enough is returned unchanged (minus
     * any character card chunks). Null when the bytes are not an image.
     */
    suspend fun toAvatarPng(image: ByteArray, maxSize: Int = MAX_SIZE): ByteArray? = withContext(Dispatchers.Default) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return@withContext null
        if (maxOf(width, height) <= maxSize && CharacterCards.isValidPng(image)) {
            return@withContext CharacterCards.stripCardData(image)
        }
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= maxSize) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(image, 0, image.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@withContext null
        val longest = maxOf(decoded.width, decoded.height)
        val bitmap = if (longest > maxSize) {
            val scale = maxSize.toFloat() / longest
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
                .also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        out.toByteArray()
    }

    private companion object {
        const val MAX_SIZE = 1024
    }
}
