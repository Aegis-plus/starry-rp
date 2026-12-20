package com.aegisplus.starry.core.card

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * CharX (`.charx`) reader: a ZIP with `card.json` (V3) and embedded assets.
 * Port of SillyTavern `src/charx.js` (icon picking and `embeded://` URIs); auxiliary assets
 * (sprites, backgrounds) are not imported yet.
 */
internal object CharX {
    private val ZIP_SIGNATURE = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    // 'embeded://' is intentional - RisuAI exports use this misspelling
    private val EMBEDDED_URI_PREFIXES = listOf("embeded://", "embedded://", "__asset:")
    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "apng", "avif", "bmp", "jfif")

    private const val MAX_CARD_JSON = 16L * 1024 * 1024
    private const val MAX_ASSET = 32L * 1024 * 1024

    class Result(val cardJson: String, val icon: ByteArray?)

    /** Index of the ZIP signature (handles self-extracting archives), or -1. */
    fun zipStart(bytes: ByteArray): Int {
        outer@ for (i in 0..bytes.size - ZIP_SIGNATURE.size) {
            for (j in ZIP_SIGNATURE.indices) if (bytes[i + j] != ZIP_SIGNATURE[j]) continue@outer
            return i
        }
        return -1
    }

    fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && ZIP_SIGNATURE.indices.all { bytes[it] == ZIP_SIGNATURE[it] }

    fun read(bytes: ByteArray, parseJson: (String) -> JsonObject): Result {
        val start = zipStart(bytes).coerceAtLeast(0)
        val cardBytes = extract(bytes, start, setOf("card.json"), MAX_CARD_JSON)["card.json"]
            ?: throw CardParseException("Failed to extract card.json from CharX file")
        val cardJson = cardBytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val card = parseJson(cardJson)
        if (card["spec"] == null) throw CardParseException("Invalid CharX card file: missing spec field")

        val iconPath = pickIconPath(card)
        val icon = iconPath?.let { extract(bytes, start, setOf(it), MAX_ASSET)[it] }
        return Result(cardJson, icon)
    }

    private fun pickIconPath(card: JsonObject): String? {
        val assets = (card["data"] as? JsonObject)?.get("assets") as? JsonArray ?: return null
        class Asset(val type: String, val name: String, val ext: String, val zipPath: String)
        val parsed = assets.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val uri = obj.string("uri") ?: return@mapNotNull null
            val zipPath = embeddedZipPath(uri) ?: return@mapNotNull null
            val metaExt = obj.string("ext").orEmpty().trim().lowercase().removePrefix(".")
            val pathExt = zipPath.substringAfterLast('/').let { name ->
                if ('.' in name) name.substringAfterLast('.').lowercase() else ""
            }
            Asset(
                type = obj.string("type").orEmpty().lowercase(),
                name = obj.string("name").orEmpty(),
                ext = metaExt.ifEmpty { pathExt },
                zipPath = zipPath,
            )
        }
        val icons = parsed.filter { it.type == "icon" && it.ext in IMAGE_EXTENSIONS }
        return (icons.firstOrNull { it.name.lowercase() == "main" } ?: icons.firstOrNull())?.zipPath
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** Port of `getEmbeddedZipPathFromUri` + `normalizeZipEntryPath`. */
    internal fun embeddedZipPath(uri: String): String? {
        val trimmed = uri.trim()
        if (trimmed.isEmpty()) return null
        val prefix = EMBEDDED_URI_PREFIXES.firstOrNull { trimmed.lowercase().startsWith(it) } ?: return null
        return normalizeEntry(trimmed.substring(prefix.length))
    }

    private fun normalizeEntry(entry: String): String? {
        var normalized = entry.replace('\\', '/').trim()
        if (normalized.isEmpty()) return null
        normalized = normalized.replace(Regex("^\\./+"), "")
        val absolute = normalized.startsWith("/")
        val parts = ArrayDeque<String>()
        for (part in normalized.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty() || parts.last() == "..") {
                    if (!absolute) parts.addLast("..")
                } else {
                    parts.removeLast()
                }
                else -> parts.addLast(part)
            }
        }
        val result = parts.joinToString("/")
        if (result.isEmpty() || result.startsWith("..")) return null
        return result
    }

    private fun extract(bytes: ByteArray, start: Int, names: Set<String>, maxSize: Long): Map<String, ByteArray> {
        val found = mutableMapOf<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes, start, bytes.size - start)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val name = normalizeEntry(entry.name) ?: continue
                    if (name in names && name !in found) {
                        found[name] = readLimited(zip, maxSize)
                        if (found.size == names.size) break
                    }
                }
            }
        } catch (e: CardParseException) {
            throw e
        } catch (e: Exception) {
            throw CardParseException("Broken CharX archive: ${e.message}", e)
        }
        return found
    }

    private fun readLimited(input: InputStream, maxSize: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > maxSize) throw CardParseException("CharX entry is too large")
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}
