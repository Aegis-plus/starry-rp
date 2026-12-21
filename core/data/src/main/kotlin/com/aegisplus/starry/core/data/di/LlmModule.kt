package com.aegisplus.starry.core.data.di

import com.aegisplus.starry.core.data.repository.ApiKeyVault
import com.aegisplus.starry.core.data.repository.SecretStoreApiKeyVault
import com.aegisplus.starry.core.llm.LlmClient
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** F1 (owner: agent B). Provides the LLM client and API key storage. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class LlmModule {
    @Binds abstract fun apiKeyVault(impl: SecretStoreApiKeyVault): ApiKeyVault

    companion object {
        @Provides
        @Singleton
        fun llmClient(): LlmClient = LlmClient.create()
    }
}
