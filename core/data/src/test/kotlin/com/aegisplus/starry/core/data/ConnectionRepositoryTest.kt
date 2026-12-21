package com.aegisplus.starry.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.aegisplus.starry.core.data.repository.ApiKeyVault
import com.aegisplus.starry.core.data.repository.ConnectionProfileCodec
import com.aegisplus.starry.core.data.repository.DataStoreConnectionRepository
import com.aegisplus.starry.core.datastore.ConnectionsDataSource
import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.ConnectionProfile
import com.aegisplus.starry.core.model.SamplerSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConnectionRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class FakeVault : ApiKeyVault {
        val map = mutableMapOf<String, String>()
        override suspend fun put(name: String, value: String) { map[name] = value }
        override suspend fun get(name: String) = map[name]
        override suspend fun remove(name: String) { map.remove(name) }
        override suspend fun has(name: String) = name in map
    }

    private val vault = FakeVault()
    private val repository by lazy {
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "connections.preferences_pb") }
        DataStoreConnectionRepository(ConnectionsDataSource(store), vault)
    }

    @After fun tearDown() = scope.cancel()

    private val kobold = ConnectionProfile(
        id = "p1",
        name = "Kobold",
        provider = ApiProvider.KoboldCpp,
        sampler = SamplerSettings(temperature = 0.7, seed = 9, stopStrings = listOf("\n###")),
        instructTemplate = "ChatML",
    )
    private val claude = ConnectionProfile(id = "p2", name = "Claude", provider = ApiProvider.Claude, model = "claude-x", useSystemPrompt = true)

    @Test fun codecRoundTripsEveryField() {
        val profiles = listOf(kobold, claude.copy(systemPrompt = "Be brief", showReasoning = false, promptPreset = "Default"))
        assertEquals(profiles, ConnectionProfileCodec.decode(ConnectionProfileCodec.encode(profiles)))
    }

    @Test fun codecSkipsBrokenProfilesAndUnknownProviders() {
        val text = """{"version":1,"profiles":[{"id":"a","provider":"Nope"},{"id":"b"},{"id":"c","provider":"Ollama","future":1}]}"""
        val decoded = ConnectionProfileCodec.decode(text)
        assertEquals(listOf("c"), decoded.map { it.id })
        assertEquals(ApiProvider.Ollama.defaultBaseUrl, decoded.single().baseUrl)
        assertEquals(emptyList(), ConnectionProfileCodec.decode("garbage"))
    }

    @Test fun saveActivateDelete() = runBlocking {
        assertNull(repository.activeProfile.first())
        repository.save(kobold)
        repository.save(claude)
        assertEquals(listOf(kobold, claude), repository.profiles.first())
        assertEquals(kobold, repository.activeProfile.first())

        repository.setActive("p2")
        assertEquals(claude, repository.activeProfile.first())

        val renamed = claude.copy(name = "Claude 2")
        repository.save(renamed)
        assertEquals(listOf(kobold, renamed), repository.profiles.first())

        repository.setApiKey("p2", "  sk-ant-123 ")
        assertTrue(repository.hasApiKey("p2"))
        assertEquals("sk-ant-123", repository.connectionFor(renamed).apiKey)
        assertTrue(repository.connectionFor(renamed).useSystemPrompt)

        repository.delete("p2")
        assertEquals(listOf(kobold), repository.profiles.first())
        assertEquals(kobold, repository.activeProfile.first())
        assertFalse(repository.hasApiKey("p2"))
    }

    @Test fun blankKeyClears() = runBlocking {
        repository.setApiKey("p1", "key")
        repository.setApiKey("p1", "   ")
        assertFalse(repository.hasApiKey("p1"))
        assertNull(repository.connectionFor(kobold).apiKey)
    }
}
