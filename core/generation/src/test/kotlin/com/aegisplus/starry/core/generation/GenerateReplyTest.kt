package com.aegisplus.starry.core.generation

import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.StreamEvent
import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ConnectionProfile
import com.aegisplus.starry.core.model.GenerationType
import com.aegisplus.starry.core.model.MessageRole
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.time.Clock
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GenerateReplyTest {
    private val chat = Chat(id = "chat-1", title = "t", characterId = "char-1", createdAt = T0, updatedAt = T0)
    private val profile = ConnectionProfile(id = "c", name = "OR", provider = ApiProvider.OpenRouter, model = "model-x")
    private val messages = FakeMessageRepository()
    private val connections = FakeConnectionRepository(profile)
    private val llm = FakeLlmClient()
    private val engine = FakePromptEngine()
    private var tick = 0L
    private val updates = mutableListOf<GenerationState>()

    private val generate = GenerateReply(
        chats = FakeChatRepository(chat),
        messages = messages,
        characters = FakeCharacterRepository(character()),
        personas = FakePersonaRepository(),
        connections = connections,
        llm = llm,
        promptEngine = engine,
        clock = Clock.fixed(T0, ZoneOffset.UTC),
    ).also { it.ticker = { tick } }

    private suspend fun run(type: GenerationType, input: String = "") =
        generate("chat-1", type, input) { updates += it }

    @Test
    fun normalSavesUserMessageThenReply() = runTest {
        messages.seed("chat-1", MessageRole.Character, "Welcome")
        llm.events = listOf(StreamEvent.Text("  Hi "), StreamEvent.Text("there "), StreamEvent.Done("stop"))

        val final = run(GenerationType.Normal, "Hello!")

        assertEquals(GenerationPhase.Done, final.phase)
        val list = messages.messages.value
        assertEquals(listOf("Welcome", "Hello!", "Hi there"), list.map { it.text })
        assertEquals(MessageRole.User, list[1].role)
        assertEquals("Alex", list[1].senderName)
        val reply = list[2]
        assertEquals(MessageRole.Character, reply.role)
        assertEquals("Seraphina", reply.senderName)
        assertEquals("char-1", reply.characterId)
        val swipe = reply.swipes.single()
        assertEquals("openrouter", swipe.api)
        assertEquals("model-x", swipe.model)
        assertEquals(T0, swipe.genStarted)
        assertNotNull(swipe.genFinished)
        assertEquals(reply.id, final.messageId)
        assertEquals("Hi there", final.text)
        // The prompt saw the user message.
        assertEquals(listOf("Welcome", "Hello!"), engine.requests.single().history.map { it.text })
        assertEquals(GenerationType.Normal, engine.requests.single().type)
    }

    @Test
    fun normalWithBlankInputDoesNotAddUserMessage() = runTest {
        messages.seed("chat-1", MessageRole.User, "Hi")
        run(GenerationType.Normal, "   ")
        assertEquals(listOf("Hi", "Hello"), messages.messages.value.map { it.text })
    }

    @Test
    fun regenerateReplacesLastCharacterMessage() = runTest {
        messages.seed("chat-1", MessageRole.User, "Hi")
        messages.seed("chat-1", MessageRole.Character, "Old reply", "Older")
        llm.events = listOf(StreamEvent.Text("New reply"))

        run(GenerationType.Regenerate)

        val list = messages.messages.value
        assertEquals(listOf("Hi", "New reply"), list.map { it.text })
        assertEquals(1, list[1].swipes.size)
        assertEquals(listOf("Hi"), engine.requests.single().history.map { it.text })
    }

    @Test
    fun swipeAddsNewActiveSwipeAndHidesMessageFromPrompt() = runTest {
        messages.seed("chat-1", MessageRole.User, "Hi")
        val last = messages.seed("chat-1", MessageRole.Character, "First")
        llm.events = listOf(StreamEvent.Text("Second"))

        val final = run(GenerationType.Swipe)

        val message = messages.messages.value.last()
        assertEquals(last.id, message.id)
        assertEquals(listOf("First", "Second"), message.swipes.map { it.text })
        assertEquals(1, message.activeSwipe)
        assertEquals(1, final.swipeIndex)
        assertEquals(listOf("Hi"), engine.requests.single().history.map { it.text })
        assertEquals(GenerationType.Swipe, engine.requests.single().type)
    }

    @Test
    fun swipeOnUserMessageFallsBackToNormal() = runTest {
        messages.seed("chat-1", MessageRole.User, "Hi")
        run(GenerationType.Swipe)
        assertEquals(listOf("Hi", "Hello"), messages.messages.value.map { it.text })
        assertEquals(GenerationType.Normal, engine.requests.single().type)
    }

    @Test
    fun continueAppendsToLastMessage() = runTest {
        messages.seed("chat-1", MessageRole.User, "Hi")
        messages.seed("chat-1", MessageRole.Character, "She smiles", "Alt", active = 0)
        llm.events = listOf(StreamEvent.Text(" and waves."))

        val final = run(GenerationType.Continue)

        val message = messages.messages.value.last()
        assertEquals("She smiles and waves.", message.text)
        assertEquals("Alt", message.swipes[1].text)
        assertEquals("She smiles and waves.", final.text)
        assertEquals(listOf("Hi", "She smiles"), engine.requests.single().history.map { it.text })
    }

    @Test
    fun continueOnEmptyChatFails() = runTest {
        val final = run(GenerationType.Continue)
        assertEquals(GenerationPhase.Failed, final.phase)
        assertEquals(GenerationError.NothingToContinue, final.error)
    }

    @Test
    fun impersonateReturnsTextWithoutSaving() = runTest {
        messages.seed("chat-1", MessageRole.Character, "Welcome")
        llm.events = listOf(StreamEvent.Text(" I look around. "))

        val final = run(GenerationType.Impersonate)

        assertEquals(GenerationPhase.Done, final.phase)
        assertEquals("I look around.", final.text)
        assertEquals(1, messages.messages.value.size)
        assertTrue(messages.swipeWrites.isEmpty())
    }

    @Test
    fun reasoningFieldIsSavedWithDuration() = runTest {
        llm.events = listOf(
            StreamEvent.Reasoning("Let me think"),
            StreamEvent.Reasoning("..."),
            StreamEvent.Text("Answer"),
            StreamEvent.Done("stop"),
        )
        llm.beforeEach = { tick += 100 }

        val final = run(GenerationType.Normal)

        val swipe = messages.messages.value.single().swipes.single()
        assertEquals("Let me think...", swipe.reasoning)
        assertEquals(200L, swipe.reasoningDurationMs)
        assertEquals("Answer", swipe.text)
        assertEquals(200L, final.reasoningDurationMs)
        assertTrue(updates.any { it.isThinking })
        assertTrue(!final.isThinking)
    }

    @Test
    fun partialTextIsSavedPeriodically() = runTest {
        llm.events = (1..6).map { StreamEvent.Text("w$it ") }
        llm.beforeEach = { tick += 300 }

        run(GenerationType.Normal)

        // Created at the first save, then updated; the last write is final.
        val writes = messages.swipeWrites
        assertTrue(writes.size >= 2, "expected partial saves, got $writes")
        assertTrue(writes.dropLast(1).all { it.second.genFinished == null })
        assertNotNull(writes.last().second.genFinished)
        assertEquals("w1 w2 w3 w4 w5 w6", messages.messages.value.single().text)
    }

    @Test
    fun llmErrorKeepsPartialTextAndReportsMessage() = runTest {
        llm.events = listOf(StreamEvent.Text("Partial"))
        llm.error = LlmException("Rate limited", httpStatus = 429)

        val final = run(GenerationType.Normal)

        assertEquals(GenerationPhase.Failed, final.phase)
        assertEquals(GenerationError.Llm("Rate limited", 429), final.error)
        assertEquals("Partial", messages.messages.value.single().text)
    }

    @Test
    fun noConnectionFailsBeforeSavingAnything() = runTest {
        connections.profile = null
        val final = run(GenerationType.Normal, "Hello")
        assertEquals(GenerationError.NoConnection, final.error)
        assertTrue(messages.messages.value.isEmpty())
    }

    @Test
    fun emptyReplyFailsAndLeavesNoMessage() = runTest {
        llm.events = listOf(StreamEvent.Text("   "), StreamEvent.Done("stop"))
        val final = run(GenerationType.Normal)
        assertEquals(GenerationError.EmptyReply, final.error)
        assertTrue(messages.messages.value.isEmpty())
    }

    @Test
    fun emptySwipeIsDiscarded() = runTest {
        messages.seed("chat-1", MessageRole.Character, "First")
        llm.events = listOf(StreamEvent.Done("stop"))
        run(GenerationType.Swipe)
        assertEquals(listOf("First"), messages.messages.value.single().swipes.map { it.text })
    }

    @Test
    fun cancellingKeepsWhatWasReceived() = runTest(UnconfinedTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        llm.events = listOf(StreamEvent.Text("Half a "), StreamEvent.Text("sentence"))
        llm.beforeEach = { if (it == llm.events[1]) gate.await() }

        val job = launch { run(GenerationType.Normal) }
        job.cancel()
        job.join()

        assertEquals("Half a", messages.messages.value.single().text)
        assertEquals(GenerationPhase.Stopped, updates.last().phase)
        assertNull(updates.last().error)
    }
}
