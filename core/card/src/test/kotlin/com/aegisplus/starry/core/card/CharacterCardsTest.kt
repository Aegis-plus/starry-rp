package com.aegisplus.starry.core.card

import com.aegisplus.starry.core.model.CardSpec
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.DepthPrompt
import com.aegisplus.starry.core.model.Role
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CharacterCardsTest {
    private val now = Instant.parse("2026-12-20T10:00:00Z")

    private val v2Json = """
        {
          "name": "Old Name",
          "description": "old",
          "spec": "chara_card_v2",
          "spec_version": "2.0",
          "top_level_unknown": {"keep": [1, 2, 3]},
          "data": {
            "name": "Aria",
            "description": "A cheerful {{char}} who talks to {{user}}.",
            "personality": "curious, kind",
            "scenario": "A quiet library.",
            "first_mes": "Hello there!",
            "mes_example": "<START>\n{{user}}: Hi\n{{char}}: Hey!",
            "creator_notes": "Made for tests",
            "system_prompt": "You are Aria.",
            "post_history_instructions": "Stay in character.",
            "alternate_greetings": ["Hi!", "Good morning."],
            "tags": ["fantasy", " cozy "],
            "creator": "tester",
            "character_version": "1.2",
            "character_book": {"name": "Aria's book", "entries": [{"keys": ["library"], "content": "Old books."}]},
            "extensions": {
              "talkativeness": "0.7",
              "fav": true,
              "world": "Aria World",
              "depth_prompt": {"prompt": "Aria loves books.", "depth": 2, "role": "user"},
              "regex_scripts": [{"scriptName": "x", "findRegex": "/a/g"}],
              "custom_ext": {"nested": true}
            }
          }
        }
    """.trimIndent()

    private val v3Json = """
        {
          "spec": "chara_card_v3",
          "spec_version": "3.0",
          "data": {
            "name": "Kaito",
            "nickname": "Kai",
            "description": "desc",
            "personality": "",
            "scenario": "",
            "first_mes": "Yo.",
            "mes_example": "",
            "creator_notes": "",
            "system_prompt": "",
            "post_history_instructions": "",
            "alternate_greetings": [],
            "group_only_greetings": ["Hey everyone."],
            "tags": [],
            "creator": "",
            "character_version": "",
            "assets": [{"type": "icon", "uri": "ccdefault:", "name": "main", "ext": "png"}],
            "creation_date": 1700000000,
            "extensions": {}
          }
        }
    """.trimIndent()

    private fun parseJson(text: String, fileName: String? = null) =
        CharacterCards.parse(text.toByteArray(), "id-1", now, fileName)

    private fun pngWithText(vararg chunks: Pair<String, String>): ByteArray {
        val base = Png.placeholder(4, 4)
        return Png.replaceTextChunks(base, emptySet(), chunks.map { PngText(it.first, it.second) })
    }

    private fun b64(text: String) = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

    private fun chunkJson(png: ByteArray, keyword: String): JsonObject {
        val text = Png.textChunks(Png.readChunks(png)).single { it.keyword == keyword }.text
        return Json.parseToJsonElement(Base64.getDecoder().decode(text).toString(Charsets.UTF_8)).jsonObject
    }

    // --- parsing ---

    @Test
    fun parsesV2JsonWithAllFields() {
        val parsed = parseJson(v2Json)
        val c = parsed.character
        assertEquals(CardFileFormat.Json, parsed.format)
        assertNull(parsed.avatarPng)
        assertEquals("id-1", c.id)
        assertEquals("Aria", c.name)
        assertEquals("A cheerful {{char}} who talks to {{user}}.", c.description)
        assertEquals("curious, kind", c.personality)
        assertEquals("A quiet library.", c.scenario)
        assertEquals("Hello there!", c.firstMessage)
        assertEquals("<START>\n{{user}}: Hi\n{{char}}: Hey!", c.messageExamples)
        assertEquals("Made for tests", c.creatorNotes)
        assertEquals("You are Aria.", c.systemPrompt)
        assertEquals("Stay in character.", c.postHistoryInstructions)
        assertEquals(listOf("Hi!", "Good morning."), c.alternateGreetings)
        assertEquals(listOf("fantasy", "cozy"), c.tags)
        assertEquals("tester", c.creator)
        assertEquals("1.2", c.characterVersion)
        assertEquals(0.7f, c.talkativeness)
        assertTrue(c.favorite)
        assertEquals(DepthPrompt("Aria loves books.", 2, Role.User), c.depthPrompt)
        assertEquals("Aria World", c.linkedWorldId)
        assertEquals(CardSpec.V2, c.spec)
        assertEquals(v2Json, c.rawJson)
        assertEquals(now, c.createdAt)
        assertEquals(now, c.updatedAt)
    }

    @Test
    fun parsesV3Json() {
        val c = parseJson(v3Json).character
        assertEquals(CardSpec.V3, c.spec)
        assertEquals("Kaito", c.name)
        assertEquals("Kai", c.nickname)
        assertEquals(listOf("Hey everyone."), c.groupOnlyGreetings)
        assertEquals(0.5f, c.talkativeness)
        assertFalse(c.favorite)
        assertEquals(DepthPrompt(), c.depthPrompt)
        assertNull(c.linkedWorldId)
    }

    @Test
    fun parsesV1Json() {
        val v1 = """{"name":"Old","description":"d","personality":"p","scenario":"s","first_mes":"f",
            |"mes_example":"m","creator_notes":"Creator's notes go here.Real note","talkativeness":0.9,
            |"tags":"a, b,,c","legacy_field":42}""".trimMargin()
        val c = parseJson(v1).character
        assertEquals(CardSpec.V1, c.spec)
        assertEquals("Old", c.name)
        assertEquals("d", c.description)
        assertEquals("p", c.personality)
        assertEquals("s", c.scenario)
        assertEquals("f", c.firstMessage)
        assertEquals("m", c.messageExamples)
        assertEquals("Real note", c.creatorNotes)
        assertEquals(0.9f, c.talkativeness)
        assertEquals(listOf("a", "b", "c"), c.tags)

        // V1 -> exported as V2 with the V1 extras kept
        val out = Json.parseToJsonElement(CharacterCards.toJson(c)).jsonObject
        assertEquals("chara_card_v2", out["spec"]!!.jsonPrimitive.content)
        assertEquals("Old", out["data"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("42", out["legacy_field"]!!.jsonPrimitive.content)
    }

    @Test
    fun parsesGradioJson() {
        val c = parseJson("""{"char_name":"Pyg","char_persona":"persona","char_greeting":"hi","world_scenario":"w","example_dialogue":"e"}""").character
        assertEquals("Pyg", c.name)
        assertEquals("persona", c.description)
        assertEquals("hi", c.firstMessage)
        assertEquals("w", c.scenario)
        assertEquals("e", c.messageExamples)
    }

    @Test
    fun specWithoutDataUsesTopLevelFields() {
        val c = parseJson("""{"spec":"chara_card_v2","name":"Flat","description":"x","first_mes":"y"}""").character
        assertEquals("Flat", c.name)
        assertEquals("x", c.description)
        assertEquals("y", c.firstMessage)
    }

    @Test
    fun alternateGreetingsAsStringAndNullsAreTolerated() {
        val c = parseJson(
            """{"spec":"chara_card_v2","data":{"name":"N","alternate_greetings":"only one","tags":null,
            |"description":null,"extensions":{"talkativeness":null,"fav":"true","depth_prompt":{"depth":"6","role":2}}}}""".trimMargin(),
        ).character
        assertEquals(listOf("only one"), c.alternateGreetings)
        assertEquals(emptyList(), c.tags)
        assertEquals("", c.description)
        assertEquals(0.5f, c.talkativeness)
        assertTrue(c.favorite)
        assertEquals(6, c.depthPrompt.depth)
        assertEquals(Role.Assistant, c.depthPrompt.role)
    }

    @Test
    fun missingNameFallsBackToFileName() {
        val c = parseJson("""{"spec":"chara_card_v2","data":{"name":"  "}}""", fileName = "Cool Char.json").character
        assertEquals("Cool Char", c.name)
        assertFailsWith<CardParseException> { parseJson("""{"spec":"chara_card_v2","data":{"name":""}}""") }
    }

    @Test
    fun jsonWithBomAndWhitespaceParses() {
        val c = CharacterCards.parse(("\uFEFF  \n" + v3Json).toByteArray(), "x", now).character
        assertEquals("Kaito", c.name)
    }

    @Test
    fun pngWithCharaOnly() {
        val png = pngWithText("chara" to b64(v2Json))
        val parsed = CharacterCards.parse(png, "p", now)
        assertEquals("Aria", parsed.character.name)
        assertEquals(CardSpec.V2, parsed.character.spec)
        assertContentEquals(png, parsed.avatarPng)
        assertEquals(CardFileFormat.Png, parsed.format)
        assertEquals(v2Json, parsed.character.rawJson)
    }

    @Test
    fun pngPrefersCcv3OverChara() {
        val png = pngWithText("Chara" to b64(v2Json), "CCV3" to b64(v3Json))
        val c = CharacterCards.parse(png, "p", now).character
        assertEquals("Kaito", c.name)
        assertEquals(CardSpec.V3, c.spec)
    }

    @Test
    fun pngFallsBackToCharaWhenCcv3IsBroken() {
        val png = pngWithText("ccv3" to b64("{broken"), "chara" to b64(v2Json))
        assertEquals("Aria", CharacterCards.parse(png, "p", now).character.name)
    }

    @Test
    fun pngIgnoresOtherTextChunks() {
        val png = pngWithText("Software" to "Paint", "chara" to b64(v2Json), "Comment" to "hello")
        assertEquals("Aria", CharacterCards.parse(png, "p", now).character.name)
    }

    // --- writing ---

    @Test
    fun pngRoundTripKeepsFieldsAndImage() {
        val original = pngWithText("tEXtOther" to "x", "chara" to b64(v2Json))
        val c = CharacterCards.parse(original, "p", now).character
        val exported = CharacterCards.toPng(c, original)

        val chunks = Png.readChunks(exported)
        val texts = Png.textChunks(chunks)
        assertEquals(1, texts.count { it.keyword == "chara" })
        assertEquals(1, texts.count { it.keyword == "ccv3" })
        assertTrue(texts.any { it.keyword == "tEXtOther" })
        assertEquals("IEND", chunks.last().type)
        // image data untouched
        val idat = { png: ByteArray -> Png.readChunks(png).filter { it.type == "IDAT" }.map { it.data.toList() } }
        assertEquals(idat(original), idat(exported))

        val v2 = chunkJson(exported, "chara")
        val v3 = chunkJson(exported, "ccv3")
        assertEquals("chara_card_v2", v2["spec"]!!.jsonPrimitive.content)
        assertEquals("2.0", v2["spec_version"]!!.jsonPrimitive.content)
        assertEquals("chara_card_v3", v3["spec"]!!.jsonPrimitive.content)
        assertEquals("3.0", v3["spec_version"]!!.jsonPrimitive.content)
        assertEquals(v2["data"], v3["data"])

        val again = CharacterCards.parse(exported, "p", now).character
        assertEquals(c.copy(rawJson = null, favorite = false, spec = CardSpec.V3), again.copy(rawJson = null))
    }

    @Test
    fun unknownFieldsSurviveImportExport() {
        val c = parseJson(v2Json).character.copy(description = "edited", tags = listOf("new"))
        val out = Json.parseToJsonElement(CharacterCards.toJson(c)).jsonObject
        val data = out["data"]!!.jsonObject
        val ext = data["extensions"]!!.jsonObject
        assertEquals("""{"keep":[1,2,3]}""", out["top_level_unknown"].toString())
        assertEquals("Aria's book", data["character_book"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(1, ext["regex_scripts"]!!.jsonArray.size)
        assertEquals("""{"nested":true}""", ext["custom_ext"].toString())
        assertEquals("edited", data["description"]!!.jsonPrimitive.content)
        assertEquals("edited", out["description"]!!.jsonPrimitive.content)
        assertEquals("Aria", out["name"]!!.jsonPrimitive.content)
        assertEquals(JsonArray(listOf(JsonPrimitive("new"))), data["tags"])
        // talkativeness unchanged -> original string kept
        assertEquals(JsonPrimitive("0.7"), ext["talkativeness"])
        assertEquals("Aria World", ext["world"]!!.jsonPrimitive.content)
        val depth = ext["depth_prompt"]!!.jsonObject
        assertEquals("Aria loves books.", depth["prompt"]!!.jsonPrimitive.content)
        assertEquals("2", depth["depth"]!!.jsonPrimitive.content)
        assertEquals("user", depth["role"]!!.jsonPrimitive.content)

        // and through a PNG too
        val png = CharacterCards.toPng(c, null)
        val raw = CharacterCards.parse(png, "z", now).character.rawJson!!
        assertTrue("regex_scripts" in raw && "character_book" in raw && "top_level_unknown" in raw)
    }

    @Test
    fun exportUnsetsPrivateFields() {
        val c = parseJson(v2Json.replace("\"data\": {", "\"chat\": \"Aria - 2024\",\n\"data\": {")).character
        assertTrue(c.favorite)
        val out = Json.parseToJsonElement(CharacterCards.toJson(c)).jsonObject
        assertEquals("false", out["fav"]!!.jsonPrimitive.content)
        assertEquals("false", out["data"]!!.jsonObject["extensions"]!!.jsonObject["fav"]!!.jsonPrimitive.content)
        assertNull(out["chat"])

        val internal = Json.parseToJsonElement(CharacterCards.toJson(c, forExport = false)).jsonObject
        assertEquals("true", internal["fav"]!!.jsonPrimitive.content)
        assertNotNull(internal["chat"])
    }

    @Test
    fun newCharacterJsonMatchesStShape() {
        val c = Character(
            id = "n", name = "Nova", description = "d", talkativeness = 0.3f,
            alternateGreetings = listOf("g1"), createdAt = now, updatedAt = now,
        )
        val json = CharacterCards.toJson(c)
        assertTrue(json.startsWith("{\n    \"name\": \"Nova\","), json)
        val out = Json.parseToJsonElement(json).jsonObject
        assertEquals(
            listOf(
                "name", "description", "personality", "scenario", "first_mes", "mes_example", "creatorcomment",
                "avatar", "talkativeness", "fav", "tags", "spec", "spec_version", "data", "create_date",
            ),
            out.keys.toList(),
        )
        val data = out["data"]!!.jsonObject
        assertEquals(
            listOf(
                "name", "description", "personality", "scenario", "first_mes", "mes_example", "creator_notes",
                "system_prompt", "post_history_instructions", "tags", "creator", "character_version",
                "alternate_greetings", "extensions",
            ),
            data.keys.toList(),
        )
        assertEquals(JsonPrimitive("0.3"), out["talkativeness"])
        assertEquals(
            """{"talkativeness":"0.3","fav":false,"world":"","depth_prompt":{"prompt":"","depth":4,"role":"system"}}""",
            data["extensions"].toString(),
        )
        assertEquals("2026-12-20T10:00:00Z", out["create_date"]!!.jsonPrimitive.content)
    }

    @Test
    fun numericTalkativenessStaysNumeric() {
        val c = parseJson("""{"spec":"chara_card_v2","data":{"name":"N","extensions":{"talkativeness":0.25}}}""")
            .character.copy(talkativeness = 0.75f)
        val ext = Json.parseToJsonElement(CharacterCards.toJson(c)).jsonObject["data"]!!.jsonObject["extensions"]!!.jsonObject
        assertEquals("0.75", ext["talkativeness"]!!.jsonPrimitive.content)
        assertFalse(ext["talkativeness"]!!.jsonPrimitive.isString)
    }

    @Test
    fun v3FieldsAreWrittenBack() {
        val c = parseJson(v3Json).character
        val data = Json.parseToJsonElement(CharacterCards.toJson(c)).jsonObject["data"]!!.jsonObject
        assertEquals("Kai", data["nickname"]!!.jsonPrimitive.content)
        assertEquals("Hey everyone.", data["group_only_greetings"]!!.jsonArray.single().jsonPrimitive.content)
        assertEquals(1, data["assets"]!!.jsonArray.size)
        assertEquals("1700000000", data["creation_date"]!!.jsonPrimitive.content)
    }

    @Test
    fun toPngWithoutAvatarUsesPlaceholder() {
        val c = Character(id = "n", name = "Nova", createdAt = now, updatedAt = now)
        val png = CharacterCards.toPng(c, null)
        assertTrue(CharacterCards.isValidPng(png))
        assertEquals("Nova", CharacterCards.parse(png, "x", now).character.name)
        // garbage avatar -> placeholder too
        val png2 = CharacterCards.toPng(c, "not a png".toByteArray())
        assertEquals("Nova", CharacterCards.parse(png2, "x", now).character.name)
    }

    @Test
    fun toPngReplacesExistingCardChunks() {
        val original = pngWithText("chara" to b64(v2Json), "ccv3" to b64(v3Json))
        val c = CharacterCards.parse(original, "p", now).character.copy(name = "Renamed")
        val texts = Png.textChunks(Png.readChunks(CharacterCards.toPng(c, original)))
        assertEquals(2, texts.size)
        assertEquals("Renamed", CharacterCards.parse(CharacterCards.toPng(c, original), "p", now).character.name)
    }

    @Test
    fun unicodeSurvivesPngRoundTrip() {
        val c = Character(
            id = "u", name = "Sakura 桜 🌸", description = "Gadis ceria dari Bandung — «привет»",
            firstMessage = "こんにちは、{{user}}！\n\"quoted\" \\ backslash\ttab",
            alternateGreetings = listOf("🎉 Selamat datang!"),
            createdAt = now, updatedAt = now,
        )
        val again = CharacterCards.parse(CharacterCards.toPng(c, null), "u", now).character
        assertEquals(c.name, again.name)
        assertEquals(c.description, again.description)
        assertEquals(c.firstMessage, again.firstMessage)
        assertEquals(c.alternateGreetings, again.alternateGreetings)

        val fromJson = parseJson(CharacterCards.toJson(c)).character
        assertEquals(c.firstMessage, fromJson.firstMessage)
    }

    @Test
    fun stripCardDataRemovesChunks() {
        val png = pngWithText("chara" to b64(v2Json), "ccv3" to b64(v3Json))
        val stripped = CharacterCards.stripCardData(png)
        assertTrue(CharacterCards.isValidPng(stripped))
        assertNull(CharacterCards.readPngCardJson(stripped))
        assertNotNull(CharacterCards.readPngCardJson(png))
    }

    // --- CharX ---

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private val charxCard = """
        {"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"Risu","first_mes":"Hi",
        "assets":[
          {"type":"emotion","uri":"embeded://assets/emotion/happy.png","name":"happy","ext":"png"},
          {"type":"icon","uri":"embeded://assets/icon/other.png","name":"other","ext":"png"},
          {"type":"icon","uri":"embeded://assets/icon/main.png","name":"main","ext":"png"}
        ],"extensions":{}}}
    """.trimIndent()

    @Test
    fun charxWithMainIcon() {
        val icon = Png.placeholder(3, 3)
        val bytes = zip(
            "card.json" to charxCard.toByteArray(),
            "assets/icon/other.png" to Png.placeholder(2, 2),
            "assets/icon/main.png" to icon,
        )
        val parsed = CharacterCards.parse(bytes, "c", now, "risu.charx")
        assertEquals(CardFileFormat.CharX, parsed.format)
        assertEquals("Risu", parsed.character.name)
        assertEquals(CardSpec.V3, parsed.character.spec)
        assertContentEquals(icon, parsed.avatarPng)
        assertNull(parsed.avatarImage)
    }

    @Test
    fun charxWithNonPngIconReturnsRawImage() {
        val card = charxCard.replace("main.png", "main.webp").replace("\"name\":\"main\",\"ext\":\"png\"", "\"name\":\"main\",\"ext\":\"webp\"")
        val webp = "RIFF....WEBP".toByteArray()
        val parsed = CharacterCards.parse(zip("card.json" to card.toByteArray(), "assets/icon/main.webp" to webp), "c", now)
        assertNull(parsed.avatarPng)
        assertContentEquals(webp, parsed.avatarImage)
    }

    @Test
    fun charxSelfExtractingAndMissingCard() {
        val sfx = "MZ stub".toByteArray() + zip("card.json" to charxCard.toByteArray())
        assertEquals("Risu", CharacterCards.parse(sfx, "c", now).character.name)
        assertFailsWith<CardParseException> { CharacterCards.parse(zip("other.json" to "{}".toByteArray()), "c", now) }
        assertFailsWith<CardParseException> {
            CharacterCards.parse(zip("card.json" to """{"data":{"name":"x"}}""".toByteArray()), "c", now)
        }
    }

    @Test
    fun embeddedUriNormalization() {
        assertEquals("assets/icon/main.png", CharX.embeddedZipPath("embeded://assets/icon/main.png"))
        assertEquals("assets/a.png", CharX.embeddedZipPath("embedded://./assets/x/../a.png"))
        assertEquals("a.png", CharX.embeddedZipPath("__asset:/a.png"))
        assertNull(CharX.embeddedZipPath("embeded://../etc/passwd"))
        assertNull(CharX.embeddedZipPath("ccdefault:"))
    }

    // --- broken input ---

    @Test
    fun brokenInputThrowsCardParseException() {
        val cases = listOf(
            ByteArray(0),
            "hello world".toByteArray(),
            "{not json".toByteArray(),
            "[1,2,3]".toByteArray(),
            "{\"foo\":1}".toByteArray(),
            Png.placeholder(2, 2), // PNG without card data
            Png.placeholder(2, 2).copyOf(30), // truncated PNG
            pngWithText("chara" to "!!!notbase64-json!!!"),
            pngWithText("chara" to b64("[\"array\"]")),
            byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3), // broken zip
            ByteArray(64) { (it * 37).toByte() },
        )
        for (bytes in cases) {
            assertFailsWith<CardParseException>("input ${bytes.take(12)}") { CharacterCards.parse(bytes, "x", now) }
        }
    }
}
