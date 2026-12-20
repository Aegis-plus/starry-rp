package com.aegisplus.starry.core.model

/** Where a persona description goes in the prompt (SillyTavern `persona_description_position`). */
enum class PersonaPosition(val stValue: Int) {
    InPrompt(0),
    AuthorsNoteTop(2),
    AuthorsNoteBottom(3),
    AtDepth(4),
    None(9),
    ;

    companion object {
        fun fromSt(value: Int) = entries.firstOrNull { it.stValue == value } ?: InPrompt
    }
}

/** The user's identity in a chat: name, avatar and description. */
data class Persona(
    val id: String,
    val name: String,
    val description: String = "",
    val position: PersonaPosition = PersonaPosition.InPrompt,
    val depth: Int = 2,
    val role: Role = Role.System,
    val avatarPath: String? = null,
    val worldId: String? = null,
    val isDefault: Boolean = false,
)
