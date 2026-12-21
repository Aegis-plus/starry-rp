package com.aegisplus.starry.core.prompt.macro

/** Port of `MacroValueType` (argument type validation). */
internal enum class MacroArgType { STRING, INTEGER, NUMBER, BOOLEAN }

internal class MacroListSpec(val min: Int = 0, val max: Int? = null)

/** What a macro handler receives. Mirrors ST's `MacroExecutionContext`. */
internal class MacroExecutionContext(
    val name: String,
    val args: List<String>,
    val unnamedArgs: List<String>,
    val list: List<String>?,
    val flags: MacroFlags,
    val isScoped: Boolean,
    val raw: String,
    val globalOffset: Int,
    val env: MacroEnv,
    private val engine: MacroEngine,
) {
    fun arg(index: Int): String? = unnamedArgs.getOrNull(index)

    /** Evaluates [text] with the same environment, keeping global offsets stable (for `{{pick}}`). */
    fun resolve(text: String, offsetDelta: Int = 0): String =
        engine.evaluate(text, env, contextOffset = globalOffset + offsetDelta)

    fun trimContent(content: String): String = MacroEngine.trimScopedContent(content)
}

internal class MacroDefinition(
    val name: String,
    val aliases: List<String> = emptyList(),
    /** Types of the unnamed args; their count is maxArgs, the first [minArgs] are required. */
    val argTypes: List<List<MacroArgType>> = emptyList(),
    val minArgs: Int = argTypes.size,
    val list: MacroListSpec? = null,
    val strictArgs: Boolean = true,
    val delayArgResolution: Boolean = false,
    val handler: (MacroExecutionContext) -> String,
) {
    val maxArgs: Int get() = argTypes.size
}

/** Thrown for invalid calls; the engine then keeps the macro text untouched (like ST). */
internal class MacroRuntimeError(message: String) : RuntimeException(message)

/** Port of `MacroRegistry.js`: case-insensitive name and alias lookup. */
internal class MacroRegistry {
    private val macros = LinkedHashMap<String, MacroDefinition>()
    private val aliasOf = HashMap<String, String>()

    fun register(def: MacroDefinition) {
        macros[def.name.lowercase()] = def
        for (alias in def.aliases) {
            macros[alias.lowercase()] = def
            aliasOf[alias.lowercase()] = def.name
        }
    }

    fun has(name: String) = macros.containsKey(name.lowercase())

    fun get(name: String): MacroDefinition? = macros[name.lowercase()]

    /** The definition behind a name or alias (they share one object here). */
    fun getPrimary(name: String): MacroDefinition? = get(name)

    fun names(): Set<String> = macros.keys

    fun execute(call: MacroCall, def: MacroDefinition, engine: MacroEngine): String {
        val args = call.args
        if (!isArgsValid(def, args)) {
            if (def.strictArgs) throw MacroRuntimeError("Macro \"${def.name}\" called with ${args.size} unnamed arguments")
        }
        val unnamedCount = minOf(args.size, def.maxArgs)
        val unnamed = args.subList(0, unnamedCount)
        val list = if (def.list == null) null else if (args.size > def.maxArgs) args.subList(def.maxArgs, args.size) else emptyList()
        validateArgTypes(def, unnamed)
        val ctx = MacroExecutionContext(
            name = def.name,
            args = args,
            unnamedArgs = unnamed,
            list = list,
            flags = call.flags,
            isScoped = call.isScoped,
            raw = call.rawInner,
            globalOffset = call.globalOffset,
            env = call.env,
            engine = engine,
        )
        return def.handler(ctx)
    }

    private fun isArgsValid(def: MacroDefinition, args: List<String>): Boolean {
        val list = def.list ?: return args.size >= def.minArgs && args.size <= def.maxArgs
        if (args.size < def.minArgs + list.min) return false
        val listCount = maxOf(0, args.size - def.maxArgs)
        return list.max == null || listCount <= list.max
    }

    private fun validateArgTypes(def: MacroDefinition, unnamed: List<String>) {
        for (index in 0 until minOf(def.argTypes.size, unnamed.size)) {
            val value = unnamed[index]
            if (def.argTypes[index].none { isValueOfType(value, it) } && def.strictArgs) {
                throw MacroRuntimeError("Macro \"${def.name}\" argument ${index + 1} has the wrong type: \"$value\"")
            }
        }
    }

    private fun isValueOfType(value: String, type: MacroArgType): Boolean {
        val trimmed = value.trim()
        return when (type) {
            MacroArgType.STRING -> true
            MacroArgType.INTEGER -> Regex("^-?\\d+$").matches(trimmed)
            MacroArgType.NUMBER -> JsNumbers.toNumber(trimmed).isFinite()
            MacroArgType.BOOLEAN -> isTrueBoolean(trimmed) || isFalseBoolean(trimmed)
        }
    }
}

internal fun isTrueBoolean(arg: String?): Boolean = arg?.trim()?.lowercase() in setOf("on", "true", "1")

internal fun isFalseBoolean(arg: String?): Boolean = arg?.trim()?.lowercase() in setOf("off", "false", "0")

/** Port of `MacroFlags.js`. */
internal data class MacroFlags(
    val immediate: Boolean = false,
    val delayed: Boolean = false,
    val reevaluate: Boolean = false,
    val filter: Boolean = false,
    val closingBlock: Boolean = false,
    val preserveWhitespace: Boolean = false,
) {
    companion object {
        val EMPTY = MacroFlags()

        fun parse(symbols: List<String>): MacroFlags = MacroFlags(
            immediate = "!" in symbols,
            delayed = "?" in symbols,
            reevaluate = "~" in symbols,
            filter = ">" in symbols,
            closingBlock = "/" in symbols,
            preserveWhitespace = "#" in symbols,
        )
    }
}

/** A macro invocation found by the walker. */
internal class MacroCall(
    val name: String,
    val args: List<String>,
    val flags: MacroFlags,
    val isScoped: Boolean,
    val rawInner: String,
    val globalOffset: Int,
    val env: MacroEnv,
)
