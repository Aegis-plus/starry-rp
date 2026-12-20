package com.aegisplus.starry.core.stformat

import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.Swipe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.ZoneId

/** A chat read from a SillyTavern `.jsonl` file. Message ids/chatId are placeholders (0 / ""). */
class ImportedChat(
    val userName: String,
    val characterName: String,
    /** `chat_metadata` JSON object, whole. */
    val metadataJson: String,
    val messages: List<ChatMessage>,
    /** Header `create_date` (older ST versions), or null. */
    val createdAt: Instant? = null,
)

/** The file is not a SillyTavern chat `.jsonl`. */
class ChatJsonlException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * F1 CONTRACT (owner: agent A). SillyTavern chat `.jsonl`: line 1 header
 * (`user_name`, `character_name`, `create_date`, `chat_metadata`), then one message per line
 * (`name`, `is_user`, `is_system`, `send_date`, `mes`, `extra`, `swipes`, `swipe_id`, `swipe_info`, ...).
 * Lossless: unknown fields come from `extraJson`/`infoJson`/`metadataJson`.
 *
 * How the ST message maps to [ChatMessage]:
 * - `mes` + message-level `send_date`/`gen_started`/`gen_finished`/`extra` = the active swipe
 *   (ST keeps them in sync with `swipe_info[swipe_id]`); other swipes read `swipe_info[i]`.
 * - [ChatMessage.extraJson] = `extra{}` whole. Message keys Starry has no field for (`title`,
 *   `force_avatar`, ...) are kept inside it under [RAW_KEY] and removed again on export.
 * - [Swipe.infoJson] = `swipe_info[i]` whole. Typed [Swipe] fields (reasoning, api, model,
 *   token count, gen times) are written back only when they differ from the stored JSON.
 * - `is_system` (hidden from the prompt) = [ChatMessage.hidden]; `extra.type == "narrator"` =
 *   [MessageRole.System].
 */
object ChatJsonl {
    /** Key inside [ChatMessage.extraJson] holding ST message fields Starry does not model. Keep it when editing extra. */
    const val RAW_KEY = "__starry_message"

    private const val FIELDS = "fields"
    private const val ACTIVE_SWIPE_TEXT = "swipe_text"
    private const val ORIGINAL_MES = "mes"
    private const val NARRATOR = "narrator"

    private val json = Json

    fun export(
        chat: Chat,
        userName: String,
        characterName: String,
        messages: List<ChatMessage>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val metadata = parseObjectOrNull(chat.metadataJson) ?: JsonObject(emptyMap())
        val header = JsonObject(
            linkedMapOf(
                "user_name" to JsonPrimitive(userName),
                "character_name" to JsonPrimitive(characterName),
                "create_date" to JsonPrimitive(StTimestamps.humanized(chat.createdAt, zone)),
                "chat_metadata" to metadata,
            ),
        )
        val lines = ArrayList<String>(messages.size + 1)
        lines += header.toString()
        messages.sortedBy { it.position }.forEach { lines += exportMessage(it, zone).toString() }
        return lines.joinToString("\n")
    }

    /** @throws ChatJsonlException when the header or a message line is not valid JSON. */
    fun import(jsonl: String, zone: ZoneId = ZoneId.systemDefault()): ImportedChat {
        val lines = jsonl.removePrefix("\uFEFF").lineSequence()
            .mapIndexed { index, line -> index + 1 to line.trim() }
            .filter { it.second.isNotEmpty() }
            .toList()
        if (lines.isEmpty()) throw ChatJsonlException("The chat file is empty")

        val header = parseLine(lines.first())
        if (header["user_name"] == null && header["name"] == null && header["chat_metadata"] == null) {
            throw ChatJsonlException("Not a SillyTavern chat file (missing header)")
        }
        val userName = header.text("user_name") ?: "User"
        val characterName = header.text("character_name").orEmpty()
        val metadata = header["chat_metadata"] as? JsonObject ?: JsonObject(emptyMap())

        val messages = lines.drop(1).mapIndexed { index, line ->
            importMessage(parseLine(line), index, userName, characterName, zone)
        }
        return ImportedChat(
            userName = userName,
            characterName = characterName,
            metadataJson = metadata.toString(),
            messages = messages,
            createdAt = StTimestamps.parse(header.text("create_date"), zone),
        )
    }

    // ---------------------------------------------------------------- import

    private fun parseLine(line: Pair<Int, String>): JsonObject {
        val element = try {
            json.parseToJsonElement(line.second)
        } catch (e: Exception) {
            throw ChatJsonlException("Line ${line.first} is not valid JSON", e)
        }
        return element as? JsonObject ?: throw ChatJsonlException("Line ${line.first} is not a JSON object")
    }

    private fun importMessage(
        obj: JsonObject,
        position: Int,
        userName: String,
        characterName: String,
        zone: ZoneId,
    ): ChatMessage {
        val isUser = obj.bool("is_user")
        val extra = obj["extra"] as? JsonObject ?: JsonObject(emptyMap())
        val role = when {
            isUser -> MessageRole.User
            extra.text("type") == NARRATOR -> MessageRole.System
            else -> MessageRole.Character
        }
        val mes = obj.text("mes").orEmpty()
        val swipesArray = obj["swipes"] as? JsonArray
        val swipeTexts = swipesArray?.takeIf { it.isNotEmpty() }
            ?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content.orEmpty() }
            ?: listOf(mes)
        val active = (obj["swipe_id"] as? JsonPrimitive)?.doubleOrNull?.toInt()
            ?.takeIf { it in swipeTexts.indices } ?: 0
        val infos = obj["swipe_info"] as? JsonArray

        val swipes = swipeTexts.mapIndexed { i, text ->
            val info = infos?.getOrNull(i) as? JsonObject
            if (i == active) {
                SwipeFields.read(extra, obj["gen_started"], obj["gen_finished"], zone)
                    .toSwipe(text = mes, infoJson = info?.toString() ?: "{}")
            } else {
                SwipeFields.read(info?.get("extra") as? JsonObject, info?.get("gen_started"), info?.get("gen_finished"), zone)
                    .toSwipe(text = text, infoJson = info?.toString() ?: "{}")
            }
        }

        // Everything else, in the original key order; big values are placeholders filled on export
        val fields = LinkedHashMap<String, JsonElement>(obj)
        if ("mes" in fields) fields["mes"] = JsonNull
        if ("extra" in fields) fields["extra"] = JsonNull
        if ("swipe_info" in fields) fields["swipe_info"] = JsonNull
        if ("swipes" in fields) fields["swipes"] = JsonPrimitive(swipesArray?.size ?: 0)
        val stash = linkedMapOf<String, JsonElement>(FIELDS to JsonObject(fields))
        val originalActiveText = swipesArray?.getOrNull(active)?.let { (it as? JsonPrimitive)?.content }
        if (swipesArray != null && originalActiveText != mes) {
            stash[ACTIVE_SWIPE_TEXT] = swipesArray[active]
            stash[ORIGINAL_MES] = JsonPrimitive(mes)
        }
        val extraWithStash = LinkedHashMap<String, JsonElement>(extra)
        extraWithStash[RAW_KEY] = JsonObject(stash)

        return ChatMessage(
            id = 0,
            chatId = "",
            position = position,
            senderName = obj.text("name") ?: if (isUser) userName else characterName,
            role = role,
            swipes = swipes,
            activeSwipe = active,
            hidden = obj.bool("is_system"),
            sendDate = StTimestamps.parse(obj.text("send_date"), zone) ?: Instant.EPOCH,
            extraJson = JsonObject(extraWithStash).toString(),
        )
    }

    // ---------------------------------------------------------------- export

    private fun exportMessage(message: ChatMessage, zone: ZoneId): JsonObject {
        val extraIn = parseObjectOrNull(message.extraJson) ?: JsonObject(emptyMap())
        val stash = extraIn[RAW_KEY] as? JsonObject
        val original = stash?.get(FIELDS) as? JsonObject
        val extra = LinkedHashMap<String, JsonElement>(extraIn).apply { remove(RAW_KEY) }
        val swipes = message.swipes.ifEmpty { listOf(Swipe(text = "")) }
        val activeIndex = message.activeSwipe.coerceIn(swipes.indices)
        val active = swipes[activeIndex]
        val isUser = message.role == MessageRole.User

        val out = LinkedHashMap<String, JsonElement>()
        if (original != null) out.putAll(original)

        out["name"] = JsonPrimitive(message.senderName)
        out["is_user"] = JsonPrimitive(isUser)
        if (original == null || "is_system" in original || message.hidden) out["is_system"] = JsonPrimitive(message.hidden)
        val sendDate = out["send_date"]
        if (sendDate == null || StTimestamps.parse((sendDate as? JsonPrimitive)?.content, zone) ?: Instant.EPOCH != message.sendDate) {
            out["send_date"] = JsonPrimitive(StTimestamps.toIso(message.sendDate))
        }
        out["mes"] = JsonPrimitive(active.text)
        if (message.role == MessageRole.System && extra["type"] == null) extra["type"] = JsonPrimitive(NARRATOR)

        // Message level = active swipe
        val activeChanged = SwipeFields.of(active) != SwipeFields.read(extra, out["gen_started"], out["gen_finished"], zone)
        if (activeChanged) SwipeFields.of(active).writeTo(out, extra)
        if (original == null || "extra" in original || extra.isNotEmpty()) out["extra"] = JsonObject(extra)

        val originalSwipeCount = (original?.get("swipes") as? JsonPrimitive)?.content?.toIntOrNull()
        val writeSwipes = when {
            original != null -> "swipes" in original || swipes.size > 1
            else -> !isUser || swipes.size > 1
        }
        if (writeSwipes) {
            out["swipe_id"] = JsonPrimitive(activeIndex)
            val originalActiveText = (stash?.get(ACTIVE_SWIPE_TEXT) as? JsonPrimitive)
                ?.takeIf { (stash[ORIGINAL_MES] as? JsonPrimitive)?.content == active.text }
            out["swipes"] = JsonArray(
                swipes.mapIndexed { i, swipe ->
                    if (i == activeIndex && originalActiveText != null) originalActiveText else JsonPrimitive(swipe.text)
                },
            )
            val writeInfo = original == null || "swipe_info" in original || originalSwipeCount != swipes.size
            if (writeInfo) {
                out["swipe_info"] = JsonArray(
                    swipes.mapIndexed { i, swipe ->
                        exportSwipeInfo(swipe, isActive = i == activeIndex, activeChanged, out, extra, zone)
                    },
                )
            }
        } else {
            out.remove("swipe_id")
            out.remove("swipes")
            out.remove("swipe_info")
        }
        // Drop placeholders that were never filled (e.g. a message that had no "extra")
        out.entries.removeAll { (key, value) -> value is JsonNull && key in setOf("mes", "extra", "swipe_info") }
        return JsonObject(out)
    }

    private fun exportSwipeInfo(
        swipe: Swipe,
        isActive: Boolean,
        activeChanged: Boolean,
        message: Map<String, JsonElement>,
        messageExtra: Map<String, JsonElement>,
        zone: ZoneId,
    ): JsonObject {
        val info = parseObjectOrNull(swipe.infoJson)
        if (info == null || info.isEmpty()) {
            // New swipe: shape of ST's swipe_info entries
            val fields = SwipeFields.of(swipe)
            val out = linkedMapOf<String, JsonElement>("send_date" to (message["send_date"] ?: JsonNull))
            val extra = LinkedHashMap<String, JsonElement>(if (isActive) messageExtra else emptyMap())
            fields.writeTo(out, extra)
            out["extra"] = JsonObject(extra)
            return JsonObject(out)
        }
        val out = LinkedHashMap<String, JsonElement>(info)
        val extra = LinkedHashMap<String, JsonElement>(info["extra"] as? JsonObject ?: JsonObject(emptyMap()))
        val changed = if (isActive) {
            activeChanged
        } else {
            SwipeFields.of(swipe) != SwipeFields.read(extra, out["gen_started"], out["gen_finished"], zone)
        }
        if (changed) {
            SwipeFields.of(swipe).writeTo(out, extra)
            out["extra"] = JsonObject(extra)
        }
        return JsonObject(out)
    }

    // ---------------------------------------------------------------- helpers

    private fun parseObjectOrNull(text: String?): JsonObject? =
        text?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }

    private fun JsonObject.text(key: String): String? {
        val element = this[key] as? JsonPrimitive ?: return null
        if (element is JsonNull) return null
        return element.content
    }

    private fun JsonObject.bool(key: String): Boolean {
        val element = this[key] as? JsonPrimitive ?: return false
        if (element is JsonNull) return false
        return element.booleanOrNull ?: (element.content == "true")
    }
}

/** The [Swipe] fields that live in ST's message/`swipe_info` JSON. */
private data class SwipeFields(
    val reasoning: String?,
    val reasoningDurationMs: Long?,
    val genStarted: Instant?,
    val genFinished: Instant?,
    val api: String?,
    val model: String?,
    val tokenCount: Int?,
) {
    fun toSwipe(text: String, infoJson: String) = Swipe(
        text = text,
        reasoning = reasoning,
        reasoningDurationMs = reasoningDurationMs,
        genStarted = genStarted,
        genFinished = genFinished,
        api = api,
        model = model,
        tokenCount = tokenCount,
        infoJson = infoJson,
    )

    /** Writes the fields into a message or `swipe_info` object and its `extra`. Null removes the key (keeps an explicit JSON null). */
    fun writeTo(target: MutableMap<String, JsonElement>, extra: MutableMap<String, JsonElement>) {
        target.put("gen_started", genStarted?.let { JsonPrimitive(StTimestamps.toIso(it)) })
        target.put("gen_finished", genFinished?.let { JsonPrimitive(StTimestamps.toIso(it)) })
        extra.put("api", api?.let(::JsonPrimitive))
        extra.put("model", model?.let(::JsonPrimitive))
        extra.put("reasoning", reasoning?.let(::JsonPrimitive))
        extra.put("reasoning_duration", reasoningDurationMs?.let(::JsonPrimitive))
        extra.put("token_count", tokenCount?.let(::JsonPrimitive))
    }

    private fun MutableMap<String, JsonElement>.put(key: String, value: JsonElement?) {
        when {
            value != null -> this[key] = value
            this[key] is JsonNull -> Unit
            else -> remove(key)
        }
    }

    companion object {
        fun of(swipe: Swipe) = SwipeFields(
            reasoning = swipe.reasoning,
            reasoningDurationMs = swipe.reasoningDurationMs,
            genStarted = swipe.genStarted,
            genFinished = swipe.genFinished,
            api = swipe.api,
            model = swipe.model,
            tokenCount = swipe.tokenCount,
        )

        fun read(extra: Map<String, JsonElement>?, genStarted: JsonElement?, genFinished: JsonElement?, zone: ZoneId) =
            SwipeFields(
                reasoning = extra?.string("reasoning"),
                reasoningDurationMs = extra?.number("reasoning_duration")?.toLong(),
                genStarted = time(genStarted, zone),
                genFinished = time(genFinished, zone),
                api = extra?.string("api"),
                model = extra?.string("model"),
                tokenCount = extra?.number("token_count")?.toInt(),
            )

        private fun time(element: JsonElement?, zone: ZoneId): Instant? {
            val primitive = element as? JsonPrimitive ?: return null
            if (primitive is JsonNull) return null
            return StTimestamps.parse(primitive.content, zone)
        }

        private fun Map<String, JsonElement>.string(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

        private fun Map<String, JsonElement>.number(key: String): Double? =
            (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }
    }
}
