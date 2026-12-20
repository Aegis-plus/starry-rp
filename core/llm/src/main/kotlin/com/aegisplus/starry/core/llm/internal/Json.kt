package com.aegisplus.starry.core.llm.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

internal val LlmJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
}

internal fun parseJsonOrNull(text: String): JsonElement? =
    runCatching { LlmJson.parseToJsonElement(text) }.getOrNull()

internal val JsonElement?.obj: JsonObject? get() = this as? JsonObject
internal val JsonElement?.arr: JsonArray? get() = this as? JsonArray

/** String value of a primitive (not of JSON null). */
internal val JsonElement?.str: String?
    get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content

internal val JsonElement?.int: Int? get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull
internal val JsonElement?.double: Double? get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
internal val JsonElement?.bool: Boolean? get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.booleanOrNull

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal operator fun JsonElement?.get(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

/**
 * Puts a JS-style number: whole values are written without a fraction (`1` not `1.0`),
 * like `JSON.stringify` does, so request bodies look the same as SillyTavern's.
 */
internal fun JsonObjectBuilder.putNumber(key: String, value: Double) {
    if (value.isFinite() && value == Math.rint(value) && kotlin.math.abs(value) < 1e15) {
        put(key, value.toLong())
    } else {
        put(key, value)
    }
}

internal fun jsNumber(value: Double): JsonPrimitive =
    if (value.isFinite() && value == Math.rint(value) && kotlin.math.abs(value) < 1e15) {
        JsonPrimitive(value.toLong())
    } else {
        JsonPrimitive(value)
    }
