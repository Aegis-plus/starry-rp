package com.aegisplus.starry.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

/** DataStore holding connection profiles (file `connections`). No secrets: API keys live in [SecretStore]. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ConnectionPreferences

/** Raw stored connection data; the JSON format belongs to core:data's ConnectionRepository. */
data class StoredConnections(val profilesJson: String? = null, val activeId: String? = null)

@Singleton
class ConnectionsDataSource @Inject constructor(
    @param:ConnectionPreferences private val dataStore: DataStore<Preferences>,
) {
    val data: Flow<StoredConnections> = dataStore.data.map { p ->
        StoredConnections(profilesJson = p[PROFILES], activeId = p[ACTIVE_ID])
    }

    /** Atomically replaces the stored data with [transform] of the current data. */
    suspend fun update(transform: (StoredConnections) -> StoredConnections) {
        dataStore.edit { p ->
            val next = transform(StoredConnections(p[PROFILES], p[ACTIVE_ID]))
            if (next.profilesJson == null) p.remove(PROFILES) else p[PROFILES] = next.profilesJson
            if (next.activeId == null) p.remove(ACTIVE_ID) else p[ACTIVE_ID] = next.activeId
        }
    }

    private companion object {
        val PROFILES = stringPreferencesKey("profiles_json")
        val ACTIVE_ID = stringPreferencesKey("active_profile_id")
    }
}
