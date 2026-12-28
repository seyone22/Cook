package com.seyone22.cook.data.repository.chat

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.seyone22.cook.data.model.ChatMessage
import com.seyone22.cook.data.model.ChatThread
import com.seyone22.cook.data.model.KitchenMemory
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    // --- Threads ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertThread(thread: ChatThread): Long

    @Update
    suspend fun updateThread(thread: ChatThread)

    @Delete
    suspend fun deleteThread(thread: ChatThread)

    @Query("SELECT * FROM chat_threads ORDER BY updatedAt DESC, id DESC")
    fun getAllThreads(): Flow<List<ChatThread>>

    @Query("SELECT * FROM chat_threads WHERE id = :threadId LIMIT 1")
    fun getThreadById(threadId: Long): Flow<ChatThread?>

    @Query("SELECT * FROM chat_threads WHERE groundedRecipeId = :recipeId ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findLatestThreadForRecipe(recipeId: String): ChatThread?

    @Query("SELECT * FROM chat_threads WHERE groundedShoppingListId = :listId ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findLatestThreadForShoppingList(listId: Long): ChatThread?

    // --- Messages ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessage): Long

    @Update
    suspend fun updateMessage(message: ChatMessage)

    @Query("DELETE FROM chat_messages WHERE threadId = :threadId")
    suspend fun clearMessagesForThread(threadId: Long)

    @Query("DELETE FROM chat_messages WHERE threadId = :threadId AND id >= :fromMessageId")
    suspend fun deleteMessagesFrom(threadId: Long, fromMessageId: Long)

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY id ASC")
    fun getMessagesForThread(threadId: Long): Flow<List<ChatMessage>>

    // --- Kitchen Memories ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: KitchenMemory): Long

    @Update
    suspend fun updateMemory(memory: KitchenMemory)

    @Delete
    suspend fun deleteMemory(memory: KitchenMemory)

    @Query("SELECT * FROM kitchen_memories ORDER BY category ASC, id DESC")
    fun getAllMemories(): Flow<List<KitchenMemory>>

    @Query("SELECT COUNT(*) FROM kitchen_memories")
    suspend fun getMemoryCount(): Int
}
