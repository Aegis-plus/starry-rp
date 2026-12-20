package com.aegisplus.starry.core.stformat

import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.Swipe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatJsonlTest {
    private val fixture = javaClass.getResource("/st-chat.jsonl")!!.readText().trimEnd('\n')
    private val zone = ZoneOffset.UTC
    private val now = Instant.parse("2026-12-20T12:00:00Z")

    private fun chat(metadata: String = "{}") = Chat(
        id = "c1", title = "Aria - 2026-12-20", characterId = "a1",
        createdAt = Instant.parse("2026-12-20T10:00:00.123Z"), updatedAt = now, metadataJson = metadata,
    )

    private fun obj(line: String): JsonObject = Json.parseToJsonElement(line).jsonObject

    @Test
    fun importsRealisticStChat() {
        val imported = ChatJsonl.import(fixture, zone)
        assertEquals("unused", imported.userName)
        assertEquals("unused", imported.characterName)
        val metadata = obj(imported.metadataJson)
        assertEquals("0f7c7e2a-5b4e-4f7e-9d3c-1a2b3c4d5e6f", metadata["integrity"]!!.jsonPrimitive.content)
        assertEquals("happy", metadata["variables"]!!.jsonObject["mood"]!!.jsonPrimitive.content)
        assertNull(imported.createdAt)

        val m = imported.messages
        assertEquals(6, m.size)
        assertEquals((0..5).toList(), m.map { it.position })

        // greeting with an alternate greeting as swipe
        assertEquals(MessageRole.Character, m[0].role)
        assertEquals("Aria", m[0].senderName)
        assertEquals(2, m[0].swipes.size)
        assertEquals(0, m[0].activeSwipe)
        assertEquals("*Aria waves.* Good morning!", m[0].swipes[1].text)
        assertEquals(Instant.parse("2026-12-20T10:00:00Z"), m[0].sendDate)

        // user message
        assertEquals(MessageRole.User, m[1].role)
        assertEquals("Halo Aria! Apa kabar? 😊", m[1].text)
        assertEquals(1, m[1].swipes.size)
        assertEquals(12, m[1].swipes[0].tokenCount)
        assertEquals("", m[1].swipes[0].reasoning)
        assertEquals(Instant.parse("2026-12-20T10:01:12.345Z"), m[1].sendDate)
        assertFalse(m[1].hidden)

        // reply with reasoning, second swipe active
        val reply = m[2]
        assertEquals(1, reply.activeSwipe)
        assertEquals("Kabar baik! \"Terima kasih\" sudah bertanya.\n\nWhat are you reading today?", reply.text)
        val active = reply.swipes[1]
        assertEquals("The user greets me in Indonesian.\nRespond warmly.", active.reasoning)
        assertEquals(2345L, active.reasoningDurationMs)
        assertEquals("openai", active.api)
        assertEquals("deepseek-reasoner", active.model)
        assertEquals(40, active.tokenCount)
        assertEquals(Instant.parse("2026-12-20T10:01:15Z"), active.genStarted)
        assertEquals(Instant.parse("2026-12-20T10:01:20Z"), active.genFinished)
        val first = reply.swipes[0]
        assertEquals("First try that the user swiped away.", first.text)
        assertEquals("First thoughts.", first.reasoning)
        assertEquals(1200L, first.reasoningDurationMs)
        assertEquals(20, first.tokenCount)
        assertEquals(Instant.parse("2026-12-20T10:01:14Z"), first.genStarted)
        assertEquals("2026-12-20T10:01:17.000Z", obj(first.infoJson)["send_date"]!!.jsonPrimitive.content)
        assertEquals("1766224880000", obj(reply.extraJson)["gen_id"]!!.jsonPrimitive.content)

        // hidden (is_system) and narrator
        assertTrue(m[3].hidden)
        assertEquals(MessageRole.User, m[3].role)
        assertEquals(MessageRole.System, m[4].role)
        assertEquals("Narrator", m[4].senderName)

        // humanized date (ST reads it as UTC)
        assertEquals(Instant.parse("2024-07-12T01:31:37Z"), m[5].sendDate)
    }

    @Test
    fun exportOfUnchangedImportIsIdenticalForMessages() {
        val imported = ChatJsonl.import(fixture, zone)
        val exported = ChatJsonl.export(chat(imported.metadataJson), "Budi", "Aria", imported.messages, zone)
        val outLines = exported.lines()
        val inLines = fixture.lines()
        assertEquals(inLines.size, outLines.size)
        for (i in 1 until inLines.size) assertEquals(inLines[i], outLines[i], "line ${i + 1}")

        val header = obj(outLines[0])
        assertEquals(listOf("user_name", "character_name", "create_date", "chat_metadata"), header.keys.toList())
        assertEquals("Budi", header["user_name"]!!.jsonPrimitive.content)
        assertEquals("Aria", header["character_name"]!!.jsonPrimitive.content)
        assertEquals("2026-12-20@10h00m00s123ms", header["create_date"]!!.jsonPrimitive.content)
        assertEquals(obj(inLines[0])["chat_metadata"], header["chat_metadata"])
        assertFalse(ChatJsonl.RAW_KEY in exported)
    }

    @Test
    fun editedSwipeIsWrittenToMessageAndSwipeInfo() {
        val imported = ChatJsonl.import(fixture, zone)
        val reply = imported.messages[2]
        val edited = reply.copy(
            swipes = reply.swipes.toMutableList().also {
                it[1] = it[1].copy(text = "Edited reply", reasoning = null, tokenCount = 7)
            },
        )
        val line = ChatJsonl.export(chat(), "u", "c", listOf(edited), zone).lines()[1]
        val o = obj(line)
        assertEquals("Edited reply", o["mes"]!!.jsonPrimitive.content)
        assertEquals("Edited reply", o["swipes"]!!.jsonArray[1].jsonPrimitive.content)
        assertEquals("First try that the user swiped away.", o["swipes"]!!.jsonArray[0].jsonPrimitive.content)
        val extra = o["extra"]!!.jsonObject
        assertNull(extra["reasoning"])
        assertEquals(7, extra["token_count"]!!.jsonPrimitive.int)
        assertEquals("1766224880000", extra["gen_id"]!!.jsonPrimitive.content)
        val info = o["swipe_info"]!!.jsonArray
        assertEquals(7, info[1].jsonObject["extra"]!!.jsonObject["token_count"]!!.jsonPrimitive.int)
        assertNull(info[1].jsonObject["extra"]!!.jsonObject["reasoning"])
        // untouched swipe keeps its own info
        assertEquals("First thoughts.", info[0].jsonObject["extra"]!!.jsonObject["reasoning"]!!.jsonPrimitive.content)
        // unknown message fields survive
        assertEquals("", o["title"]!!.jsonPrimitive.content)
    }

    @Test
    fun newSwipeOnImportedMessageGetsSwipeInfo() {
        val imported = ChatJsonl.import(fixture, zone)
        val greeting = imported.messages[0]
        val withSwipe = greeting.copy(
            swipes = greeting.swipes + Swipe(text = "A third greeting", api = "openai", model = "gpt"),
            activeSwipe = 2,
        )
        val o = obj(ChatJsonl.export(chat(), "u", "c", listOf(withSwipe), zone).lines()[1])
        assertEquals(2, o["swipe_id"]!!.jsonPrimitive.int)
        assertEquals("A third greeting", o["mes"]!!.jsonPrimitive.content)
        assertEquals(3, o["swipes"]!!.jsonArray.size)
        val info = o["swipe_info"]!!.jsonArray
        assertEquals(3, info.size)
        assertEquals("gpt", info[2].jsonObject["extra"]!!.jsonObject["model"]!!.jsonPrimitive.content)
        assertEquals("gpt", o["extra"]!!.jsonObject["model"]!!.jsonPrimitive.content)
    }

    @Test
    fun newStarryMessagesHaveStShape() {
        val sent = Instant.parse("2026-12-20T11:00:00Z")
        val messages = listOf(
            ChatMessage(
                id = 1, chatId = "c1", position = 0, senderName = "Aria", role = MessageRole.Character,
                swipes = listOf(
                    Swipe("Hi!"),
                    Swipe(
                        "Hello!", reasoning = "think", reasoningDurationMs = 500,
                        genStarted = Instant.parse("2026-12-20T10:59:58Z"), genFinished = sent,
                        api = "openrouter", model = "m", tokenCount = 3,
                    ),
                ),
                activeSwipe = 1, sendDate = sent,
            ),
            ChatMessage(
                id = 2, chatId = "c1", position = 1, senderName = "Budi", role = MessageRole.User,
                swipes = listOf(Swipe("Yo")), sendDate = sent, hidden = true,
            ),
            ChatMessage(
                id = 3, chatId = "c1", position = 2, senderName = "Narrator", role = MessageRole.System,
                swipes = listOf(Swipe("Silence.")), sendDate = sent,
            ),
        )
        val lines = ChatJsonl.export(chat(), "Budi", "Aria", messages, zone).lines()
        assertEquals(4, lines.size)

        val reply = obj(lines[1])
        assertEquals("Aria", reply["name"]!!.jsonPrimitive.content)
        assertEquals("false", reply["is_user"]!!.jsonPrimitive.content)
        assertEquals("2026-12-20T11:00:00.000Z", reply["send_date"]!!.jsonPrimitive.content)
        assertEquals("Hello!", reply["mes"]!!.jsonPrimitive.content)
        assertEquals("2026-12-20T10:59:58.000Z", reply["gen_started"]!!.jsonPrimitive.content)
        assertEquals(
            """{"api":"openrouter","model":"m","reasoning":"think","reasoning_duration":500,"token_count":3}""",
            reply["extra"].toString(),
        )
        assertEquals(1, reply["swipe_id"]!!.jsonPrimitive.int)
        assertEquals(2, reply["swipe_info"]!!.jsonArray.size)
        assertEquals("""{"send_date":"2026-12-20T11:00:00.000Z","extra":{}}""", reply["swipe_info"]!!.jsonArray[0].toString())

        val user = obj(lines[2])
        assertEquals("true", user["is_user"]!!.jsonPrimitive.content)
        assertEquals("true", user["is_system"]!!.jsonPrimitive.content)
        assertNull(user["swipes"])
        assertNull(user["swipe_info"])

        val narrator = obj(lines[3])
        assertEquals("narrator", narrator["extra"]!!.jsonObject["type"]!!.jsonPrimitive.content)

        // and Starry reads its own output back
        val back = ChatJsonl.import(lines.joinToString("\n"), zone).messages
        assertEquals(messages.map { it.text }, back.map { it.text })
        assertEquals(messages.map { it.role }, back.map { it.role })
        assertEquals(messages[0].swipes[1].copy(infoJson = back[0].swipes[1].infoJson), back[0].swipes[1])
        assertTrue(back[1].hidden)
    }

    @Test
    fun oldHeaderWithCreateDateAndCrlf() {
        val text = "{\"user_name\":\"You\",\"character_name\":\"Aria\",\"create_date\":\"2023-6-5 @14h 56m 50s 682ms\",\"chat_metadata\":{}}\r\n" +
            "{\"name\":\"You\",\"is_user\":true,\"is_name\":true,\"send_date\":\"June 19, 2023 2:20pm\",\"mes\":\"hi\"}\r\n\r\n"
        val imported = ChatJsonl.import(text, zone)
        assertEquals("You", imported.userName)
        assertEquals("Aria", imported.characterName)
        assertEquals(Instant.parse("2023-06-05T14:56:50.682Z"), imported.createdAt)
        assertEquals(Instant.parse("2023-06-19T14:20:00Z"), imported.messages.single().sendDate)
        val line = ChatJsonl.export(chat(), "You", "Aria", imported.messages, zone).lines()[1]
        assertEquals("{\"name\":\"You\",\"is_user\":true,\"is_name\":true,\"send_date\":\"June 19, 2023 2:20pm\",\"mes\":\"hi\"}", line)
    }

    @Test
    fun brokenFilesThrow() {
        assertFailsWith<ChatJsonlException> { ChatJsonl.import("") }
        assertFailsWith<ChatJsonlException> { ChatJsonl.import("not json") }
        assertFailsWith<ChatJsonlException> { ChatJsonl.import("{\"foo\":1}") }
        assertFailsWith<ChatJsonlException> { ChatJsonl.import("{\"chat_metadata\":{}}\n{broken") }
        assertFailsWith<ChatJsonlException> { ChatJsonl.import("{\"chat_metadata\":{}}\n[1]") }
    }

    @Test
    fun timestamps() {
        val t = Instant.parse("2026-12-20T10:30:05.007Z")
        assertEquals("2026-12-20T10:30:05.007Z", StTimestamps.toIso(t))
        assertEquals("2026-12-20@10h30m05s007ms", StTimestamps.humanized(t, zone))
        assertEquals(t, StTimestamps.parse("2026-12-20@10h30m05s007ms"))
        assertEquals(Instant.parse("2026-12-20T10:30:05Z"), StTimestamps.parse("2026-12-20@10h30m05s"))
        assertEquals(t, StTimestamps.parse("2026-12-20T10:30:05.007Z"))
        assertEquals(t, StTimestamps.parse("2026-12-20T12:30:05.007+02:00"))
        assertEquals(t, StTimestamps.parse(t.toEpochMilli().toString()))
        assertNull(StTimestamps.parse("yesterday"))
        assertNull(StTimestamps.parse(null))
    }
}
