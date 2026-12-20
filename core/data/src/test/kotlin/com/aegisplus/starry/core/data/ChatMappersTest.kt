package com.aegisplus.starry.core.data

import com.aegisplus.starry.core.data.mapper.toEntity
import com.aegisplus.starry.core.data.mapper.toModel
import com.aegisplus.starry.core.data.repository.RoomChatRepository
import com.aegisplus.starry.core.database.entity.MessageWithSwipes
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.Swipe
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class ChatMappersTest {
    private val t0 = Instant.parse("2026-12-20T10:30:05.123Z")

    @Test
    fun messageRoundTripsThroughEntities() {
        val message = ChatMessage(
            id = 7,
            chatId = "chat",
            position = 3,
            senderName = "Seraphina",
            role = MessageRole.Character,
            characterId = "char",
            swipes = listOf(
                Swipe(text = "a", reasoning = "r", reasoningDurationMs = 1200, genStarted = t0, genFinished = t0, api = "openai", model = "m", tokenCount = 5, infoJson = """{"x":1}"""),
                Swipe(text = "b"),
            ),
            activeSwipe = 1,
            hidden = true,
            sendDate = t0,
            extraJson = """{"bias":""}""",
        )
        val row = MessageWithSwipes(
            message.toEntity(),
            // Room does not guarantee relation order.
            message.swipes.mapIndexed { i, s -> s.toEntity(message.id, i) }.reversed(),
        )
        assertEquals(message, row.toModel())
    }

    @Test
    fun greetingsFollowSillyTavernGetFirstMessage() {
        assertEquals(listOf("Hi"), RoomChatRepository.greetingSwipes("Hi", emptyList()))
        assertEquals(listOf("Hi", "Yo", "Hey"), RoomChatRepository.greetingSwipes("Hi", listOf("Yo", "Hey")))
        assertEquals(listOf("Yo", "Hey"), RoomChatRepository.greetingSwipes("", listOf("Yo", "Hey")))
        assertEquals(emptyList(), RoomChatRepository.greetingSwipes("", emptyList()))
    }

    @Test
    fun chatTitleUsesHumanizedDateTime() {
        assertEquals(
            "Seraphina - 2026-12-20@10h30m05s123ms",
            RoomChatRepository.chatTitle("Seraphina", t0, ZoneOffset.UTC),
        )
    }
}
