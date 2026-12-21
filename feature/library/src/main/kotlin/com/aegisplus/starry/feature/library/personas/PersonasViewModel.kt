package com.aegisplus.starry.feature.library.personas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aegisplus.starry.core.data.repository.PersonaRepository
import com.aegisplus.starry.core.model.Persona
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PersonasViewModel @Inject constructor(private val repository: PersonaRepository) : ViewModel() {
    val personas: StateFlow<List<Persona>?> =
        repository.personas.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Saves [persona]; a blank id creates a new one. */
    fun save(persona: Persona) {
        viewModelScope.launch {
            if (persona.id.isBlank()) {
                val created = repository.create(persona.name, persona.description)
                repository.save(persona.copy(id = created.id, isDefault = created.isDefault))
            } else {
                repository.save(persona)
            }
        }
    }

    fun setDefault(id: String) {
        viewModelScope.launch { repository.setDefault(id) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repository.delete(id) }
    }
}
