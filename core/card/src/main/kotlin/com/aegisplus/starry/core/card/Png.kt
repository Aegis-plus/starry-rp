package com.aegisplus.starry.core.card

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.Deflater

/** One PNG chunk: 4-letter [type] and its [data] (CRC is recomputed when writing). */
internal class PngChunk(val type: String, val data: ByteArray)

/** A `tEXt` chunk's keyword and text (both Latin-1). */
internal data class PngText(val keyword: String, val text: String)

/** Minimal PNG chunk reader/writer, enough for Character Card metadata. Pure JVM. */
internal object Png {
    private val SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    fun isPng(bytes: ByteArray): Boolean =
        bytes.size >= SIGNATURE.size && SIGNATURE.indices.all { bytes[it] == SIGNATURE[it] }

    /**
     * Splits a PNG into chunks. CRCs are not verified (being lenient costs nothing here).
     * @throws CardParseException when the structure is broken
     */
    fun readChunks(bytes: ByteArray): List<PngChunk> {
        if (!isPng(bytes)) throw CardParseException("Not a PNG file")
        val chunks = mutableListOf<PngChunk>()
        var pos = SIGNATURE.size
        while (pos < bytes.size) {
            if (pos + 8 > bytes.size) throw CardParseException("Truncated PNG chunk header")
            val length = readInt(bytes, pos)
            if (length < 0 || length.toLong() + pos + 12 > bytes.size) {
                throw CardParseException("Truncated or corrupt PNG chunk")
            }
            val type = String(bytes, pos + 4, 4, StandardCharsets.ISO_8859_1)
            val data = bytes.copyOfRange(pos + 8, pos + 8 + length)
            chunks += PngChunk(type, data)
            pos += 12 + length
            if (type == "IEND") break
        }
        if (chunks.firstOrNull()?.type != "IHDR") throw CardParseException("PNG has no IHDR chunk")
        if (chunks.last().type != "IEND") throw CardParseException("PNG has no IEND chunk")
        return chunks
    }

    fun writeChunks(chunks: List<PngChunk>): ByteArray {
        val out = ByteArrayOutputStream(chunks.sumOf { it.data.size + 12 } + SIGNATURE.size)
        out.write(SIGNATURE)
        for (chunk in chunks) {
            val typeBytes = chunk.type.toByteArray(StandardCharsets.ISO_8859_1)
            writeInt(out, chunk.data.size)
            out.write(typeBytes)
            out.write(chunk.data)
            val crc = CRC32()
            crc.update(typeBytes)
            crc.update(chunk.data)
            writeInt(out, crc.value.toInt())
        }
        return out.toByteArray()
    }

    /** Decodes a `tEXt` chunk, or null if it has no keyword separator. */
    fun decodeText(chunk: PngChunk): PngText? {
        val nul = chunk.data.indexOf(0)
        if (nul <= 0) return null
        return PngText(
            keyword = String(chunk.data, 0, nul, StandardCharsets.ISO_8859_1),
            text = String(chunk.data, nul + 1, chunk.data.size - nul - 1, StandardCharsets.ISO_8859_1),
        )
    }

    fun encodeText(keyword: String, text: String): PngChunk {
        val data = keyword.toByteArray(StandardCharsets.ISO_8859_1) + byteArrayOf(0) +
            text.toByteArray(StandardCharsets.ISO_8859_1)
        return PngChunk("tEXt", data)
    }

    /** All `tEXt` chunks in file order. */
    fun textChunks(chunks: List<PngChunk>): List<PngText> =
        chunks.filter { it.type == "tEXt" }.mapNotNull(::decodeText)

    /**
     * Removes every `tEXt` chunk whose keyword is one of [removeKeywords] (case-insensitive)
     * and inserts [add] right before IEND, like SillyTavern's `character-card-parser.js` write().
     */
    fun replaceTextChunks(png: ByteArray, removeKeywords: Set<String>, add: List<PngText>): ByteArray {
        val lower = removeKeywords.map { it.lowercase() }.toSet()
        val chunks = readChunks(png).filterNot { chunk ->
            chunk.type == "tEXt" && decodeText(chunk)?.keyword?.lowercase() in lower
        }.toMutableList()
        val iend = chunks.indexOfLast { it.type == "IEND" }
        chunks.addAll(iend, add.map { encodeText(it.keyword, it.text) })
        return writeChunks(chunks)
    }

    /**
     * A simple RGB placeholder image (vertical gradient in Starry's indigo with a gold star-ish dot),
     * used as the card image when a character has no avatar.
     */
    fun placeholder(width: Int = 400, height: Int = 600): ByteArray {
        val top = intArrayOf(0x4F, 0x5B, 0xD5)
        val bottom = intArrayOf(0x1B, 0x1F, 0x4A)
        val gold = intArrayOf(0xF4, 0xC5, 0x42)
        val cx = width / 2
        val cy = height * 2 / 5
        val r = width / 8
        val raw = ByteArrayOutputStream((width * 3 + 1) * height)
        for (y in 0 until height) {
            raw.write(0) // filter: none
            val t = y.toFloat() / (height - 1).coerceAtLeast(1)
            for (x in 0 until width) {
                val dx = x - cx
                val dy = y - cy
                val inStar = dx * dx + dy * dy <= r * r
                for (c in 0..2) {
                    val v = if (inStar) gold[c] else (top[c] + (bottom[c] - top[c]) * t).toInt()
                    raw.write(v)
                }
            }
        }
        val ihdr = ByteArrayOutputStream().apply {
            writeInt(this, width)
            writeInt(this, height)
            write(8) // bit depth
            write(2) // color type RGB
            write(0) // compression
            write(0) // filter
            write(0) // interlace
        }.toByteArray()
        return writeChunks(
            listOf(
                PngChunk("IHDR", ihdr),
                PngChunk("IDAT", deflate(raw.toByteArray())),
                PngChunk("IEND", ByteArray(0)),
            ),
        )
    }

    private fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        try {
            deflater.setInput(data)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!deflater.finished()) {
                val n = deflater.deflate(buffer)
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun readInt(bytes: ByteArray, pos: Int): Int =
        ((bytes[pos].toInt() and 0xFF) shl 24) or
            ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
            ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
            (bytes[pos + 3].toInt() and 0xFF)

    private fun writeInt(out: ByteArrayOutputStream, value: Int) {
        out.write(value ushr 24 and 0xFF)
        out.write(value ushr 16 and 0xFF)
        out.write(value ushr 8 and 0xFF)
        out.write(value and 0xFF)
    }
}
