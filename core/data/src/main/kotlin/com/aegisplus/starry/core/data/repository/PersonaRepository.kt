package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.common.newId
import com.aegisplus.starry.core.data.mapper.toEntity
import com.aegisplus.starry.core.data.mapper.toModel
import com.aegisplus.starry.core.database.dao.PersonaDao
import com.aegisplus.starry.core.model.Persona
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F1 CONTRACT. The user's personas. UI owner: agent A (Library tab); agent D reads
 * [defaultPersona] for generation.
 */
interface PersonaRepository {
    /** Default persona first, then by name. */
    val personas: Flow<List<Persona>>

    /** The persona used for new chats. Falls back to [FALLBACK] when none is saved. */
    val defaultPersona: Flow<Persona>

    suspend fun save(persona: Persona)
    suspend fun delete(id: String)
    suspend fun setDefault(id: String)

    /** Creates a persona; the first one becomes default. */
    suspend fun create(name: String, description: String = ""): Persona

    companion object {
        /** ST's default user name when nothing is configured. */
        val FALLBACK = Persona(id = "default-user", name = "User", isDefault = true)
    }
}

@Singleton
internal class RoomPersonaRepository @Inject constructor(
    private val dao: PersonaDao,
) : PersonaRepository {
    override val personas = dao.observeAll().map { list -> list.map { it.toModel() } }

    override val defaultPersona = personas.map { list ->
        list.firstOrNull { it.isDefault } ?: list.firstOrNull() ?: PersonaRepository.FALLBACK
    }

    override suspend fun save(persona: Persona) = dao.upsert(persona.toEntity())

    override suspend fun delete(id: String) = dao.delete(id)

    override suspend fun setDefault(id: String) = dao.setDefault(id)

    override suspend fun create(name: String, description: String): Persona {
        val first = personas.first().isEmpty()
        val persona = Persona(id = newId(), name = name.trim(), description = description, isDefault = first)
        dao.upsert(persona.toEntity())
        return persona
    }
}
