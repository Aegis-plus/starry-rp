package com.aegisplus.starry.core.data.di

import com.aegisplus.starry.core.data.repository.CharacterRepository
import com.aegisplus.starry.core.data.repository.ChatRepository
import com.aegisplus.starry.core.data.repository.ConnectionRepository
import com.aegisplus.starry.core.data.repository.DataStoreConnectionRepository
import com.aegisplus.starry.core.data.repository.MessageRepository
import com.aegisplus.starry.core.data.repository.PersonaRepository
import com.aegisplus.starry.core.data.repository.RoomPersonaRepository
import com.aegisplus.starry.core.data.repository.DataStoreSettingsRepository
import com.aegisplus.starry.core.data.repository.RoomCharacterRepository
import com.aegisplus.starry.core.data.repository.RoomChatRepository
import com.aegisplus.starry.core.data.repository.RoomMessageRepository
import com.aegisplus.starry.core.data.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DataModule {
    @Binds abstract fun characters(impl: RoomCharacterRepository): CharacterRepository
    @Binds abstract fun chats(impl: RoomChatRepository): ChatRepository
    @Binds abstract fun messages(impl: RoomMessageRepository): MessageRepository
    @Binds abstract fun connections(impl: DataStoreConnectionRepository): ConnectionRepository
    @Binds abstract fun personas(impl: RoomPersonaRepository): PersonaRepository
    @Binds abstract fun settings(impl: DataStoreSettingsRepository): SettingsRepository

    companion object {
        @Provides fun clock(): Clock = Clock.systemDefaultZone()
    }
}
