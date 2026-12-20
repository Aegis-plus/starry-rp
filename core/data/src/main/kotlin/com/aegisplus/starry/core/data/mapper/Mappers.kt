package com.aegisplus.starry.core.data.mapper

import com.aegisplus.starry.core.database.entity.CharacterEntity
import com.aegisplus.starry.core.database.entity.ChatPreviewRow
import com.aegisplus.starry.core.database.entity.PersonaEntity
import com.aegisplus.starry.core.model.CardSpec
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ChatPreview
import com.aegisplus.starry.core.model.DepthPrompt
import com.aegisplus.starry.core.model.Persona
import com.aegisplus.starry.core.model.PersonaPosition
import com.aegisplus.starry.core.model.Role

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

internal fun ChatPreviewRow.toModel() = ChatPreview(
    chat = Chat(
        id = chat.id,
        title = chat.title,
        characterId = chat.characterId,
        groupId = chat.groupId,
        personaId = chat.personaId,
        createdAt = chat.createdAt,
        updatedAt = chat.updatedAt,
        messageCount = chat.messageCount,
        metadataJson = chat.metadataJson,
    ),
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
