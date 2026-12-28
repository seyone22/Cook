package com.seyone22.cook.ui.screen.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seyone22.cook.data.model.ChatMessage
import com.seyone22.cook.data.model.ChatThread
import com.seyone22.cook.data.model.KitchenMemory
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.SuggestedTimer
import com.seyone22.cook.data.repository.chat.ChatRepository
import com.seyone22.cook.data.repository.ingredient.IngredientRepository
import com.seyone22.cook.data.repository.instruction.InstructionRepository
import com.seyone22.cook.data.repository.measure.MeasureRepository
import com.seyone22.cook.data.repository.recipe.RecipeRepository
import com.seyone22.cook.data.repository.recipeIngredient.RecipeIngredientRepository
import com.seyone22.cook.data.repository.shoppingList.ShoppingListRepository
import com.seyone22.cook.service.CookChatApiMemory
import com.seyone22.cook.service.CookChatApiMessage
import com.seyone22.cook.service.CookChatApiRecipe
import com.seyone22.cook.service.CookChatApiRecipeIngredient
import com.seyone22.cook.service.CookChatApiShoppingItem
import com.seyone22.cook.service.CookChatApiShoppingList
import com.seyone22.cook.service.CookChatGroundingPayload
import com.seyone22.cook.service.CookChatRequest
import com.seyone22.cook.service.GeminiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.util.UUID

data class CookChatUiState(
    val threads: List<ChatThread> = emptyList(),
    val activeThread: ChatThread? = null,
    val messages: List<ChatMessage> = emptyList(),
    val memories: List<KitchenMemory> = emptyList(),
    val allRecipes: List<Recipe> = emptyList(),
    val allShoppingLists: List<ShoppingList> = emptyList(),
    val groundedRecipe: Recipe? = null,
    val groundedShoppingList: ShoppingList? = null,
    val selectedModel: String = "gemini-4-hydrogen",
    val isSending: Boolean = false,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class CookChatViewModel(
    private val chatRepository: ChatRepository,
    private val geminiService: GeminiService,
    private val recipeRepository: RecipeRepository,
    private val recipeIngredientRepository: RecipeIngredientRepository,
    private val instructionRepository: InstructionRepository,
    private val ingredientRepository: IngredientRepository,
    private val measureRepository: MeasureRepository,
    private val shoppingListRepository: ShoppingListRepository
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _activeThreadId = MutableStateFlow<Long?>(null)
    private val _selectedModel = MutableStateFlow("gemini-4-hydrogen")
    private val _pendingRecipeId = MutableStateFlow<String?>(null)
    private val _pendingRecipeScale = MutableStateFlow(1.0)
    private val _pendingShoppingListId = MutableStateFlow<Long?>(null)
    private val _isSending = MutableStateFlow(false)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private val activeMessagesFlow = _activeThreadId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else chatRepository.getMessagesForThread(id)
    }

    private data class CoreChatData(
        val threads: List<ChatThread>,
        val messages: List<ChatMessage>,
        val memories: List<KitchenMemory>,
        val recipes: List<Recipe>,
        val shoppingLists: List<ShoppingList>
    )

    private val coreDataFlow = combine(
        chatRepository.getAllThreads(),
        activeMessagesFlow,
        chatRepository.getAllMemories(),
        recipeRepository.getAllRecipes(),
        shoppingListRepository.getAllShoppingLists()
    ) { threads, messages, memories, recipes, lists ->
        CoreChatData(
            threads = threads,
            messages = messages,
            memories = memories,
            recipes = recipes.filterNotNull(),
            shoppingLists = lists.filterNotNull()
        )
    }

    private data class LocalControls(
        val activeThreadId: Long?,
        val model: String,
        val pendingRecipeId: String?,
        val pendingListId: Long?,
        val isSending: Boolean,
        val error: String?
    )

    private val controlsFlow = combine<Any?, LocalControls>(
        _activeThreadId,
        _selectedModel,
        _pendingRecipeId,
        _pendingShoppingListId,
        _isSending,
        _errorMessage
    ) { values ->
        LocalControls(
            activeThreadId = values[0] as Long?,
            model = values[1] as String,
            pendingRecipeId = values[2] as String?,
            pendingListId = values[3] as Long?,
            isSending = values[4] as Boolean,
            error = values[5] as String?
        )
    }

    val uiState: StateFlow<CookChatUiState> = combine(coreDataFlow, controlsFlow) { core, ctrl ->
        val activeThread = ctrl.activeThreadId?.let { id -> core.threads.find { it.id == id } }
        val effectiveRecipeId = activeThread?.groundedRecipeId ?: ctrl.pendingRecipeId
        val effectiveListId = activeThread?.groundedShoppingListId ?: ctrl.pendingListId

        CookChatUiState(
            threads = core.threads,
            activeThread = activeThread,
            messages = core.messages,
            memories = core.memories,
            allRecipes = core.recipes,
            allShoppingLists = core.shoppingLists,
            groundedRecipe = effectiveRecipeId?.let { rid -> core.recipes.find { it.id.toString() == rid } },
            groundedShoppingList = effectiveListId?.let { lid -> core.shoppingLists.find { it.id == lid } },
            selectedModel = activeThread?.modelName ?: ctrl.model,
            isSending = ctrl.isSending,
            errorMessage = ctrl.error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CookChatUiState()
    )

    init {
        viewModelScope.launch {
            chatRepository.seedDefaultMemoriesIfEmpty()
        }
    }

    fun initializeFromArgs(recipeId: String?, shoppingListId: Long?, scale: Double = 1.0) {
        viewModelScope.launch {
            if (!recipeId.isNullOrBlank()) {
                val existing = chatRepository.findLatestThreadForRecipe(recipeId)
                if (existing != null) {
                    _activeThreadId.value = existing.id
                    _selectedModel.value = existing.modelName
                } else {
                    _activeThreadId.value = null
                    _pendingRecipeId.value = recipeId
                    _pendingRecipeScale.value = scale
                }
            } else if (shoppingListId != null && shoppingListId > 0L) {
                val existing = chatRepository.findLatestThreadForShoppingList(shoppingListId)
                if (existing != null) {
                    _activeThreadId.value = existing.id
                    _selectedModel.value = existing.modelName
                } else {
                    _activeThreadId.value = null
                    _pendingShoppingListId.value = shoppingListId
                }
            }
        }
    }

    fun selectThread(threadId: Long) {
        _activeThreadId.value = threadId
        _errorMessage.value = null
        uiState.value.threads.find { it.id == threadId }?.let {
            _selectedModel.value = it.modelName
        }
    }

    fun startNewChat() {
        _activeThreadId.value = null
        _pendingRecipeId.value = null
        _pendingShoppingListId.value = null
        _pendingRecipeScale.value = 1.0
        _errorMessage.value = null
    }

    fun deleteThread(thread: ChatThread) {
        viewModelScope.launch {
            chatRepository.deleteThread(thread)
            if (_activeThreadId.value == thread.id) {
                _activeThreadId.value = null
            }
        }
    }

    fun setModel(modelName: String) {
        _selectedModel.value = modelName
        val thread = uiState.value.activeThread ?: return
        viewModelScope.launch {
            chatRepository.updateThread(thread.copy(modelName = modelName))
        }
    }

    fun attachRecipe(recipeId: String?, scale: Double = 1.0) {
        _pendingRecipeId.value = recipeId
        _pendingRecipeScale.value = scale
        val thread = uiState.value.activeThread ?: return
        viewModelScope.launch {
            chatRepository.updateThread(
                thread.copy(
                    groundedRecipeId = recipeId,
                    groundedRecipeScale = scale,
                    updatedAt = LocalDateTime.now().toString()
                )
            )
        }
    }

    fun attachShoppingList(listId: Long?) {
        _pendingShoppingListId.value = listId
        val thread = uiState.value.activeThread ?: return
        viewModelScope.launch {
            chatRepository.updateThread(
                thread.copy(
                    groundedShoppingListId = listId,
                    updatedAt = LocalDateTime.now().toString()
                )
            )
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    // --- Memory CRUD (Editable in Drawer & Settings) ---
    fun addMemory(category: String, content: String, recipeId: String? = null) {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val now = LocalDateTime.now().toString()
            chatRepository.insertMemory(
                KitchenMemory(
                    category = category,
                    content = trimmed,
                    recipeId = recipeId,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }

    fun updateMemory(memory: KitchenMemory, newCategory: String, newContent: String) {
        val trimmed = newContent.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            chatRepository.updateMemory(
                memory.copy(
                    category = newCategory,
                    content = trimmed,
                    updatedAt = LocalDateTime.now().toString()
                )
            )
        }
    }

    fun deleteMemory(memory: KitchenMemory) {
        viewModelScope.launch {
            chatRepository.deleteMemory(memory)
        }
    }

    fun resetDefaultMemories() {
        viewModelScope.launch {
            val existing = chatRepository.getAllMemories().first()
            existing.forEach { chatRepository.deleteMemory(it) }
            chatRepository.seedDefaultMemoriesIfEmpty()
        }
    }

    // --- Send Message ---
    fun sendMessage(context: Context, rawText: String, attachedImageUri: Uri? = null) {
        val text = rawText.trim()
        if (text.isBlank() && attachedImageUri == null) return
        if (_isSending.value) return

        viewModelScope.launch {
            _isSending.value = true
            _errorMessage.value = null
            try {
                val now = LocalDateTime.now().toString()
                val isFirstTurn: Boolean
                val threadId: Long

                val existingThread = uiState.value.activeThread
                if (existingThread == null) {
                    isFirstTurn = true
                    val defaultTitle = text.ifBlank { "Photo Check" }.take(40)
                    threadId = chatRepository.insertThread(
                        ChatThread(
                            title = defaultTitle,
                            groundedRecipeId = _pendingRecipeId.value,
                            groundedRecipeScale = _pendingRecipeScale.value,
                            groundedShoppingListId = _pendingShoppingListId.value,
                            modelName = _selectedModel.value,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    _activeThreadId.value = threadId
                } else {
                    isFirstTurn = uiState.value.messages.isEmpty()
                    threadId = existingThread.id
                }

                // 1. Persist user message locally
                chatRepository.insertMessage(
                    ChatMessage(
                        threadId = threadId,
                        role = "user",
                        text = text,
                        imageUri = attachedImageUri?.toString(),
                        createdAt = now
                    )
                )

                // 2. Encode attached image (if any) to resized JPEG base64
                val imageBase64 = attachedImageUri?.let { encodeImageToBase64(context, it) }

                // 3. Build history + grounding context
                val allThreadMessages = chatRepository.getMessagesForThread(threadId).first()
                val apiMessages = allThreadMessages.takeLast(20).mapIndexed { index, msg ->
                    val isCurrent = index == allThreadMessages.takeLast(20).lastIndex
                    CookChatApiMessage(
                        role = msg.role,
                        text = msg.text,
                        imageBase64 = if (isCurrent) imageBase64 else null,
                        imageMimeType = if (isCurrent && imageBase64 != null) "image/jpeg" else null
                    )
                }

                val currentThread = chatRepository.getThreadById(threadId).first()
                val grounding = buildGroundingPayload(
                    recipeId = currentThread?.groundedRecipeId,
                    recipeScale = currentThread?.groundedRecipeScale ?: 1.0,
                    shoppingListId = currentThread?.groundedShoppingListId
                )

                // 4. Call server-side /api/cook-chat with optional runtime API key override from prefs
                val prefsKey = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_COOK_CHAT_API_KEY, null)

                val result = geminiService.sendCookChat(
                    context = context,
                    request = CookChatRequest(
                        model = currentThread?.modelName ?: _selectedModel.value,
                        messages = apiMessages,
                        grounding = grounding,
                        generateTitle = isFirstTurn
                    ),
                    appKeyOverride = prefsKey
                )

                result.onSuccess { response ->
                    val replyTime = LocalDateTime.now().toString()

                    // Persist newly captured memories (deduplicated)
                    val existingMemories = chatRepository.getAllMemories().first()
                    val savedMemoryLabels = mutableListOf<String>()
                    response.newMemories.forEach { newMem ->
                        val duplicate = existingMemories.any {
                            it.content.equals(newMem.content, ignoreCase = true)
                        }
                        if (!duplicate && newMem.content.isNotBlank()) {
                            chatRepository.insertMemory(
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

                    chatRepository.insertMessage(
                        ChatMessage(
                            threadId = threadId,
                            role = "model",
                            text = response.reply,
                            savedMemoriesJson = savedMemoryLabels.takeIf { it.isNotEmpty() }
                                ?.let { json.encodeToString(it) },
                            suggestedTimersJson = response.suggestedTimers.takeIf { it.isNotEmpty() }
                                ?.let { json.encodeToString(it) },
                            createdAt = replyTime
                        )
                    )

                    if (currentThread != null) {
                        chatRepository.updateThread(
                            currentThread.copy(
                                title = response.threadTitle?.takeIf { it.isNotBlank() } ?: currentThread.title,
                                updatedAt = replyTime
                            )
                        )
                    }
                }.onFailure { err ->
                    _errorMessage.value = err.message ?: "Failed to reach Cook AI"
                }
            } catch (e: Exception) {
                Log.e("CookChatVM", "sendMessage error", e)
                _errorMessage.value = e.message ?: "Unexpected chat error"
            } finally {
                _isSending.value = false
            }
        }
    }

    fun decodeSavedMemories(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    fun decodeSuggestedTimers(raw: String?): List<SuggestedTimer> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SuggestedTimer>>(raw) }.getOrDefault(emptyList())
    }

    private suspend fun buildGroundingPayload(
        recipeId: String?,
        recipeScale: Double,
        shoppingListId: Long?
    ): CookChatGroundingPayload = withContext(Dispatchers.IO) {
        val allMemories = chatRepository.getAllMemories().first()
        val relevantMemories = allMemories.filter {
            it.recipeId == null || it.recipeId == recipeId
        }.map {
            CookChatApiMemory(
                category = it.category,
                content = it.content,
                recipeId = it.recipeId
            )
        }

        val apiRecipe = recipeId?.let { rid ->
            runCatching { UUID.fromString(rid) }.getOrNull()?.let { uuid ->
                val recipe = recipeRepository.getRecipeById(uuid).first() ?: return@let null
                val rIngredients = recipeIngredientRepository.getRecipeIngredientsForRecipe(uuid).first().filterNotNull()
                val instructions = instructionRepository.getInstructionsForRecipe(uuid).first().filterNotNull()
                    .sortedBy { it.stepNumber }
                CookChatApiRecipe(
                    id = recipe.id.toString(),
                    name = recipe.name,
                    servingSize = recipe.servingSize,
                    scaleFactor = recipeScale,
                    ingredients = rIngredients.map { ri ->
                        CookChatApiRecipeIngredient(
                            name = ri.name,
                            quantity = ri.quantity,
                            unit = ri.unit,
                            section = ri.section,
                            notes = ri.notes
                        )
                    },
                    instructions = instructions.map { it.description }
                )
            }
        }

        val apiShoppingList = shoppingListId?.let { lid ->
            val list = shoppingListRepository.getShoppingListById(lid).first() ?: return@let null
            val items = shoppingListRepository.getItemsForList(lid).first().filterNotNull()
            val ingredients = ingredientRepository.getAllIngredients().first().filterNotNull()
            val measures = measureRepository.getAllMeasures().first().filterNotNull()
            CookChatApiShoppingList(
                name = list.name,
                items = items.map { item ->
                    val ing = ingredients.find { it.id == item.ingredientId }
                    val measure = measures.find { it.id == item.measureId }
                    CookChatApiShoppingItem(
                        name = ing?.name ?: "Unknown",
                        quantity = item.quantity,
                        unit = measure?.abbreviation?.ifBlank { measure.name } ?: "",
                        store = item.store,
                        packPrice = item.packPrice,
                        packsToBuy = item.packsToBuy,
                        breakdowns = item.breakdownsJson
                    )
                }
            )
        }

        val libraryIndex = if (apiRecipe == null) {
            recipeRepository.getAllRecipes().first().filterNotNull().map { it.name }.take(40)
        } else {
            emptyList()
        }

        CookChatGroundingPayload(
            memories = relevantMemories,
            recipe = apiRecipe,
            shoppingList = apiShoppingList,
            libraryIndex = libraryIndex
        )
    }

    private suspend fun encodeImageToBase64(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri) ?: return@runCatching null
            val original = BitmapFactory.decodeStream(stream)
            stream.close()
            if (original == null) return@runCatching null

            val maxDim = 1024
            val scaled = if (original.width > maxDim || original.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height)
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * ratio).toInt().coerceAtLeast(1),
                    (original.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                original
            }

            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    companion object {
        const val PREFS_NAME = "cook_ai_prefs"
        const val KEY_COOK_CHAT_API_KEY = "cook_chat_api_key"
    }
}
