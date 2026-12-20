package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.data.mapper.toModel
import com.aegisplus.starry.core.database.dao.ChatDao
import com.aegisplus.starry.core.model.ChatPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

interface ChatRepository {
    /** Most recently updated chats, for the Chats tab. */
    fun observeRecentChats(limit: Int = 50): Flow<List<ChatPreview>>
    suspend fun deleteChat(id: String)
}

@Singleton
internal class RoomChatRepository @Inject constructor(
    private val dao: ChatDao,
) : ChatRepository {
    override fun observeRecentChats(limit: Int) =
        dao.observeRecent(limit).map { rows -> rows.map { it.toModel() } }

    override suspend fun deleteChat(id: String) = dao.deleteChat(id)
}
