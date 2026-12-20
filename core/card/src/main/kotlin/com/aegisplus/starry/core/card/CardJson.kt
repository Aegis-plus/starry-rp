package com.aegisplus.starry.core.card

import com.aegisplus.starry.core.model.CardSpec
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.DepthPrompt
import com.aegisplus.starry.core.model.Role
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.math.BigDecimal
import java.time.Instant

/**
 * Character Card JSON <-> [Character]. Reading follows SillyTavern `readFromV2` / `importFromJson`
 * (V1 flat, V2/V3 with `data`, Pygmalion/Gradio `char_name`); writing follows `charaFormatData`
 * and the export endpoint (`unsetPrivateFields`).
 */
internal object CardJson {
    val json = Json { isLenient = false }

    @OptIn(ExperimentalSerializationApi::class)
    val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "    "
    }

    const val SPEC_V2 = "chara_card_v2"
    const val SPEC_V3 = "chara_card_v3"
    private const val DEFAULT_TALKATIVENESS = 0.5f
    private const val DEFAULT_DEPTH = 4

    fun parseObject(text: String): JsonObject {
        val element = try {
            json.parseToJsonElement(text.removePrefix("\uFEFF"))
        } catch (e: Exception) {
            throw CardParseException("Invalid JSON: ${e.message?.lineSequence()?.firstOrNull()}", e)
        }
        return element as? JsonObject ?: throw CardParseException("Card JSON is not an object")
    }

    /** Maps card JSON to a [Character]; [rawText] is kept whole in [Character.rawJson]. */
    fun toCharacter(rawText: String, id: String, now: Instant, fileName: String?): Character {
        val root = parseObject(rawText)
        val raw = rawText.removePrefix("\uFEFF")
        return when {
            root["spec"] != null -> fromV2(root, raw, id, now, fileName)
            root["name"] != null -> fromV1(root, raw, id, now, fileName)
            root["char_name"] != null -> fromGradio(root, raw, id, now, fileName)
            else -> throw CardParseException("Not a character card (no spec or name)")
        }
    }

    private fun fromV2(root: JsonObject, raw: String, id: String, now: Instant, fileName: String?): Character {
        val data = root["data"] as? JsonObject
        // ST readFromV2: without `data` the card is used as-is (top-level V1 fields)
        val src = data ?: root
        val extensions = src.obj("extensions")
        val depthPrompt = extensions?.obj("depth_prompt")
        val spec = when (root.text("spec")) {
            SPEC_V3 -> CardSpec.V3
            else -> CardSpec.V2
        }
        return Character(
            id = id,
            name = resolveName(src.text("name") ?: root.text("name"), fileName),
            nickname = src.text("nickname"),
            description = src.text("description") ?: root.text("description").orEmpty(),
            personality = src.text("personality") ?: root.text("personality").orEmpty(),
            scenario = src.text("scenario") ?: root.text("scenario").orEmpty(),
            firstMessage = src.text("first_mes") ?: root.text("first_mes").orEmpty(),
            messageExamples = src.text("mes_example") ?: root.text("mes_example").orEmpty(),
            creatorNotes = src.text("creator_notes") ?: root.text("creatorcomment").orEmpty(),
            systemPrompt = src.text("system_prompt").orEmpty(),
            postHistoryInstructions = src.text("post_history_instructions").orEmpty(),
            alternateGreetings = stringList(src["alternate_greetings"]),
            groupOnlyGreetings = stringList(src["group_only_greetings"]),
            tags = tagList(src["tags"] ?: root["tags"]),
            creator = src.text("creator") ?: root.text("creator").orEmpty(),
            characterVersion = src.text("character_version").orEmpty(),
            talkativeness = number(extensions?.get("talkativeness") ?: root["talkativeness"])
                ?: DEFAULT_TALKATIVENESS,
            favorite = bool(extensions?.get("fav") ?: root["fav"]),
            depthPrompt = DepthPrompt(
                prompt = depthPrompt?.text("prompt").orEmpty(),
                depth = number(depthPrompt?.get("depth"))?.toInt() ?: DEFAULT_DEPTH,
                role = role(depthPrompt?.get("role")),
            ),
            linkedWorldId = extensions?.text("world")?.takeIf { it.isNotBlank() },
            spec = spec,
            rawJson = raw,
            createdAt = now,
            updatedAt = now,
        )
    }

    private fun fromV1(root: JsonObject, raw: String, id: String, now: Instant, fileName: String?) = Character(
        id = id,
        name = resolveName(root.text("name"), fileName),
        description = root.text("description").orEmpty(),
        personality = root.text("personality").orEmpty(),
        scenario = root.text("scenario").orEmpty(),
        firstMessage = root.text("first_mes").orEmpty(),
        messageExamples = root.text("mes_example").orEmpty(),
        creatorNotes = root.text("creatorcomment")
            ?: root.text("creator_notes")?.replace("Creator's notes go here.", "").orEmpty(),
        tags = tagList(root["tags"]),
        creator = root.text("creator").orEmpty(),
        talkativeness = number(root["talkativeness"]) ?: DEFAULT_TALKATIVENESS,
        favorite = bool(root["fav"]),
        spec = CardSpec.V1,
        rawJson = raw,
        createdAt = now,
        updatedAt = now,
    )

    /** Pygmalion / Gradio notepad JSON (`char_name`, `char_persona`, ...). */
    private fun fromGradio(root: JsonObject, raw: String, id: String, now: Instant, fileName: String?) = Character(
        id = id,
        name = resolveName(root.text("char_name"), fileName),
        description = root.text("char_persona").orEmpty(),
        firstMessage = root.text("char_greeting").orEmpty(),
        messageExamples = root.text("example_dialogue").orEmpty(),
        scenario = root.text("world_scenario").orEmpty(),
        creatorNotes = root.text("creatorcomment")
            ?: root.text("creator_notes")?.replace("Creator's notes go here.", "").orEmpty(),
        tags = tagList(root["tags"]),
        creator = root.text("creator").orEmpty(),
        talkativeness = number(root["talkativeness"]) ?: DEFAULT_TALKATIVENESS,
        spec = CardSpec.V1,
        rawJson = raw,
        createdAt = now,
        updatedAt = now,
    )

    private fun resolveName(name: String?, fileName: String?): String {
        name?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val stem = fileName?.substringAfterLast('/')?.substringBeforeLast('.')?.trim()
        if (!stem.isNullOrEmpty()) return stem
        throw CardParseException("Card has no name")
    }

    /**
     * The card object ST would write for [character]: [Character.rawJson] with V1 top-level fields,
     * `spec`/`spec_version` = V2 and the V2 `data` fields set (`charaFormatData`).
     * [forExport] applies `unsetPrivateFields` (fav = false, no `chat`).
     */
    fun toCardObject(character: Character, forExport: Boolean): JsonObject {
        val base = character.rawJson?.let { runCatching { parseObject(it) }.getOrNull() } ?: JsonObject(emptyMap())
        val root = LinkedHashMap<String, JsonElement>(base)
        root.remove("json_data")

        val tags = JsonArray(character.tags.map(::JsonPrimitive))
        val fav = !forExport && character.favorite

        // Spec V1 fields
        root["name"] = JsonPrimitive(character.name)
        root["description"] = JsonPrimitive(character.description)
        root["personality"] = JsonPrimitive(character.personality)
        root["scenario"] = JsonPrimitive(character.scenario)
        root["first_mes"] = JsonPrimitive(character.firstMessage)
        root["mes_example"] = JsonPrimitive(character.messageExamples)
        // Old ST extension fields
        root["creatorcomment"] = JsonPrimitive(character.creatorNotes)
        root["avatar"] = JsonPrimitive("none")
        if (forExport) root.remove("chat")
        root["talkativeness"] = talkativeness(base["talkativeness"], character.talkativeness)
        root["fav"] = JsonPrimitive(fav)
        root["tags"] = tags

        // Spec V2 fields
        root["spec"] = JsonPrimitive(SPEC_V2)
        root["spec_version"] = JsonPrimitive("2.0")
        val baseData = base["data"] as? JsonObject ?: JsonObject(emptyMap())
        val data = LinkedHashMap<String, JsonElement>(baseData)
        data["name"] = JsonPrimitive(character.name)
        data["description"] = JsonPrimitive(character.description)
        data["personality"] = JsonPrimitive(character.personality)
        data["scenario"] = JsonPrimitive(character.scenario)
        data["first_mes"] = JsonPrimitive(character.firstMessage)
        data["mes_example"] = JsonPrimitive(character.messageExamples)
        data["creator_notes"] = JsonPrimitive(character.creatorNotes)
        data["system_prompt"] = JsonPrimitive(character.systemPrompt)
        data["post_history_instructions"] = JsonPrimitive(character.postHistoryInstructions)
        data["tags"] = tags
        data["creator"] = JsonPrimitive(character.creator)
        data["character_version"] = JsonPrimitive(character.characterVersion)
        data["alternate_greetings"] = JsonArray(character.alternateGreetings.map(::JsonPrimitive))
        // V3 fields ST keeps from the original card
        if (character.nickname != null) data["nickname"] = JsonPrimitive(character.nickname)
        if (character.groupOnlyGreetings.isNotEmpty() || "group_only_greetings" in data) {
            data["group_only_greetings"] = JsonArray(character.groupOnlyGreetings.map(::JsonPrimitive))
        }

        // ST extension fields to V2 object
        val baseExtensions = baseData["extensions"] as? JsonObject ?: JsonObject(emptyMap())
        val extensions = LinkedHashMap<String, JsonElement>(baseExtensions)
        extensions["talkativeness"] = talkativeness(baseExtensions["talkativeness"], character.talkativeness)
        extensions["fav"] = JsonPrimitive(fav)
        extensions["world"] = JsonPrimitive(character.linkedWorldId.orEmpty())
        val depth = LinkedHashMap<String, JsonElement>(baseExtensions["depth_prompt"] as? JsonObject ?: JsonObject(emptyMap()))
        depth["prompt"] = JsonPrimitive(character.depthPrompt.prompt)
        depth["depth"] = JsonPrimitive(character.depthPrompt.depth)
        depth["role"] = JsonPrimitive(character.depthPrompt.role.stName)
        extensions["depth_prompt"] = JsonObject(depth)
        data["extensions"] = JsonObject(extensions)
        root["data"] = JsonObject(data)

        if ("create_date" !in root) root["create_date"] = JsonPrimitive(character.createdAt.toString())
        return JsonObject(root)
    }

    /** Same card as V3: ST's `write()` copies the V2 JSON and only changes `spec`/`spec_version`. */
    fun asV3(card: JsonObject): JsonObject {
        val map = LinkedHashMap<String, JsonElement>(card)
        map["spec"] = JsonPrimitive(SPEC_V3)
        map["spec_version"] = JsonPrimitive("3.0")
        return JsonObject(map)
    }

    /** Keeps the original JSON value (and its type, e.g. ST's string "0.5") when it is unchanged. */
    private fun talkativeness(original: JsonElement?, value: Float): JsonElement {
        if (original != null && number(original) == value) return original
        val text = BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
        // ST's character form sends talkativeness as a string
        return if (original is JsonPrimitive && !original.isString) JsonPrimitive(text.toBigDecimal()) else JsonPrimitive(text)
    }

    // --- lenient readers (cards in the wild use strings, numbers and nulls interchangeably) ---

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    /** String value; numbers/booleans become their text; null/objects/arrays give null. */
    private fun JsonObject.text(key: String): String? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element is JsonNull) return null
        return element.content
    }

    private fun stringList(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content }
        is JsonNull, null -> emptyList()
        is JsonPrimitive -> if (element.isString) listOf(element.content) else emptyList()
        else -> emptyList()
    }

    private fun tagList(element: JsonElement?): List<String> = when (element) {
        is JsonPrimitive -> if (element.isString) {
            element.content.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }
        else -> stringList(element).map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun number(element: JsonElement?): Float? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        val value = primitive.doubleOrNull ?: primitive.content.trim().toDoubleOrNull() ?: return null
        return value.toFloat().takeIf { it.isFinite() }
    }

    private fun bool(element: JsonElement?): Boolean {
        val primitive = element as? JsonPrimitive ?: return false
        if (primitive is JsonNull) return false
        return primitive.booleanOrNull ?: (primitive.content == "true")
    }

    private fun role(element: JsonElement?): Role {
        val primitive = element as? JsonPrimitive ?: return Role.System
        if (primitive is JsonNull) return Role.System
        primitive.content.toIntOrNull()?.let { return Role.fromSt(it) }
        return Role.fromStName(primitive.content)
    }
}
