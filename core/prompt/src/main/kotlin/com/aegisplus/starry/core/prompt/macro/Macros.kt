package com.aegisplus.starry.core.prompt.macro

/**
 * Entry point equivalent to ST's `substituteParams(content, options)` with the new macro engine.
 * One instance per prompt build: it holds the names, card fields and [MacroState].
 */
internal class Macros(
    val names: MacroNames,
    /** Card fields with `replaceCharacterCard = true`; null when there is no character. */
    private val cardFields: CharacterFields?,
    val state: MacroState,
    val model: String,
) {
    /**
     * @param replaceCharacterCard false for `baseChatReplace` (card macros resolve to "")
     * @param original value for `{{original}}`; substituted once
     */
    fun substitute(
        content: String?,
        replaceCharacterCard: Boolean = true,
        original: String? = null,
        nameUserOverride: String? = null,
        nameCharOverride: String? = null,
        dynamicMacros: Map<String, DynamicMacro> = emptyMap(),
        postProcess: (String) -> String = { it },
    ): String {
        if (content.isNullOrEmpty()) return ""
        var originalUsed = false
        val env = MacroEnv(
            content = content,
            names = names.copy(
                user = nameUserOverride ?: names.user,
                char = nameCharOverride ?: names.char,
            ),
            character = if (replaceCharacterCard) cardFields else null,
            model = model,
            original = original?.let {
                {
                    if (originalUsed) {
                        ""
                    } else {
                        originalUsed = true
                        it
                    }
                }
            },
            postProcess = postProcess,
            dynamicMacros = dynamicMacros.mapKeys { it.key.lowercase() },
            state = state,
        )
        return ENGINE.evaluate(content, env)
    }

    /** ST `baseChatReplace`: macros without card fields, then strip `\r`. */
    fun baseChatReplace(value: String?): String {
        if (value.isNullOrEmpty()) return value.orEmpty()
        return substitute(value, replaceCharacterCard = false).replace("\r", "")
    }

    companion object {
        val REGISTRY: MacroRegistry = MacroRegistry().also { MacroDefinitions.registerAll(it) }
        val ENGINE = MacroEngine(REGISTRY)
    }
}
