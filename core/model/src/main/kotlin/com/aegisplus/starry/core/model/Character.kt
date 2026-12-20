package com.aegisplus.starry.core.model

import java.time.Instant

/** Character Card spec the card was imported from. */
enum class CardSpec { V1, V2, V3 }

/** File format for exporting a character card. */
enum class CardExportFormat { Png, Json }

/**
 * A character, with the fields of Character Card V2/V3 that Starry edits.
 * Everything else from the original card is kept in [rawJson] so export is lossless.
 */
data class Character(
    val id: String,
    val name: String,
    val nickname: String? = null,
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    val firstMessage: String = "",
    val messageExamples: String = "",
    val creatorNotes: String = "",
    val systemPrompt: String = "",
    val postHistoryInstructions: String = "",
    val alternateGreetings: List<String> = emptyList(),
    val groupOnlyGreetings: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val creator: String = "",
    val characterVersion: String = "",
    val talkativeness: Float = 0.5f,
    val favorite: Boolean = false,
    val depthPrompt: DepthPrompt = DepthPrompt(),
    val linkedWorldId: String? = null,
    val avatarPath: String? = null,
    val spec: CardSpec = CardSpec.V2,
    val rawJson: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val lastChatAt: Instant? = null,
)

/** "Character's Note": text injected at a chat depth with a role. */
data class DepthPrompt(
    val prompt: String = "",
    val depth: Int = 4,
    val role: Role = Role.System,
)
