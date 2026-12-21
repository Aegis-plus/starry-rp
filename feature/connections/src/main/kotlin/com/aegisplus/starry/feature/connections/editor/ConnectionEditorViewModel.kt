package com.aegisplus.starry.feature.connections.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.aegisplus.starry.core.data.repository.ConnectionRepository
import com.aegisplus.starry.core.llm.ConnectionTestResult
import com.aegisplus.starry.core.llm.LlmClient
import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.ModelInfo
import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.ConnectionProfile
import com.aegisplus.starry.core.model.SamplerSettings
import com.aegisplus.starry.feature.connections.label
import com.aegisplus.starry.feature.connections.navigation.ConnectionEditorDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class ConnectionEditorState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val profile: ConnectionProfile = ConnectionProfile(UUID.randomUUID().toString(), "", ApiProvider.OpenRouter),
    /** Typed API key; blank = keep the saved one. Never pre-filled with the saved key. */
    val apiKeyInput: String = "",
    val hasSavedKey: Boolean = false,
    val models: List<ModelInfo> = emptyList(),
    val modelsLoading: Boolean = false,
    val modelsError: String? = null,
    val testing: Boolean = false,
    val testResult: ConnectionTestResult? = null,
    /** Set once saved or deleted: the screen closes. */
    val finished: Boolean = false,
)

@HiltViewModel
class ConnectionEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ConnectionRepository,
    private val llm: LlmClient,
) : ViewModel() {
    private val profileId = savedStateHandle.toRoute<ConnectionEditorDestination>().profileId
    private val _state = MutableStateFlow(ConnectionEditorState())
    val state: StateFlow<ConnectionEditorState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            val existing = profileId?.let { id -> repository.profiles.first().firstOrNull { it.id == id } }
            _state.update {
                if (existing == null) {
                    it.copy(loaded = true)
                } else {
                    it.copy(
                        loaded = true,
                        isNew = false,
                        profile = existing,
                        hasSavedKey = repository.hasApiKey(existing.id),
                    )
                }
            }
        }
    }

    fun edit(transform: (ConnectionProfile) -> ConnectionProfile) =
        _state.update { it.copy(profile = transform(it.profile), testResult = null) }

    fun editSampler(transform: (SamplerSettings) -> SamplerSettings) = edit { it.copy(sampler = transform(it.sampler)) }

    fun setProvider(provider: ApiProvider) = _state.update { state ->
        val old = state.profile
        if (old.provider == provider) return@update state
        val keepUrl = old.baseUrl.isNotBlank() && old.baseUrl != old.provider.defaultBaseUrl
        state.copy(
            profile = old.copy(
                provider = provider,
                baseUrl = if (keepUrl) old.baseUrl else provider.defaultBaseUrl,
                model = "",
            ),
            models = emptyList(),
            modelsError = null,
            testResult = null,
        )
    }

    fun setApiKeyInput(value: String) = _state.update { it.copy(apiKeyInput = value, testResult = null) }

    fun clearSavedKey() {
        val id = _state.value.profile.id
        viewModelScope.launch {
            if (!_state.value.isNew) repository.setApiKey(id, null)
            _state.update { it.copy(hasSavedKey = false, apiKeyInput = "") }
        }
    }

    fun fetchModels() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(modelsLoading = true, modelsError = null) }
            val result = runCatching { llm.listModels(connection()) }
            _state.update { state ->
                result.fold(
                    onSuccess = { models ->
                        state.copy(modelsLoading = false, models = models.sortedBy { it.id.lowercase() })
                    },
                    onFailure = { e -> state.copy(modelsLoading = false, modelsError = e.userMessage()) },
                )
            }
        }
    }

    fun test() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(testing = true, testResult = null) }
            val result = runCatching { llm.testConnection(connection()) }
                .getOrElse { ConnectionTestResult.Failure(it.userMessage()) }
            _state.update { it.copy(testing = false, testResult = result) }
        }
    }

    fun save() {
        val state = _state.value
        val profile = state.profile.let { p ->
            p.copy(name = p.name.trim().ifBlank { p.provider.label() }, baseUrl = p.baseUrl.trim(), model = p.model.trim())
        }
        viewModelScope.launch {
            repository.save(profile)
            if (state.apiKeyInput.isNotBlank()) repository.setApiKey(profile.id, state.apiKeyInput)
            if (state.isNew) repository.setActive(profile.id)
            _state.update { it.copy(finished = true) }
        }
    }

    fun delete() {
        val state = _state.value
        viewModelScope.launch {
            if (!state.isNew) repository.delete(state.profile.id)
            _state.update { it.copy(finished = true) }
        }
    }

    /** Current (unsaved) settings, with the typed key or else the saved one. */
    private suspend fun connection(): LlmConnection {
        val state = _state.value
        val saved = repository.connectionFor(state.profile.copy(baseUrl = state.profile.baseUrl.trim()))
        return if (state.apiKeyInput.isNotBlank()) saved.copy(apiKey = state.apiKeyInput.trim()) else saved
    }

    private fun Throwable.userMessage(): String =
        (this as? LlmException)?.message ?: message ?: this::class.simpleName.orEmpty()
}
