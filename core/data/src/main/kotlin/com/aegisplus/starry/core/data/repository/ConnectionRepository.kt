package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.datastore.ConnectionsDataSource
import com.aegisplus.starry.core.datastore.SecretStore
import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.ConnectionProfile
import com.aegisplus.starry.core.model.SamplerSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F1 CONTRACT (owner: agent B). Saved connection profiles + their API keys (SecretStore).
 */
interface ConnectionRepository {
    val profiles: Flow<List<ConnectionProfile>>

    /** The profile used for generation; null when none is set up yet. */
    val activeProfile: Flow<ConnectionProfile?>

    suspend fun save(profile: ConnectionProfile)
    suspend fun delete(id: String)
    suspend fun setActive(id: String)

    /** Stores (or clears, when null/blank) the profile's API key, encrypted. */
    suspend fun setApiKey(profileId: String, apiKey: String?)
    suspend fun hasApiKey(profileId: String): Boolean

    /** Connection for core:llm, with the decrypted API key. */
    suspend fun connectionFor(profile: ConnectionProfile): LlmConnection
}

/** Where API keys are kept. Production: [SecretStore] (Tink + Android Keystore). */
internal interface ApiKeyVault {
    suspend fun put(name: String, value: String)
    suspend fun get(name: String): String?
    suspend fun remove(name: String)
    suspend fun has(name: String): Boolean
}

internal class SecretStoreApiKeyVault @Inject constructor(private val store: SecretStore) : ApiKeyVault {
    override suspend fun put(name: String, value: String) = store.put(name, value)
    override suspend fun get(name: String) = store.get(name)
    override suspend fun remove(name: String) = store.remove(name)
    override suspend fun has(name: String) = store.has(name)
}

/** Profiles as JSON in the `connections` DataStore, keys in [ApiKeyVault]. */
@Singleton
internal class DataStoreConnectionRepository @Inject constructor(
    private val dataSource: ConnectionsDataSource,
    private val keys: ApiKeyVault,
) : ConnectionRepository {

    override val profiles: Flow<List<ConnectionProfile>> =
        dataSource.data.map { ConnectionProfileCodec.decode(it.profilesJson) }.distinctUntilChanged()

    override val activeProfile: Flow<ConnectionProfile?> = dataSource.data.map { stored ->
        val list = ConnectionProfileCodec.decode(stored.profilesJson)
        list.firstOrNull { it.id == stored.activeId } ?: list.firstOrNull()
    }.distinctUntilChanged()

    override suspend fun save(profile: ConnectionProfile) = dataSource.update { stored ->
        val list = ConnectionProfileCodec.decode(stored.profilesJson)
        val index = list.indexOfFirst { it.id == profile.id }
        val next = if (index >= 0) list.toMutableList().apply { set(index, profile) } else list + profile
        stored.copy(profilesJson = ConnectionProfileCodec.encode(next))
    }

    override suspend fun delete(id: String) {
        dataSource.update { stored ->
            val list = ConnectionProfileCodec.decode(stored.profilesJson).filterNot { it.id == id }
            stored.copy(
                profilesJson = ConnectionProfileCodec.encode(list),
                activeId = stored.activeId.takeIf { it != id },
            )
        }
        keys.remove(secretName(id))
    }

    override suspend fun setActive(id: String) = dataSource.update { it.copy(activeId = id) }

    override suspend fun setApiKey(profileId: String, apiKey: String?) {
        val key = apiKey?.trim()
        if (key.isNullOrEmpty()) keys.remove(secretName(profileId)) else keys.put(secretName(profileId), key)
    }

    override suspend fun hasApiKey(profileId: String): Boolean = keys.has(secretName(profileId))

    override suspend fun connectionFor(profile: ConnectionProfile) = LlmConnection(
        provider = profile.provider,
        baseUrl = profile.baseUrl,
        apiKey = keys.get(profile.apiKeySecretName),
        model = profile.model,
        useSystemPrompt = profile.useSystemPrompt,
        includeReasoning = profile.showReasoning,
    )

    /** Same name as [ConnectionProfile.apiKeySecretName], for when only the id is known. */
    private fun secretName(profileId: String) =
        ConnectionProfile(id = profileId, name = "", provider = ApiProvider.CustomOpenAI).apiKeySecretName
}

/**
 * JSON format of stored profiles (versioned, unknown keys ignored). A profile that fails to
 * decode is skipped instead of losing the whole list.
 */
internal object ConnectionProfileCodec {
    private const val VERSION = 1
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Serializable
    private data class Stored(val version: Int = VERSION, val profiles: List<JsonElement> = emptyList())

    @Serializable
    private data class ProfileDto(
        val id: String,
        val name: String = "",
        val provider: String,
        val baseUrl: String? = null,
        val model: String = "",
        val sampler: SamplerDto = SamplerDto(),
        val instructTemplate: String? = null,
        val contextTemplate: String? = null,
        val promptPreset: String? = null,
        val systemPrompt: String? = null,
        val useSystemPrompt: Boolean = false,
        val showReasoning: Boolean = true,
    )

    @Serializable
    private data class SamplerDto(
        val temperature: Double = 1.0,
        val topP: Double = 1.0,
        val topK: Int = 0,
        val minP: Double = 0.0,
        val frequencyPenalty: Double = 0.0,
        val presencePenalty: Double = 0.0,
        val repetitionPenalty: Double = 1.0,
        val maxTokens: Int = 300,
        val contextSize: Int = 8192,
        val streaming: Boolean = true,
        val seed: Long? = null,
        val stopStrings: List<String> = emptyList(),
    )

    fun encode(profiles: List<ConnectionProfile>): String = json.encodeToString(
        Stored.serializer(),
        Stored(VERSION, profiles.map { json.encodeToJsonElement(ProfileDto.serializer(), it.toDto()) }),
    )

    fun decode(text: String?): List<ConnectionProfile> {
        if (text.isNullOrBlank()) return emptyList()
        val elements = runCatching { json.decodeFromString(Stored.serializer(), text).profiles }
            .recoverCatching { (json.parseToJsonElement(text) as? JsonArray).orEmpty() }
            .getOrDefault(emptyList())
        return elements.mapNotNull { element ->
            runCatching { json.decodeFromJsonElement(ProfileDto.serializer(), element).toModel() }.getOrNull()
        }
    }

    private fun ConnectionProfile.toDto() = ProfileDto(
        id = id,
        name = name,
        provider = provider.name,
        baseUrl = baseUrl,
        model = model,
        sampler = with(sampler) {
            SamplerDto(
                temperature, topP, topK, minP, frequencyPenalty, presencePenalty, repetitionPenalty,
                maxTokens, contextSize, streaming, seed, stopStrings,
            )
        },
        instructTemplate = instructTemplate,
        contextTemplate = contextTemplate,
        promptPreset = promptPreset,
        systemPrompt = systemPrompt,
        useSystemPrompt = useSystemPrompt,
        showReasoning = showReasoning,
    )

    private fun ProfileDto.toModel(): ConnectionProfile? {
        val provider = ApiProvider.entries.firstOrNull { it.name == provider } ?: return null
        return ConnectionProfile(
            id = id,
            name = name,
            provider = provider,
            baseUrl = baseUrl ?: provider.defaultBaseUrl,
            model = model,
            sampler = with(sampler) {
                SamplerSettings(
                    temperature = temperature,
                    topP = topP,
                    topK = topK,
                    minP = minP,
                    frequencyPenalty = frequencyPenalty,
                    presencePenalty = presencePenalty,
                    repetitionPenalty = repetitionPenalty,
                    maxTokens = maxTokens,
                    contextSize = contextSize,
                    streaming = streaming,
                    seed = seed,
                    stopStrings = stopStrings,
                )
            },
            instructTemplate = instructTemplate,
            contextTemplate = contextTemplate,
            promptPreset = promptPreset,
            systemPrompt = systemPrompt,
            useSystemPrompt = useSystemPrompt,
            showReasoning = showReasoning,
        )
    }
}
