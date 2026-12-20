package com.aegisplus.starry.core.data

import com.aegisplus.starry.core.data.mapper.toEntity
import com.aegisplus.starry.core.data.mapper.toModel
import com.aegisplus.starry.core.model.CardSpec
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.DepthPrompt
import com.aegisplus.starry.core.model.Role
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class MappersTest {
    @Test
    fun characterRoundTripsThroughEntity() {
        val character = Character(
            id = "id-1",
            name = "Seraphina",
            description = "A guardian of the glade.",
            alternateGreetings = listOf("Hello", "Welcome"),
            tags = listOf("fantasy"),
            favorite = true,
            depthPrompt = DepthPrompt("Stay gentle.", depth = 2, role = Role.Assistant),
            spec = CardSpec.V3,
            rawJson = """{"spec":"chara_card_v3"}""",
            createdAt = Instant.parse("2026-12-20T00:00:00Z"),
            updatedAt = Instant.parse("2026-12-20T01:00:00Z"),
        )
        assertEquals(character, character.toEntity().toModel())
    }
}
