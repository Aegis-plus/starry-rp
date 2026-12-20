package com.aegisplus.starry.core.model

/**
 * Prompt role. SillyTavern stores it as an int (0 system, 1 user, 2 assistant)
 * in World Info entries, Author's Note and depth prompts.
 */
enum class Role(val stValue: Int, val stName: String) {
    System(0, "system"),
    User(1, "user"),
    Assistant(2, "assistant"),
    ;

    companion object {
        fun fromSt(value: Int): Role = entries.firstOrNull { it.stValue == value } ?: System
        fun fromStName(name: String?): Role =
            entries.firstOrNull { it.stName.equals(name, ignoreCase = true) } ?: System
    }
}
