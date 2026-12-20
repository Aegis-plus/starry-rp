package com.aegisplus.starry.core.generation.di

import com.aegisplus.starry.core.generation.AndroidGenerationHost
import com.aegisplus.starry.core.generation.GenerationHost
import com.aegisplus.starry.core.prompt.PromptEngine
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class GenerationModule {
    @Binds abstract fun host(impl: AndroidGenerationHost): GenerationHost

    companion object {
        /** core:prompt is JVM-pure (no Hilt), so its engine is provided here. */
        @Provides
        @Singleton
        fun promptEngine(): PromptEngine = PromptEngine.create()
    }
}
