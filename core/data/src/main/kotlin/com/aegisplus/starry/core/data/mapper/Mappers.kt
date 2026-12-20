package com.aegisplus.starry.core.data.mapper

import com.aegisplus.starry.core.database.entity.CharacterEntity
import com.aegisplus.starry.core.database.entity.ChatEntity
import com.aegisplus.starry.core.database.entity.ChatPreviewRow
import com.aegisplus.starry.core.database.entity.MessageEntity
import com.aegisplus.starry.core.database.entity.MessageWithSwipes
import com.aegisplus.starry.core.database.entity.PersonaEntity
import com.aegisplus.starry.core.database.entity.SwipeEntity
import com.aegisplus.starry.core.model.CardSpec
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.ChatPreview
import com.aegisplus.starry.core.model.DepthPrompt
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.Persona
import com.aegisplus.starry.core.model.PersonaPosition
import com.aegisplus.starry.core.model.Role
import com.aegisplus.starry.core.model.Swipe

internal fun CharacterEntity.toModel() = Character(
    id = id,
    name = name,
    nickname = nickname,
    description = description,
    personality = personality,
    scenario = scenario,
    firstMessage = firstMessage,
    messageExamples = messageExamples,
    creatorNotes = creatorNotes,
    systemPrompt = systemPrompt,
    postHistoryInstructions = postHistoryInstructions,
    alternateGreetings = alternateGreetings,
    groupOnlyGreetings = groupOnlyGreetings,
    tags = tags,
    creator = creator,
    characterVersion = characterVersion,
    talkativeness = talkativeness,
    favorite = favorite,
    depthPrompt = DepthPrompt(depthPrompt, depthPromptDepth, Role.fromSt(depthPromptRole)),
    linkedWorldId = linkedWorldId,
    avatarPath = avatarPath,
    spec = CardSpec.entries.firstOrNull { it.name == spec } ?: CardSpec.V2,
    rawJson = rawJson,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastChatAt = lastChatAt,
)

internal fun Character.toEntity() = CharacterEntity(
    id = id,
    name = name,
    nickname = nickname,
    description = description,
    personality = personality,
    scenario = scenario,
    firstMessage = firstMessage,
    messageExamples = messageExamples,
    creatorNotes = creatorNotes,
    systemPrompt = systemPrompt,
    postHistoryInstructions = postHistoryInstructions,
    alternateGreetings = alternateGreetings,
    groupOnlyGreetings = groupOnlyGreetings,
    tags = tags,
    creator = creator,
    characterVersion = characterVersion,
    talkativeness = talkativeness,
    favorite = favorite,
    depthPrompt = depthPrompt.prompt,
    depthPromptDepth = depthPrompt.depth,
    depthPromptRole = depthPrompt.role.stValue,
    linkedWorldId = linkedWorldId,
    avatarPath = avatarPath,
    spec = spec.name,
    rawJson = rawJson,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastChatAt = lastChatAt,
)

internal fun ChatEntity.toModel() = Chat(
    id = id,
    title = title,
    characterId = characterId,
    groupId = groupId,
    personaId = personaId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    messageCount = messageCount,
    metadataJson = metadataJson,
)

internal fun ChatPreviewRow.toModel() = ChatPreview(
    chat = chat.toModel(),
    displayName = displayName ?: chat.title,
    avatarPath = avatarPath,
    lastMessage = lastMessage,
)

internal fun PersonaEntity.toModel() = Persona(
    id = id,
    name = name,
    description = description,
    position = PersonaPosition.fromSt(position),
    depth = depth,
    role = Role.fromSt(role),
    avatarPath = avatarPath,
    worldId = worldId,
    isDefault = isDefault,
)

internal fun Persona.toEntity() = PersonaEntity(
    id = id,
    name = name,
    description = description,
    position = position.stValue,
    depth = depth,
    role = role.stValue,
    avatarPath = avatarPath,
    worldId = worldId,
    isDefault = isDefault,
)

/** Stored value of [MessageEntity.role]. */
internal val MessageRole.dbValue: String
    get() = when (this) {
        MessageRole.User -> "user"
        MessageRole.Character -> "character"
        MessageRole.System -> "system"
    }

internal fun messageRoleOf(dbValue: String): MessageRole = when (dbValue) {
    "user" -> MessageRole.User
    "system" -> MessageRole.System
    else -> MessageRole.Character
}

internal fun SwipeEntity.toModel() = Swipe(
    text = text,
    reasoning = reasoning,
    reasoningDurationMs = reasoningDurationMs,
    genStarted = genStarted,
    genFinished = genFinished,
    api = api,
    model = model,
    tokenCount = tokenCount,
    infoJson = infoJson,
)

internal fun Swipe.toEntity(messageId: Long, index: Int) = SwipeEntity(
    messageId = messageId,
    index = index,
    text = text,
    reasoning = reasoning,
    reasoningDurationMs = reasoningDurationMs,
    genStarted = genStarted,
    genFinished = genFinished,
    api = api,
    model = model,
    tokenCount = tokenCount,
    infoJson = infoJson,
)

internal fun MessageWithSwipes.toModel(): ChatMessage {
    val sorted = swipes.sortedBy { it.index }.map { it.toModel() }
    // A message always has at least one swipe; tolerate broken rows instead of crashing.
    val safe = sorted.ifEmpty { listOf(Swipe(text = "")) }
    return ChatMessage(
        id = message.id,
        chatId = message.chatId,
        position = message.position,
        senderName = message.senderName,
        role = messageRoleOf(message.role),
        characterId = message.characterId,
        swipes = safe,
        activeSwipe = message.activeSwipe.coerceIn(0, safe.lastIndex),
        hidden = message.hidden,
        sendDate = message.sendDate,
        extraJson = message.extraJson,
    )
}

internal fun ChatMessage.toEntity() = MessageEntity(
    id = id,
    chatId = chatId,
    position = position,
    senderName = senderName,
    role = role.dbValue,
    characterId = characterId,
    forceAvatar = null,
    activeSwipe = activeSwipe,
    hidden = hidden,
    bookmark = null,
    sendDate = sendDate,
    extraJson = extraJson,
)
