package com.aegisplus.starry.core.card

import com.aegisplus.starry.core.model.Character
import java.time.Instant

/** The card could not be read (not a card, broken PNG/JSON, unsupported format). */
class CardParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Result of reading a card file. */
class ParsedCard(
    /** The character, with [Character.rawJson] = the original card JSON and [Character.spec] set. */
    val character: Character,
    /** The PNG image to use as avatar (the card file itself for PNG cards), or null for JSON cards. */
    val avatarPng: ByteArray?,
)

/**
 * F1 CONTRACT (owner: agent A). Reads and writes SillyTavern Character Cards
 * (V1, V2 `chara_card_v2`, V3 `chara_card_v3`) as PNG (`tEXt` chunks `chara` / `ccv3`) or JSON.
 * Pure JVM. Signatures may only be extended with defaulted parameters.
 */
object CharacterCards {
    /**
     * Parses a card from raw file bytes (PNG or JSON, detected by content, not name).
     * @param id id to give the new character
     * @param now creation/update timestamp
     * @throws CardParseException
     */
    fun parse(bytes: ByteArray, id: String, now: Instant, fileName: String? = null): ParsedCard =
        throw CardParseException("Not implemented yet")

    /** Card JSON (V2 + V3 fields like ST writes), merged over [Character.rawJson] so unknown fields survive. */
    fun toJson(character: Character): String = TODO("agent A")

    /** PNG card: [avatarPng] (or a generated placeholder if null) with `chara` (V2) and `ccv3` chunks. */
    fun toPng(character: Character, avatarPng: ByteArray?): ByteArray = TODO("agent A")
}
