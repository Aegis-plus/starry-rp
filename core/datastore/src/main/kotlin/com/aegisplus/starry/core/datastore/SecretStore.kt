package com.aegisplus.starry.core.datastore

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores API keys encrypted with Tink AEAD. The keyset is wrapped by an
 * Android Keystore master key, so secrets cannot be read off a copied data dir.
 *
 * Secrets live in their own SharedPreferences file, which is excluded from
 * Android backup (see the app's backup rules).
 */
@Singleton
class SecretStore internal constructor(
    private val context: Context,
    private val io: CoroutineDispatcher,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context, Dispatchers.IO)

    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFS)
            .withKeyTemplate(KeyTemplate.createFrom(PredefinedAeadParameters.AES256_GCM))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    suspend fun put(key: String, value: String) = withContext(io) {
        val cipher = aead.encrypt(value.toByteArray(), key.toByteArray())
        prefs.edit { putString(key, Base64.encodeToString(cipher, Base64.NO_WRAP)) }
    }

    suspend fun get(key: String): String? = withContext(io) {
        val stored = prefs.getString(key, null) ?: return@withContext null
        runCatching {
            String(aead.decrypt(Base64.decode(stored, Base64.NO_WRAP), key.toByteArray()))
        }.getOrNull()
    }

    suspend fun remove(key: String) = withContext(io) { prefs.edit { remove(key) } }

    suspend fun has(key: String): Boolean = withContext(io) { prefs.contains(key) }

    private companion object {
        const val PREFS = "starry_secrets"
        const val KEYSET_PREFS = "starry_secrets_keyset"
        const val KEYSET_NAME = "starry_secrets_keyset"
        const val MASTER_KEY_URI = "android-keystore://starry_secrets_master_key"
    }
}
