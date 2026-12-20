package com.aegisplus.starry.core.generation

import com.aegisplus.starry.core.model.GenerationType
import java.time.Instant

enum class GenerationPhase { Running, Done, Stopped, Failed }

/** Why a generation failed. The UI turns these into localized text. */
sealed interface GenerationError {
    /** No connection profile is set up. */
    data object NoConnection : GenerationError

    data object ChatNotFound : GenerationError

    /** Continue was requested on an empty chat. */
    data object NothingToContinue : GenerationError

    /** The model returned nothing. */
    data object EmptyReply : GenerationError

    /** The API call failed; [message] is user-readable and never contains the API key. */
    data class Llm(val message: String, val httpStatus: Int? = null) : GenerationError

    data class Unexpected(val message: String) : GenerationError
}

/**
 * Live state of the generation running (or just finished) in one chat.
 *
 * How the UI should draw it:
 * - [messageId] set: the reply is being written into that message. [swipeIndex] is the swipe
 *   being written; when it is null or equal to the message's swipe count, it is a new swipe that
 *   is not in the database yet. [text] replaces the swipe's text (for Continue it is the whole
 *   text, old part included).
 * - [messageId] null (Normal/Regenerate before the first token is saved): draw a pending
 *   character bubble at the end of the chat.
 * - [GenerationType.Impersonate]: nothing is saved; [text] is meant for the composer.
 */
data class GenerationState(
    val chatId: String,
    val type: GenerationType,
    val phase: GenerationPhase = GenerationPhase.Running,
    val characterName: String = "",
    val messageId: Long? = null,
    val swipeIndex: Int? = null,
    val text: String = "",
    val reasoning: String? = null,
    val reasoningDurationMs: Long? = null,
    /** True while the model is still producing reasoning and no visible text yet. */
    val isThinking: Boolean = false,
    val error: GenerationError? = null,
    val startedAt: Instant? = null,
) {
    val isRunning: Boolean get() = phase == GenerationPhase.Running
}

/** One-off results, e.g. for the "reply ready" notification. */
sealed interface GenerationEvent {
    val state: GenerationState

    data class Finished(override val state: GenerationState) : GenerationEvent

    data class Failed(override val state: GenerationState) : GenerationEvent
}
