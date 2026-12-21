package com.aegisplus.starry.core.prompt

import com.aegisplus.starry.core.model.ApiFamily
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.DepthPrompt
import com.aegisplus.starry.core.model.GenerationType
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.Persona
import com.aegisplus.starry.core.model.PersonaPosition
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.Role
import com.aegisplus.starry.core.model.SamplerSettings
import com.aegisplus.starry.core.model.Swipe
import com.aegisplus.starry.core.prompt.template.StTemplates
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Expected outputs are derived by hand from SillyTavern 1.19.1's code paths
 * (`Generate()`, `prepareOpenAIMessages`, `instruct-mode.js`) for the same input; each test notes
 * the settings involved.
 */
class PromptEngineTest {
    private val engine = PromptEngine.create()
    private val t0 = Instant.parse("2026-12-20T12:00:00Z")

    private val astra = Character(
        id = "c1",
        name = "Astra",
        description = "{{char}} is a star guide.",
        personality = "kind",
        scenario = "Night sky.",
        firstMessage = "Welcome, {{user}}!",
        messageExamples = "<START>\n{{user}}: Hi\n{{char}}: Hello there!",
        createdAt = t0,
        updatedAt = t0,
    )
    private val alex = Persona(id = "p1", name = "Alex", description = "{{user}} is curious.")

    private var nextId = 1L
    private fun msg(role: MessageRole, text: String) = ChatMessage(
        id = nextId++,
        chatId = "chat",
        position = nextId.toInt(),
        senderName = if (role == MessageRole.User) "Alex" else "Astra",
        role = role,
        swipes = listOf(Swipe(text)),
        sendDate = t0,
    )

    private val history = listOf(msg(MessageRole.Character, "Welcome, {{user}}!"), msg(MessageRole.User, "Hi!"))

    private fun request(
        family: ApiFamily,
        history: List<ChatMessage> = this.history,
        type: GenerationType = GenerationType.Normal,
        instruct: String? = null,
        character: Character = astra,
        persona: Persona = alex,
        sampler: SamplerSettings = SamplerSettings(contextSize = 8192, maxTokens = 300),
    ) = PromptRequest(
        character = character,
        persona = persona,
        history = history,
        type = type,
        family = family,
        sampler = sampler,
        instructTemplate = instruct,
        now = ZonedDateTime.of(2026, 12, 20, 12, 0, 0, 0, ZoneOffset.UTC),
        chatId = "Astra - 2026-12-20@12h00m00s",
    )

    private fun sys(content: String, name: String? = null) = PromptMessage(Role.System, content, name)

    // ---------------------------------------------------------------- chat completion

    @Test fun chat_completion_default_preset() {
        val built = engine.build(request(ApiFamily.ChatCompletion)) as BuiltPrompt.Chat
        assertEquals(
            listOf(
                sys("Write Astra's next reply in a fictional chat between Astra and Alex."),
                sys("Alex is curious."),
                sys("Astra is a star guide."),
                sys("kind"),
                sys("Night sky."),
                sys("[Example Chat]"),
                sys("Hi", "example_user"),
                sys("Hello there!", "example_assistant"),
                sys("[Start a new Chat]"),
                PromptMessage(Role.Assistant, "Welcome, Alex!"),
                PromptMessage(Role.User, "Hi!"),
            ),
            built.messages,
        )
        assertTrue(built.tokenCount > 0)
    }

    @Test fun chat_completion_character_overrides_and_depth_prompt() {
        val c = astra.copy(
            systemPrompt = "Custom main. {{original}}",
            postHistoryInstructions = "Stay in character, {{char}}.",
            depthPrompt = DepthPrompt("Note for {{char}}.", depth = 0, role = Role.System),
        )
        val built = engine.build(request(ApiFamily.ChatCompletion, character = c)) as BuiltPrompt.Chat
        val m = built.messages
        assertEquals(sys("Custom main. Write Astra's next reply in a fictional chat between Astra and Alex."), m.first())
        // Depth 0 = after the last chat message; post-history instructions come last.
        assertEquals(sys("Note for Astra."), m[m.size - 2])
        assertEquals(sys("Stay in character, Astra."), m.last())
    }

    @Test fun chat_completion_persona_at_depth() {
        val p = alex.copy(position = PersonaPosition.AtDepth, depth = 1, role = Role.System)
        val m = (engine.build(request(ApiFamily.ChatCompletion, persona = p)) as BuiltPrompt.Chat).messages
        assertTrue(m.none { it.content == "Alex is curious." && it == m[1] })
        // depth 1 = before the last message
        assertEquals(sys("Alex is curious."), m[m.size - 2])
        assertEquals(PromptMessage(Role.User, "Hi!"), m.last())
    }

    @Test fun chat_completion_continue() {
        val h = history + msg(MessageRole.Character, "The stars are")
        val m = (engine.build(request(ApiFamily.ChatCompletion, h, GenerationType.Continue)) as BuiltPrompt.Chat).messages
        assertEquals(PromptMessage(Role.Assistant, "The stars are"), m[m.size - 2])
        assertEquals(sys("[Continue your last message without repeating its original content.]"), m.last())
        assertEquals(PromptMessage(Role.User, "Hi!"), m[m.size - 3])
    }

    @Test fun chat_completion_impersonate() {
        val m = (engine.build(request(ApiFamily.ChatCompletion, type = GenerationType.Impersonate)) as BuiltPrompt.Chat).messages
        val expected = StTemplates.defaultChatPreset.impersonationPrompt.replace("{{user}}", "Alex").replace("{{char}}", "Astra")
        assertEquals(sys(expected), m.last())
    }

    @Test fun chat_completion_trims_oldest_history_first() {
        val long = (1..40).map { msg(if (it % 2 == 0) MessageRole.User else MessageRole.Character, "Message number $it with some padding text.") }
        val m = (
            engine.build(
                request(ApiFamily.ChatCompletion, long, sampler = SamplerSettings(contextSize = 400, maxTokens = 100)),
            ) as BuiltPrompt.Chat
            ).messages
        assertEquals(PromptMessage(Role.User, "Message number 40 with some padding text."), m.last())
        assertTrue(m.none { it.content.startsWith("Message number 1 ") })
        // New chat separator stays right before the oldest kept message.
        val sepIdx = m.indexOf(sys("[Start a new Chat]"))
        assertTrue(sepIdx > 0 && m[sepIdx + 1].content.startsWith("Message number"))
        // Examples are dropped first when there is no room (they are added after history).
        assertTrue(m.none { it.name == "example_user" })
    }

    // ---------------------------------------------------------------- text completion

    @Test fun text_completion_chatml() {
        val built = engine.build(request(ApiFamily.TextCompletion, instruct = "ChatML")) as BuiltPrompt.Text
        assertEquals(
            "<|im_start|>system\nWrite Astra's next reply in a fictional chat between Astra and Alex.\nAstra is a star guide.\nkind\nNight sky.\nAlex is curious.<|im_end|>\n" +
                "***\n<|im_start|>user\nAlex: Hi<|im_end|>\n<|im_start|>assistant\nHello there!<|im_end|>\n" +
                "***\n<|im_start|>assistant\nWelcome, Alex!<|im_end|>\n<|im_start|>user\nHi!<|im_end|>\n<|im_start|>assistant\n",
            built.prompt,
        )
        assertEquals(
            listOf("\nAlex:", "\n<|im_end|>", "\n<|im_start|>user", "\n<|im_start|>assistant", "\n<|im_start|>system"),
            built.stop,
        )
    }

    @Test fun text_completion_llama3() {
        val built = engine.build(request(ApiFamily.TextCompletion, instruct = "Llama 3 Instruct")) as BuiltPrompt.Text
        val sh = "<|start_header_id|>"
        val eh = "<|end_header_id|>\n\n"
        assertEquals(
            "${sh}system${eh}Write Astra's next reply in a fictional chat between Astra and Alex.\nAstra is a star guide.\nkind\nNight sky.\nAlex is curious.<|eot_id|>" +
                "***\n${sh}user${eh}Alex: Hi<|eot_id|>${sh}assistant${eh}Hello there!<|eot_id|>" +
                "***\n${sh}assistant${eh}Welcome, Alex!<|eot_id|>${sh}user${eh}Hi!<|eot_id|>${sh}assistant$eh",
            built.prompt,
        )
    }

    @Test fun text_completion_no_instruct() {
        val built = engine.build(request(ApiFamily.TextCompletion)) as BuiltPrompt.Text
        assertEquals(
            "Write Astra's next reply in a fictional chat between Astra and Alex.\nAstra is a star guide.\nkind\nNight sky.\nAlex is curious.\n" +
                "***\nAlex: Hi\nAstra: Hello there!\n" +
                "***\nAstra: Welcome, Alex!\nAlex: Hi!\nAstra:",
            built.prompt,
        )
        assertEquals(listOf("\nAlex:"), built.stop)
    }

    @Test fun text_completion_impersonate_no_instruct() {
        val built = engine.build(request(ApiFamily.TextCompletion, type = GenerationType.Impersonate)) as BuiltPrompt.Text
        assertTrue(built.prompt.endsWith("Astra: Welcome, Alex!\nAlex: Hi!\nAlex:"), built.prompt)
        assertEquals(listOf("\nAstra:", "\nAlex:"), built.stop)
    }

    @Test fun text_completion_continue_chatml() {
        val h = history + msg(MessageRole.Character, "The stars are")
        val built = engine.build(request(ApiFamily.TextCompletion, h, GenerationType.Continue, instruct = "ChatML")) as BuiltPrompt.Text
        assertTrue(built.prompt.endsWith("<|im_start|>user\nHi!<|im_end|>\n<|im_start|>assistant\nThe stars are"), built.prompt)
    }

    @Test fun text_completion_trims_to_context() {
        val long = (1..60).map { msg(if (it % 2 == 0) MessageRole.User else MessageRole.Character, "Message number $it with some padding text.") }
        val built = engine.build(
            request(ApiFamily.TextCompletion, long, instruct = "ChatML", sampler = SamplerSettings(contextSize = 600, maxTokens = 100)),
        ) as BuiltPrompt.Text
        assertTrue(built.prompt.contains("Message number 60"))
        assertTrue(!built.prompt.contains("Message number 1 "))
        assertTrue(built.tokenCount <= 600 - 100)
    }

    // ---------------------------------------------------------------- cleanReply & reasoning

    @Test fun clean_reply_trims_names_and_stops() {
        val req = request(ApiFamily.TextCompletion)
        assertEquals("Hello!", engine.cleanReply("Astra: Hello!\nAlex: hi", req))
        assertEquals("Hello *waves*", engine.cleanReply("Hello * waves *   ", req))
        assertEquals("", engine.cleanReply("Alex: I speak for you", req))
    }

    @Test fun reasoning_parser() {
        assertEquals(ParsedReasoning("Let me think.", "Answer."), ReasoningParser.parse("<think>\nLet me think.\n</think>\nAnswer."))
        assertEquals(ParsedReasoning(null, "No think here."), ReasoningParser.parse("No think here."))
        assertEquals(ParsedReasoning("unfinished", ""), ReasoningParser.parse("<think>unfinished"))
    }

    @Test fun streaming_reasoning() {
        val s = ReasoningParser.Streaming()
        s.feed("<thi")
        assertEquals("", s.content)
        s.feed("nk>pondering")
        assertTrue(s.isThinking)
        assertEquals("pondering", s.reasoning)
        s.feed(" more</think>\nHi")
        assertEquals("pondering more", s.reasoning)
        assertEquals("Hi", s.content)
        val plain = ReasoningParser.Streaming()
        plain.feed("Hello")
        assertEquals("Hello", plain.content)
        assertEquals(null, plain.reasoning)
    }

    @Test fun built_in_templates_listed() {
        assertTrue("ChatML" in BuiltInTemplates.instructTemplateNames)
        assertTrue("Llama 3 Instruct" in BuiltInTemplates.instructTemplateNames)
        assertTrue("Mistral V7" in BuiltInTemplates.instructTemplateNames)
        assertTrue("Gemma 2" in BuiltInTemplates.instructTemplateNames)
        assertTrue("Alpaca" in BuiltInTemplates.instructTemplateNames)
        assertTrue("Default" in BuiltInTemplates.contextTemplateNames)
    }
}
