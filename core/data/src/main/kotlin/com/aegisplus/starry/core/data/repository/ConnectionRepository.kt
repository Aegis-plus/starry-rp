package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.model.ConnectionProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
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

/** Placeholder until agent B lands the DataStore + SecretStore implementation. */
@Singleton
internal class InMemoryConnectionRepository @Inject constructor() : ConnectionRepository {
    private val all = MutableStateFlow<List<ConnectionProfile>>(emptyList())
    private val activeId = MutableStateFlow<String?>(null)
    private val keys = mutableMapOf<String, String>()

    override val profiles: Flow<List<ConnectionProfile>> = all
    override val activeProfile = combine(all, activeId) { list, id -> list.firstOrNull { it.id == id } ?: list.firstOrNull() }

    override suspend fun save(profile: ConnectionProfile) =
        all.update { list -> list.filterNot { it.id == profile.id } + profile }

    override suspend fun delete(id: String) = all.update { list -> list.filterNot { it.id == id } }
    override suspend fun setActive(id: String) { activeId.value = id }
    override suspend fun setApiKey(profileId: String, apiKey: String?) {
        if (apiKey.isNullOrBlank()) keys.remove(profileId) else keys[profileId] = apiKey
    }

    override suspend fun hasApiKey(profileId: String) = profileId in keys
    override suspend fun connectionFor(profile: ConnectionProfile) =
        LlmConnection(profile.provider, profile.baseUrl, keys[profile.id], profile.model)
}
