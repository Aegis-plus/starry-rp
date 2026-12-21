package com.aegisplus.starry.feature.chat

/**
 * Display-time name substitution. Messages are stored raw (like SillyTavern); the chat shows
 * `{{char}}`/`{{user}}` (and ST's legacy `<BOT>`/`<USER>`/`<CHAR>`) replaced by the names.
 * Full macro support lives in core:prompt.
 */
internal object DisplayMacros {
    private val charMacro = Regex("""\{\{char\}\}|<BOT>|<CHAR>""", RegexOption.IGNORE_CASE)
    private val userMacro = Regex("""\{\{user\}\}|<USER>""", RegexOption.IGNORE_CASE)

    fun substitute(text: String, charName: String, userName: String): String {
        if (!text.contains("{{") && !text.contains('<')) return text
        return text
            .replace(charMacro) { charName }
            .replace(userMacro) { userName }
    }
}
