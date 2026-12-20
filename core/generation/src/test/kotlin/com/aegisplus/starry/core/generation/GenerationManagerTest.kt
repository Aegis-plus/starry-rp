package com.aegisplus.starry.core.generation

import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.StreamEvent
import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ConnectionProfile
import com.aegisplus.starry.core.model.GenerationType
import com.aegisplus.starry.core.model.MessageRole
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.time.Clock
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GenerationManagerTest {
    private val chat = Chat(id = "chat-1", title = "t", characterId = "char-1", createdAt = T0, updatedAt = T0)
    private val messages = FakeMessageRepository()
    private val llm = FakeLlmClient()
    private val started = mutableListOf<Unit>()
    private val ended = mutableListOf<GenerationEvent>()
    private val host = object : GenerationHost {
        override fun onGenerationStarted() { started += Unit }
        override fun onGenerationEnded(event: GenerationEvent) { ended += event }
    }

    private fun TestScope.manager(): GenerationManager {
        val generate = GenerateReply(
            chats = FakeChatRepository(chat),
            messages = messages,
            characters = FakeCharacterRepository(character()),
            personas = FakePersonaRepository(),
            connections = FakeConnectionRepository(ConnectionProfile("c", "c", ApiProvider.OpenAI)),
            llm = llm,
            promptEngine = FakePromptEngine(),
            clock = Clock.fixed(T0, ZoneOffset.UTC),
        )
        return GenerationManager(generate, host, CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler)))
    }

    @Test
    fun finishedGenerationIsRemovedAndReported() = runTest {
        val manager = manager()
        assertTrue(manager.start("chat-1", GenerationType.Normal, "Hi"))
        assertNull(manager.states.value["chat-1"])
        assertEquals(1, started.size)
        assertTrue(ended.single() is GenerationEvent.Finished)
        assertEquals(listOf("Hi", "Hello"), messages.messages.value.map { it.text })
    }

    @Test
    fun runningStateIsVisibleAndStopCancels() = runTest {
        val gate = CompletableDeferred<Unit>()
        llm.events = listOf(StreamEvent.Text("Partial"), StreamEvent.Text(" more"))
        llm.beforeEach = { if (it == llm.events[1]) gate.await() }
        val manager = manager()

        manager.start("chat-1", GenerationType.Normal)
        val running = manager.states.value["chat-1"]
        assertTrue(running!!.isRunning)
        assertEquals("Partial", running.text)
        assertFalse(manager.start("chat-1", GenerationType.Normal), "second start must be refused")

        manager.stop("chat-1")

        assertNull(manager.states.value["chat-1"])
        assertTrue(ended.isEmpty(), "Stop is not reported as finished/failed")
        assertEquals("Partial", messages.messages.value.single().text)
        // A new generation can start after Stop.
        llm.beforeEach = {}
        assertTrue(manager.start("chat-1", GenerationType.Swipe))
    }

    @Test
    fun failureStaysUntilDismissed() = runTest {
        llm.events = emptyList()
        llm.error = LlmException("Unauthorized", 401)
        val manager = manager()

        manager.start("chat-1", GenerationType.Normal)

        val failed = manager.states.value["chat-1"]!!
        assertEquals(GenerationPhase.Failed, failed.phase)
        assertEquals(GenerationError.Llm("Unauthorized", 401), failed.error)
        assertTrue(ended.single() is GenerationEvent.Failed)
        manager.dismiss("chat-1")
        assertNull(manager.states.value["chat-1"])
    }

    @Test
    fun impersonationResultStaysForTheComposer() = runTest {
        messages.seed("chat-1", MessageRole.Character, "Welcome")
        llm.events = listOf(StreamEvent.Text("I wave."))
        val manager = manager()

        manager.start("chat-1", GenerationType.Impersonate)

        val state = manager.states.value["chat-1"]!!
        assertEquals(GenerationPhase.Done, state.phase)
        assertEquals("I wave.", state.text)
        manager.dismiss("chat-1")
        assertNull(manager.states.value["chat-1"])
    }
}
