package com.aegisplus.starry.core.model

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class ModelTest {
    @Test
    fun roleMapsSillyTavernValues() {
        assertEquals(Role.System, Role.fromSt(0))
        assertEquals(Role.User, Role.fromSt(1))
        assertEquals(Role.Assistant, Role.fromSt(2))
        assertEquals(Role.System, Role.fromSt(99))
        assertEquals(Role.Assistant, Role.fromStName("Assistant"))
    }

    @Test
    fun messageTextIsActiveSwipe() {
        val message = ChatMessage(
            id = 1, chatId = "c", position = 0, senderName = "Seraphina",
            role = MessageRole.Character,
            swipes = listOf(Swipe("first"), Swipe("second")),
            activeSwipe = 1,
            sendDate = Instant.EPOCH,
        )
        assertEquals("second", message.text)
        assertEquals("", message.copy(activeSwipe = 5).text)
    }
}
