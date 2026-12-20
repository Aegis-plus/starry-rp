package com.aegisplus.starry.core.data.di

import com.aegisplus.starry.core.llm.LlmClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** F1 (owner: agent B). Provides the LLM client. */
@Module
@InstallIn(SingletonComponent::class)
internal object LlmModule {
    @Provides
    @Singleton
    fun llmClient(): LlmClient = LlmClient.create()
}
