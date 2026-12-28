package com.seyone22.cook.data.repository.chat

import com.seyone22.cook.data.model.ChatMessage
import com.seyone22.cook.data.model.ChatThread
import com.seyone22.cook.data.model.DefaultKitchenMemories
import com.seyone22.cook.data.model.KitchenMemory
import kotlinx.coroutines.flow.Flow
import java.time.LocalDateTime

interface ChatRepository {
    suspend fun insertThread(thread: ChatThread): Long
    suspend fun updateThread(thread: ChatThread)
    suspend fun deleteThread(thread: ChatThread)
    fun getAllThreads(): Flow<List<ChatThread>>
    fun getThreadById(threadId: Long): Flow<ChatThread?>
    suspend fun findLatestThreadForRecipe(recipeId: String): ChatThread?
    suspend fun findLatestThreadForShoppingList(listId: Long): ChatThread?

    suspend fun insertMessage(message: ChatMessage): Long
    suspend fun updateMessage(message: ChatMessage)
    suspend fun clearMessagesForThread(threadId: Long)
    suspend fun deleteMessagesFrom(threadId: Long, fromMessageId: Long)
    fun getMessagesForThread(threadId: Long): Flow<List<ChatMessage>>

    suspend fun insertMemory(memory: KitchenMemory): Long
    suspend fun updateMemory(memory: KitchenMemory)
    suspend fun deleteMemory(memory: KitchenMemory)
    fun getAllMemories(): Flow<List<KitchenMemory>>
    suspend fun seedDefaultMemoriesIfEmpty()
}

class OfflineChatRepository(private val chatDao: ChatDao) : ChatRepository {
    override suspend fun insertThread(thread: ChatThread): Long = chatDao.insertThread(thread)
    override suspend fun updateThread(thread: ChatThread) = chatDao.updateThread(thread)
    override suspend fun deleteThread(thread: ChatThread) = chatDao.deleteThread(thread)
    override fun getAllThreads(): Flow<List<ChatThread>> = chatDao.getAllThreads()
    override fun getThreadById(threadId: Long): Flow<ChatThread?> = chatDao.getThreadById(threadId)
    override suspend fun findLatestThreadForRecipe(recipeId: String): ChatThread? =
        chatDao.findLatestThreadForRecipe(recipeId)
    override suspend fun findLatestThreadForShoppingList(listId: Long): ChatThread? =
        chatDao.findLatestThreadForShoppingList(listId)

    override suspend fun insertMessage(message: ChatMessage): Long = chatDao.insertMessage(message)
    override suspend fun updateMessage(message: ChatMessage) = chatDao.updateMessage(message)
    override suspend fun clearMessagesForThread(threadId: Long) = chatDao.clearMessagesForThread(threadId)
    override suspend fun deleteMessagesFrom(threadId: Long, fromMessageId: Long) =
        chatDao.deleteMessagesFrom(threadId, fromMessageId)
    override fun getMessagesForThread(threadId: Long): Flow<List<ChatMessage>> =
        chatDao.getMessagesForThread(threadId)

    override suspend fun insertMemory(memory: KitchenMemory): Long = chatDao.insertMemory(memory)
    override suspend fun updateMemory(memory: KitchenMemory) = chatDao.updateMemory(memory)
    override suspend fun deleteMemory(memory: KitchenMemory) = chatDao.deleteMemory(memory)
    override fun getAllMemories(): Flow<List<KitchenMemory>> = chatDao.getAllMemories()

    override suspend fun seedDefaultMemoriesIfEmpty() {
        if (chatDao.getMemoryCount() == 0) {
            val now = LocalDateTime.now().toString()
            DefaultKitchenMemories.entries.forEach { (category, content) ->
                chatDao.insertMemory(
                    KitchenMemory(
                        category = category,
                        content = content,
                        recipeId = null,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            }
        }
    }
}
