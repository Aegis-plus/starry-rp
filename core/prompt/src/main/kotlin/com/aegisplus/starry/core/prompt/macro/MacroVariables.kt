package com.aegisplus.starry.core.prompt.macro

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * A variable scope (chat-local `chat_metadata.variables` or global), with the semantics of
 * `public/scripts/variables.js`: values are strings or numbers ([Double]).
 */
class MacroVariables(initial: Map<String, Any> = emptyMap()) {
    private val values = LinkedHashMap<String, Any>(initial)

    /** Snapshot of the current values (String or Double), e.g. to persist after a build. */
    fun snapshot(): Map<String, Any> = LinkedHashMap(values)

    internal fun has(name: String) = values.containsKey(name)

    internal fun del(name: String) {
        values.remove(name)
    }

    /** `getLocalVariable`: numeric strings come back as numbers. */
    internal fun get(name: String, index: String? = null): Any {
        var v: Any? = values[name]
        if (index != null) v = readIndex(v, index)
        return normalizeRead(v)
    }

    internal fun set(name: String, value: Any, index: String? = null): Any {
        require(name.isNotEmpty()) { "Variable name cannot be empty or undefined." }
        if (index == null) {
            values[name] = value
            return value
        }
        runCatching {
            val current = (values[name] as? String)?.let { Json.parseToJsonElement(it) }
            val numIndex = JsNumbers.toNumber(index)
            val element = if (value is Double) JsonPrimitive(value) else JsonPrimitive(value.toString())
            val updated: JsonElement = if (numIndex.isNaN()) {
                val obj = (current as? JsonObject)?.toMutableMap() ?: mutableMapOf()
                obj[index] = element
                JsonObject(obj)
            } else {
                val list = (current as? JsonArray)?.toMutableList() ?: mutableListOf()
                val at = numIndex.toInt()
                while (list.size <= at) list += kotlinx.serialization.json.JsonNull
                list[at] = element
                JsonArray(list)
            }
            values[name] = updated.toString()
        }
        return value
    }

    internal fun add(name: String, value: Any): Any {
        val current: Any = get(name).let { if (isFalsy(it)) 0.0 else it }
        // Arrays stored as JSON get the value appended.
        if (current is String) {
            val parsed = runCatching { Json.parseToJsonElement(current) }.getOrNull()
            if (parsed is JsonArray) {
                val updated = buildJsonArray {
                    parsed.forEach { add(it) }
                    add(if (value is Double) JsonPrimitive(value) else JsonPrimitive(value.toString()))
                }
                set(name, updated.toString())
                return updated.toString()
            }
        }
        val increment = if (value is Double) value else JsNumbers.toNumber(value.toString())
        val currentNumber = if (current is Double) current else JsNumbers.toNumber(current.toString())
        if (increment.isNaN() || currentNumber.isNaN()) {
            val str = (if (isFalsy(current)) "" else stringify(current)) + stringify(value)
            set(name, str)
            return str
        }
        val newValue = currentNumber + increment
        if (newValue.isNaN()) return ""
        set(name, newValue)
        return newValue
    }

    internal fun inc(name: String) = add(name, 1.0)

    internal fun dec(name: String) = add(name, -1.0)

    private fun readIndex(v: Any?, index: String): Any? = runCatching {
        val parsed = Json.parseToJsonElement(v.toString())
        val numIndex = JsNumbers.toNumber(index)
        val element = when {
            numIndex.isNaN() -> (parsed as? JsonObject)?.get(index)
            parsed is JsonArray -> parsed.getOrNull(numIndex.toInt())
            else -> (parsed as? JsonObject)?.get(index)
        }
        when (element) {
            null, is kotlinx.serialization.json.JsonNull -> null
            is JsonPrimitive -> if (element.isString) element.content else element.doubleOrNull ?: element.content
            else -> element.toString()
        }
    }.getOrDefault(v)

    companion object {
        internal fun stringify(v: Any?): String = when (v) {
            null -> ""
            is Double -> JsNumbers.toString(v)
            else -> v.toString()
        }

        internal fun isFalsy(v: Any?): Boolean = when (v) {
            null -> true
            is Double -> v == 0.0 || v.isNaN()
            is String -> v.isEmpty()
            else -> false
        }

        private fun normalizeRead(v: Any?): Any = when (v) {
            null -> ""
            is Double -> v
            is String -> if (v.trim { isJsWhitespace(it) } == "" || JsNumbers.toNumber(v).isNaN()) v else JsNumbers.toNumber(v)
            else -> v.toString().let { s -> if (JsNumbers.toNumber(s).isNaN()) s else JsNumbers.toNumber(s) }
        }

        @Suppress("unused")
        private fun JsonElement.asNumber() = jsonPrimitive.doubleOrNull
    }
}
