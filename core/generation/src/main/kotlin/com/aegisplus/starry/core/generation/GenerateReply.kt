package com.aegisplus.starry.core.generation

import com.aegisplus.starry.core.data.repository.CharacterRepository
import com.aegisplus.starry.core.data.repository.ChatRepository
import com.aegisplus.starry.core.data.repository.ConnectionRepository
import com.aegisplus.starry.core.data.repository.MessageRepository
import com.aegisplus.starry.core.data.repository.PersonaRepository
import com.aegisplus.starry.core.llm.GenerationRequest
import com.aegisplus.starry.core.llm.LlmClient
import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.StreamEvent
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.ConnectionProfile
import com.aegisplus.starry.core.model.GenerationType
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.Swipe
import com.aegisplus.starry.core.prompt.BuiltPrompt
import com.aegisplus.starry.core.prompt.PromptEngine
import com.aegisplus.starry.core.prompt.PromptRequest
import com.aegisplus.starry.core.prompt.ReasoningParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * One generation in a chat, following SillyTavern's `Generate(type)`:
 *
 * - [GenerationType.Normal]: saves the user's input (if any) as a message, then writes a new reply.
 * - [GenerationType.Regenerate]: deletes the last message when it is the character's, then writes
 *   a new reply.
 * - [GenerationType.Swipe]: writes a new swipe of the last character message (falls back to
 *   Normal when the last message is the user's, like ST `saveReply`).
 * - [GenerationType.Continue]: appends to the last message (whoever wrote it, like ST).
 * - [GenerationType.Impersonate]: writes as the user; the result is only returned in the state
 *   (for the composer), nothing is saved.
 *
 * The reply streams into an in-memory [GenerationState] passed to `onUpdate` and is saved about
 * every [SAVE_INTERVAL_MS] and when the generation finishes, fails or is cancelled (Stop).
 * Cancellation saves what was received, then rethrows.
 */
class GenerateReply @Inject constructor(
    private val chats: ChatRepository,
    private val messages: MessageRepository,
    private val characters: CharacterRepository,
    private val personas: PersonaRepository,
    private val connections: ConnectionRepository,
    private val llm: LlmClient,
    private val promptEngine: PromptEngine,
    private val clock: Clock,
) {
    /** Monotonic milliseconds; replaceable in tests. */
    internal var ticker: () -> Long = { System.nanoTime() / 1_000_000 }

    suspend operator fun invoke(
        chatId: String,
        type: GenerationType,
        userInput: String = "",
        onUpdate: (GenerationState) -> Unit = {},
    ): GenerationState {
        val base = GenerationState(chatId = chatId, type = type, startedAt = clock.instant())
        val setup = try {
            prepare(chatId, type, userInput)
        } catch (failure: GenerationFailure) {
            return base.copy(phase = GenerationPhase.Failed, error = failure.error).also(onUpdate)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return base.copy(phase = GenerationPhase.Failed, error = e.toGenerationError()).also(onUpdate)
        }
        return Run(setup, base.copy(characterName = setup.character.name, messageId = setup.targetId, swipeIndex = setup.targetSwipe), onUpdate).execute()
    }

    private suspend fun prepare(chatId: String, requested: GenerationType, userInput: String): Setup {
        val chat = chats.getChat(chatId) ?: throw GenerationFailure(GenerationError.ChatNotFound)
        val character = chat.characterId?.let { characters.observeCharacter(it).first() }
            ?: throw GenerationFailure(GenerationError.ChatNotFound)
        val persona = personas.defaultPersona.first()
        val profile = connections.activeProfile.first() ?: throw GenerationFailure(GenerationError.NoConnection)
        var history = messages.getMessages(chatId)
        var type = requested
        var targetId: Long? = null
        var targetSwipe: Int? = null
        var continued: ChatMessage? = null

        when (requested) {
            GenerationType.Normal -> if (userInput.isNotBlank()) {
                history = history + messages.appendUserMessage(chatId, persona.name, userInput)
            }
            GenerationType.Regenerate -> {
                val last = history.lastOrNull()
                if (last != null && last.role == MessageRole.Character) {
                    messages.deleteMessage(last.id)
                    history = history.dropLast(1)
                }
            }
            GenerationType.Swipe -> {
                val last = history.lastOrNull()
                if (last != null && last.role == MessageRole.Character) {
                    targetId = last.id
                    history = history.dropLast(1)
                } else {
                    type = GenerationType.Normal
                }
            }
            GenerationType.Continue -> {
                val last = history.lastOrNull() ?: throw GenerationFailure(GenerationError.NothingToContinue)
                targetId = last.id
                targetSwipe = last.activeSwipe
                continued = last
            }
            GenerationType.Impersonate, GenerationType.Quiet -> Unit
        }

        val connection = connections.connectionFor(profile)
        val request = PromptRequest(
            character = character,
            persona = persona,
            history = history,
            type = type,
            family = profile.provider.family,
            sampler = profile.sampler,
            model = profile.model,
            promptPreset = profile.promptPreset,
            instructTemplate = profile.instructTemplate,
            contextTemplate = profile.contextTemplate,
            systemPrompt = profile.systemPrompt,
            now = ZonedDateTime.now(clock),
            chatId = chatId,
        )
        val generationRequest = when (val built = promptEngine.build(request)) {
            is BuiltPrompt.Chat -> GenerationRequest.Chat(
                messages = built.messages,
                sampler = profile.sampler,
                userName = persona.name,
                charName = character.name,
            )
            is BuiltPrompt.Text -> GenerationRequest.Text(built.prompt, built.stop, profile.sampler)
        }
        return Setup(
            chatId = chatId,
            type = type,
            character = character,
            profile = profile,
            promptRequest = request,
            generationRequest = generationRequest,
            connection = connection,
            targetId = targetId,
            targetSwipe = targetSwipe,
            continued = continued,
        )
    }

    private class Setup(
        val chatId: String,
        val type: GenerationType,
        val character: Character,
        val profile: ConnectionProfile,
        val promptRequest: PromptRequest,
        val generationRequest: GenerationRequest,
        val connection: LlmConnection,
        /** Message being written into (Swipe/Continue); null = a new message is created. */
        val targetId: Long?,
        /** Swipe being written (Continue); null = a new swipe/message. */
        val targetSwipe: Int?,
        val continued: ChatMessage?,
    )

    /** Mutable bookkeeping of one run. */
    private inner class Run(
        private val setup: Setup,
        initial: GenerationState,
        private val onUpdate: (GenerationState) -> Unit,
    ) {
        private var state = initial
        private val content = StringBuilder()
        private val apiReasoning = StringBuilder()
        private var completionTokens: Int? = null
        private var messageId: Long? = setup.targetId
        private var swipeIndex: Int? = setup.targetSwipe
        private val genStarted: Instant = continuedGenStarted()
        private var reasoningStartTick: Long? = null
        private var reasoningEndTick: Long? = null
        private var lastUiTick: Long? = null
        private var lastSaveTick = ticker()
        private val isImpersonate = setup.type == GenerationType.Impersonate || setup.type == GenerationType.Quiet
        private val baseText = setup.continued?.text.orEmpty()
        private val baseSwipe: Swipe? = setup.continued?.let { it.swipes.getOrNull(it.activeSwipe) }

        suspend fun execute(): GenerationState {
            onUpdate(state)
            try {
                llm.stream(setup.connection, setup.generationRequest).collect { event ->
                    when (event) {
                        is StreamEvent.Text -> content.append(event.delta)
                        is StreamEvent.Reasoning -> apiReasoning.append(event.delta)
                        is StreamEvent.Usage -> event.completionTokens?.let { completionTokens = it }
                        is StreamEvent.Done -> Unit
                    }
                    val now = ticker()
                    val parsed = parse()
                    trackReasoningTime(parsed, now)
                    if (lastUiTick.let { it == null || now - it >= UI_INTERVAL_MS }) {
                        lastUiTick = now
                        publish(parsed, GenerationPhase.Running)
                    }
                    if (!isImpersonate && now - lastSaveTick >= SAVE_INTERVAL_MS) {
                        lastSaveTick = now
                        save(parsed.content, parsed.reasoning, final = false)
                        publish(parsed, GenerationPhase.Running)
                    }
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) { finish(GenerationPhase.Stopped, error = null) }
                throw e
            } catch (e: Exception) {
                return finish(GenerationPhase.Failed, e.toGenerationError())
            }
            return finish(GenerationPhase.Done, error = null)
        }

        private suspend fun finish(phase: GenerationPhase, error: GenerationError?): GenerationState {
            val parsed = parse()
            if (reasoningStartTick != null && reasoningEndTick == null) reasoningEndTick = ticker()
            val cleaned = runCatching { promptEngine.cleanReply(parsed.content, setup.promptRequest) }
                .getOrDefault(parsed.content.trim())
            val reasoning = parsed.reasoning
            val nothing = cleaned.isEmpty() && reasoning.isNullOrEmpty()
            var finalError = error
            var finalPhase = phase
            if (!isImpersonate) {
                if (nothing) {
                    discardEmptyTarget()
                    if (phase == GenerationPhase.Done) {
                        finalPhase = GenerationPhase.Failed
                        finalError = GenerationError.EmptyReply
                    }
                } else {
                    runCatching { save(cleaned, reasoning, final = true) }.onFailure {
                        if (finalError == null) {
                            finalPhase = GenerationPhase.Failed
                            finalError = it.toGenerationError()
                        }
                    }
                }
            }
            state = state.copy(
                phase = finalPhase,
                messageId = messageId,
                swipeIndex = swipeIndex,
                text = visibleText(cleaned),
                reasoning = reasoning,
                reasoningDurationMs = reasoningDuration(),
                isThinking = false,
                error = finalError,
            )
            onUpdate(state)
            return state
        }

        private fun parse(): Parsed {
            val parsed = ReasoningParser.parse(content.toString())
            val reasoning = apiReasoning.toString().ifEmpty { parsed.reasoning.orEmpty() }.ifEmpty { null }
            return Parsed(parsed.content, reasoning)
        }

        private fun trackReasoningTime(parsed: Parsed, now: Long) {
            if (reasoningStartTick == null && !parsed.reasoning.isNullOrEmpty()) reasoningStartTick = now
            if (reasoningStartTick != null && reasoningEndTick == null && parsed.content.isNotBlank()) reasoningEndTick = now
        }

        private fun reasoningDuration(): Long? {
            val start = reasoningStartTick ?: return null
            val end = reasoningEndTick ?: ticker()
            return (end - start).coerceAtLeast(0)
        }

        private fun visibleText(newContent: String) = if (setup.type == GenerationType.Continue) baseText + newContent else newContent

        private fun publish(parsed: Parsed, phase: GenerationPhase) {
            state = state.copy(
                phase = phase,
                messageId = messageId,
                swipeIndex = swipeIndex,
                text = visibleText(parsed.content),
                reasoning = parsed.reasoning,
                reasoningDurationMs = if (reasoningEndTick != null) reasoningDuration() else null,
                isThinking = !parsed.reasoning.isNullOrEmpty() && parsed.content.isBlank(),
            )
            onUpdate(state)
        }

        private fun swipeOf(text: String, reasoning: String?, final: Boolean) = Swipe(
            text = visibleText(text),
            reasoning = reasoning ?: if (setup.type == GenerationType.Continue) baseSwipe?.reasoning else null,
            reasoningDurationMs = if (reasoning != null) reasoningDuration() else baseSwipe?.reasoningDurationMs,
            genStarted = genStarted,
            genFinished = if (final) clock.instant() else null,
            api = setup.profile.provider.stSource,
            model = setup.profile.model.ifEmpty { null },
            tokenCount = completionTokens,
            infoJson = baseSwipe?.infoJson ?: "{}",
        )

        /** Writes the reply so far; creates the message / swipe on the first non-empty save. */
        private suspend fun save(text: String, reasoning: String?, final: Boolean) {
            if (text.isEmpty() && reasoning.isNullOrEmpty() && messageId == null) return
            val swipe = swipeOf(text, reasoning, final)
            val id = messageId
            val index = swipeIndex
            when {
                id == null -> {
                    val message = messages.appendMessage(
                        chatId = setup.chatId,
                        senderName = setup.character.name,
                        role = MessageRole.Character,
                        swipes = listOf(swipe),
                        characterId = setup.character.id,
                    )
                    messageId = message.id
                    swipeIndex = 0
                }
                index == null -> {
                    if (text.isEmpty() && reasoning.isNullOrEmpty()) return
                    swipeIndex = messages.addSwipe(id, swipe, activate = true)
                }
                else -> messages.updateSwipe(id, index, swipe, touch = final)
            }
        }

        /** Removes a message/swipe this run created when the reply ended up empty. */
        private suspend fun discardEmptyTarget() {
            val id = messageId ?: return
            when {
                setup.targetId == null -> {
                    messages.deleteMessage(id)
                    messageId = null
                    swipeIndex = null
                }
                setup.targetSwipe == null && swipeIndex != null -> {
                    messages.deleteSwipe(id, swipeIndex!!)
                    swipeIndex = null
                }
                // Continue with nothing new: restore the original text.
                setup.type == GenerationType.Continue && baseSwipe != null && swipeIndex != null ->
                    messages.updateSwipe(id, swipeIndex!!, baseSwipe, touch = false)
            }
        }

        /** ST keeps the time already spent on a message when continuing it. */
        private fun continuedGenStarted(): Instant {
            val now = clock.instant()
            val swipe = setup.continued?.let { it.swipes.getOrNull(it.activeSwipe) } ?: return now
            val started = swipe.genStarted ?: return now
            val finished = swipe.genFinished ?: return now
            return now.minus(Duration.between(started, finished))
        }
    }

    private data class Parsed(val content: String, val reasoning: String?)

    private class GenerationFailure(val error: GenerationError) : Exception()

    companion object {
        /** How often partial text is written to the database. */
        const val SAVE_INTERVAL_MS = 500L

        /** How often the in-memory state is published while streaming. */
        const val UI_INTERVAL_MS = 33L
    }
}

private fun Throwable.toGenerationError(): GenerationError = when (this) {
    is LlmException -> GenerationError.Llm(message ?: "Request failed", httpStatus)
    else -> GenerationError.Unexpected(message ?: this::class.java.simpleName)
}
