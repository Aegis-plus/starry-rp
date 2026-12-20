package com.aegisplus.starry.core.card

import com.aegisplus.starry.core.model.Character
import kotlinx.serialization.json.JsonElement
import java.time.Instant
import java.util.Base64

/** The card could not be read (not a card, broken PNG/JSON, unsupported format). */
class CardParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** File format a card was read from. */
enum class CardFileFormat { Png, Json, CharX }

/** Result of reading a card file. */
class ParsedCard(
    /** The character, with [Character.rawJson] = the original card JSON and [Character.spec] set. */
    val character: Character,
    /** The PNG image to use as avatar (the card file itself for PNG cards), or null for JSON cards. */
    val avatarPng: ByteArray?,
    /**
     * The avatar image when it is not a PNG (e.g. a JPEG/WebP icon inside a CharX archive);
     * the caller converts it to PNG. Null when [avatarPng] is set or there is no image.
     */
    val avatarImage: ByteArray? = null,
    /** What kind of file the card came from. */
    val format: CardFileFormat = CardFileFormat.Png,
)

/**
 * F1 CONTRACT (owner: agent A). Reads and writes SillyTavern Character Cards
 * (V1, V2 `chara_card_v2`, V3 `chara_card_v3`) as PNG (`tEXt` chunks `chara` / `ccv3`) or JSON.
 * Pure JVM. Signatures may only be extended with defaulted parameters.
 */
object CharacterCards {
    private const val CHUNK_V2 = "chara"
    private const val CHUNK_V3 = "ccv3"

    /**
     * Parses a card from raw file bytes (PNG, JSON or CharX, detected by content, not name).
     * Follows SillyTavern `src/character-card-parser.js`: in a PNG, `ccv3` wins over `chara`.
     * @param id id to give the new character
     * @param now creation/update timestamp
     * @throws CardParseException
     */
    fun parse(bytes: ByteArray, id: String, now: Instant, fileName: String? = null): ParsedCard {
        if (bytes.isEmpty()) throw CardParseException("The file is empty")
        try {
            return when {
                Png.isPng(bytes) -> parsePng(bytes, id, now, fileName)
                CharX.isZip(bytes) -> parseCharX(bytes, id, now, fileName)
                else -> parseJsonOrSfx(bytes, id, now, fileName)
            }
        } catch (e: CardParseException) {
            throw e
        } catch (e: Exception) {
            throw CardParseException("Could not read the card: ${e.message}", e)
        }
    }

    /** Reads the card JSON stored in a PNG (`ccv3` first, then `chara`), or null if it has none. */
    fun readPngCardJson(png: ByteArray): String? = runCatching { cardJsonCandidates(png).firstOrNull() }.getOrNull()

    /**
     * Card JSON (V2 + V3 fields like ST writes), merged over [Character.rawJson] so unknown fields
     * survive. Like ST's JSON export: pretty-printed with 4 spaces, private fields removed.
     * @param forExport apply ST's `unsetPrivateFields` (`fav` = false, no `chat`)
     * @param pretty 4-space indentation like ST's export endpoint; false = compact
     */
    fun toJson(character: Character, forExport: Boolean = true, pretty: Boolean = true): String {
        val card = CardJson.toCardObject(character, forExport)
        return (if (pretty) CardJson.prettyJson else CardJson.json).encodeToString(JsonElement.serializer(), card)
    }

    /**
     * PNG card: [avatarPng] (or a generated placeholder if null or not a valid PNG) with `chara` (V2)
     * and `ccv3` (V3) chunks; existing card chunks are replaced.
     */
    fun toPng(character: Character, avatarPng: ByteArray?, forExport: Boolean = true): ByteArray {
        val card = CardJson.toCardObject(character, forExport)
        val v2 = CardJson.json.encodeToString(JsonElement.serializer(), card)
        val v3 = CardJson.json.encodeToString(JsonElement.serializer(), CardJson.asV3(card))
        val chunks = listOf(PngText(CHUNK_V2, base64(v2)), PngText(CHUNK_V3, base64(v3)))
        val base = avatarPng?.takeIf { isValidPng(it) } ?: Png.placeholder()
        return Png.replaceTextChunks(base, setOf(CHUNK_V2, CHUNK_V3), chunks)
    }

    /** A plain placeholder card image (no metadata), for characters without an avatar. */
    fun placeholderPng(): ByteArray = Png.placeholder()

    /** True when [bytes] is a structurally valid PNG. */
    fun isValidPng(bytes: ByteArray): Boolean = runCatching { Png.readChunks(bytes) }.isSuccess

    /** Removes `chara`/`ccv3` chunks, leaving just the image. Returns the input if it is not a PNG. */
    fun stripCardData(png: ByteArray): ByteArray =
        runCatching { Png.replaceTextChunks(png, setOf(CHUNK_V2, CHUNK_V3), emptyList()) }.getOrDefault(png)

    private fun parsePng(bytes: ByteArray, id: String, now: Instant, fileName: String?): ParsedCard {
        val candidates = cardJsonCandidates(bytes)
        if (candidates.isEmpty()) throw CardParseException("This PNG has no character card data")
        var lastError: CardParseException? = null
        // ccv3 takes precedence; fall back to chara if the V3 chunk is unreadable
        for (json in candidates) {
            try {
                return ParsedCard(CardJson.toCharacter(json, id, now, fileName), avatarPng = bytes, format = CardFileFormat.Png)
            } catch (e: CardParseException) {
                lastError = e
            }
        }
        throw lastError ?: CardParseException("This PNG has no character card data")
    }

    private fun cardJsonCandidates(png: ByteArray): List<String> {
        val texts = Png.textChunks(Png.readChunks(png))
        return listOfNotNull(
            texts.firstOrNull { it.keyword.equals(CHUNK_V3, ignoreCase = true) },
            texts.firstOrNull { it.keyword.equals(CHUNK_V2, ignoreCase = true) },
        ).mapNotNull { text ->
            runCatching { Base64.getMimeDecoder().decode(text.text).toString(Charsets.UTF_8) }.getOrNull()
        }
    }

    private fun parseCharX(bytes: ByteArray, id: String, now: Instant, fileName: String?): ParsedCard {
        val result = CharX.read(bytes, CardJson::parseObject)
        val character = CardJson.toCharacter(result.cardJson, id, now, fileName)
        val icon = result.icon
        val iconIsPng = icon != null && isValidPng(icon)
        return ParsedCard(
            character = character,
            avatarPng = icon.takeIf { iconIsPng },
            avatarImage = icon.takeIf { !iconIsPng },
            format = CardFileFormat.CharX,
        )
    }

    private fun parseJsonOrSfx(bytes: ByteArray, id: String, now: Instant, fileName: String?): ParsedCard {
        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val start = text.indexOfFirst { !it.isWhitespace() }
        if (start >= 0 && text[start] == '{') {
            return ParsedCard(CardJson.toCharacter(text, id, now, fileName), avatarPng = null, format = CardFileFormat.Json)
        }
        // Self-extracting ZIP: CharX with a stub in front (SillyTavern findZipStart)
        if (CharX.zipStart(bytes) > 0) return parseCharX(bytes, id, now, fileName)
        throw CardParseException("Unsupported file: not a PNG, JSON or CharX card")
    }

    private fun base64(text: String): String = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
}
