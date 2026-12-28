package com.seyone22.cook.service

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.seyone22.cook.CookApplication
import com.seyone22.cook.data.model.ChatMessage
import com.seyone22.cook.data.model.KitchenMemory
import com.seyone22.cook.ui.screen.chat.CookChatViewModel
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDateTime

/**
 * Runs Cook AI chat requests in WorkManager so minimizing or swiping away
 * the app does not cancel an in-flight response.
 */
class CookChatWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun doWork(): Result {
        val threadId = inputData.getLong(KEY_THREAD_ID, -1L)
        if (threadId <= 0L) {
            return Result.failure(workDataOf(KEY_ERROR to "Invalid chat thread"))
        }
        val selectedModel = inputData.getString(KEY_MODEL) ?: "gemini-4-hydrogen"
        val isFirstTurn = inputData.getBoolean(KEY_IS_FIRST_TURN, false)
        val imageUriStr = inputData.getString(KEY_IMAGE_URI)

        val app = applicationContext as CookApplication
        val container = app.container

        return try {
            val allMsgs = container.chatRepository.getMessagesForThread(threadId).first()
            val lastUserIdx = allMsgs.indexOfLast { it.role == "user" }
            if (lastUserIdx < 0) {
                return Result.failure(workDataOf(KEY_ERROR to "No user message to process"))
            }

            val imageBase64 = imageUriStr?.takeIf { it.isNotBlank() }?.let {
                CookChatActionExecutor.encodeImageToBase64(applicationContext, Uri.parse(it))
            }

            val historyWindow = allMsgs.takeLast(24)
            val apiMessages = historyWindow.mapIndexed { idx, msg ->
                val isCurrentUser = msg.id == allMsgs[lastUserIdx].id
                CookChatApiMessage(
                    role = msg.role,
                    text = msg.text,
                    imageBase64 = if (isCurrentUser) imageBase64 else null,
                    imageMimeType = if (isCurrentUser && imageBase64 != null) "image/jpeg" else null
                )
            }

            val currentThread = container.chatRepository.getThreadById(threadId).first()
            val grounding = CookChatActionExecutor.buildGroundingPayload(
                container = container,
                recipeId = currentThread?.groundedRecipeId,
                recipeScale = currentThread?.groundedRecipeScale ?: 1.0,
                shoppingListId = currentThread?.groundedShoppingListId,
                lastUserText = allMsgs[lastUserIdx].text
            )

            val prefsKey = applicationContext
                .getSharedPreferences(CookChatViewModel.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(CookChatViewModel.KEY_COOK_CHAT_API_KEY, null)

            val result = container.geminiService.sendCookChat(
                context = applicationContext,
                request = CookChatRequest(
                    model = currentThread?.modelName ?: selectedModel,
                    messages = apiMessages,
                    grounding = grounding,
                    generateTitle = isFirstTurn
                ),
                appKeyOverride = prefsKey
            )

            result.fold(
                onSuccess = { response ->
                    val replyTime = LocalDateTime.now().toString()

                    val existingMemories = container.chatRepository.getAllMemories().first()
                    val savedMemoryLabels = mutableListOf<String>()
                    response.newMemories.forEach { newMem ->
                        val duplicate = existingMemories.any {
                            it.content.equals(newMem.content, ignoreCase = true)
                        }
                        if (!duplicate && newMem.content.isNotBlank()) {
                            container.chatRepository.insertMemory(
                                KitchenMemory(
                                    category = newMem.category,
                                    content = newMem.content,
                                    recipeId = newMem.recipeId,
                                    createdAt = replyTime,
                                    updatedAt = replyTime
                                )
                            )
                            savedMemoryLabels.add(newMem.content)
                        }
                    }

                    val resolvedCards = CookChatActionExecutor.applyPendingActions(
                        container = container,
                        actions = response.pendingActions,
                        cards = response.richCards
                    )

                    container.chatRepository.insertMessage(
                        ChatMessage(
                            threadId = threadId,
                            role = "model",
                            text = response.reply,
                            savedMemoriesJson = savedMemoryLabels.takeIf { it.isNotEmpty() }
                                ?.let { json.encodeToString(it) },
                            suggestedTimersJson = response.suggestedTimers.takeIf { it.isNotEmpty() }
                                ?.let { json.encodeToString(it) },
                            richCardsJson = resolvedCards.takeIf { it.isNotEmpty() }
                                ?.let { json.encodeToString(it) },
                            createdAt = replyTime
                        )
                    )

                    if (currentThread != null) {
                        container.chatRepository.updateThread(
                            currentThread.copy(
                                title = response.threadTitle?.takeIf { it.isNotBlank() } ?: currentThread.title,
                                updatedAt = replyTime
                            )
                        )
                    }

                    Result.success()
                },
                onFailure = { err ->
                    Log.e(TAG, "CookChatWorker failed: ${err.message}", err)
                    Result.failure(workDataOf(KEY_ERROR to (err.message ?: "Failed to reach Cook AI")))
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "CookChatWorker exception", e)
            Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Unexpected chat error")))
        }
    }

    companion object {
        private const val TAG = "CookChatWorker"
        const val UNIQUE_WORK_NAME = "cook_chat_send_work"
        const val KEY_THREAD_ID = "thread_id"
        const val KEY_MODEL = "model"
        const val KEY_IS_FIRST_TURN = "is_first_turn"
        const val KEY_IMAGE_URI = "image_uri"
        const val KEY_ERROR = "error"
    }
}
