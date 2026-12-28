package com.seyone22.cook.ui.screen.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.seyone22.cook.service.CookChatWorker
import kotlinx.coroutines.Job
import com.seyone22.cook.data.model.ChatMessage
import com.seyone22.cook.data.model.ChatRichCard
import com.seyone22.cook.data.model.ChatThread
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.Instruction
import com.seyone22.cook.data.model.KitchenMemory
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.MeasureType
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.ShoppingListItem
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
import com.seyone22.cook.service.CookChatLibraryRecipeSummary
import com.seyone22.cook.service.CookChatPendingAction
import com.seyone22.cook.service.CookChatRequest
import com.seyone22.cook.service.CookChatShoppingListSummary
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
    val progressStatus: String? = null,
    val progressSteps: List<String> = emptyList(),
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
    private val _progressStatus = MutableStateFlow<String?>(null)
    private val _progressSteps = MutableStateFlow<List<String>>(emptyList())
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
        val progressStatus: String?,
        val progressSteps: List<String>,
        val error: String?
    )

    private val controlsFlow = combine<Any?, LocalControls>(
        _activeThreadId,
        _selectedModel,
        _pendingRecipeId,
        _pendingShoppingListId,
        _isSending,
        _progressStatus,
        _progressSteps,
        _errorMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        LocalControls(
            activeThreadId = values[0] as Long?,
            model = values[1] as String,
            pendingRecipeId = values[2] as String?,
            pendingListId = values[3] as Long?,
            isSending = values[4] as Boolean,
            progressStatus = values[5] as String?,
            progressSteps = values[6] as List<String>,
            error = values[7] as String?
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
            progressStatus = ctrl.progressStatus,
            progressSteps = ctrl.progressSteps,
            errorMessage = ctrl.error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CookChatUiState()
    )

    private var workObserverJob: Job? = null

    init {
        viewModelScope.launch {
            chatRepository.seedDefaultMemoriesIfEmpty()
        }
    }

    fun observeChatWorker(context: Context) {
        if (workObserverJob?.isActive == true) return
        val workManager = WorkManager.getInstance(context.applicationContext)
        workObserverJob = viewModelScope.launch {
            workManager.getWorkInfosForUniqueWorkFlow(CookChatWorker.UNIQUE_WORK_NAME)
                .collect { infos ->
                    val latest = infos.lastOrNull()
                    when (latest?.state) {
                        WorkInfo.State.ENQUEUED,
                        WorkInfo.State.RUNNING,
                        WorkInfo.State.BLOCKED -> {
                            _isSending.value = true
                            _progressStatus.value = latest.progress.getString(CookChatWorker.KEY_PROGRESS_STATUS)
                            _progressSteps.value = latest.progress.getString(CookChatWorker.KEY_PROGRESS_STEPS)
                                ?.split("\n")
                                ?.filter { it.isNotBlank() }
                                ?: emptyList()
                        }
                        WorkInfo.State.SUCCEEDED -> {
                            _isSending.value = false
                            _progressStatus.value = null
                            _progressSteps.value = emptyList()
                            _errorMessage.value = null
                        }
                        WorkInfo.State.FAILED -> {
                            _isSending.value = false
                            _progressStatus.value = null
                            _progressSteps.value = emptyList()
                            _errorMessage.value = latest.outputData.getString(CookChatWorker.KEY_ERROR)
                                ?: "Failed to reach Cook AI"
                        }
                        WorkInfo.State.CANCELLED -> {
                            _isSending.value = false
                            _progressStatus.value = null
                            _progressSteps.value = emptyList()
                        }
                        null -> Unit
                    }
                }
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

    // --- Edit / Regenerate / Send Message ---
    fun editAndResend(context: Context, originalMessage: ChatMessage, newText: String) {
        if (newText.isBlank() || _isSending.value) return
        viewModelScope.launch {
            chatRepository.deleteMessagesFrom(originalMessage.threadId, originalMessage.id)
            val imageUri = originalMessage.imageUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            sendMessage(context, newText, imageUri)
        }
    }

    fun regenerateResponse(context: Context, modelMessage: ChatMessage) {
        if (_isSending.value) return
        viewModelScope.launch {
            val allMsgs = chatRepository.getMessagesForThread(modelMessage.threadId).first()
            val idx = allMsgs.indexOfFirst { it.id == modelMessage.id }
            val precedingUser = if (idx > 0) {
                allMsgs.subList(0, idx).lastOrNull { it.role == "user" }
            } else null
            if (precedingUser != null) {
                chatRepository.deleteMessagesFrom(modelMessage.threadId, precedingUser.id)
                val imageUri = precedingUser.imageUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                sendMessage(context, precedingUser.text, imageUri)
            }
        }
    }

    fun retryLastMessage(context: Context) {
        if (_isSending.value) return
        val thread = uiState.value.activeThread ?: return
        val messages = uiState.value.messages
        val lastUser = messages.lastOrNull { it.role == "user" } ?: return
        val isFirstTurn = messages.count { it.role == "user" } <= 1
        observeChatWorker(context)
        enqueueChatWorker(
            context = context,
            threadId = thread.id,
            model = thread.modelName,
            isFirstTurn = isFirstTurn,
            imageUri = lastUser.imageUri
        )
    }

    private fun enqueueChatWorker(
        context: Context,
        threadId: Long,
        model: String,
        isFirstTurn: Boolean,
        imageUri: String?
    ) {
        _isSending.value = true
        _errorMessage.value = null
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<CookChatWorker>()
            .setInputData(
                workDataOf(
                    CookChatWorker.KEY_THREAD_ID to threadId,
                    CookChatWorker.KEY_MODEL to model,
                    CookChatWorker.KEY_IS_FIRST_TURN to isFirstTurn,
                    CookChatWorker.KEY_IMAGE_URI to imageUri
                )
            )
            .setConstraints(constraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            CookChatWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun sendMessage(context: Context, rawText: String, attachedImageUri: Uri? = null) {
        val text = rawText.trim()
        if (text.isBlank() && attachedImageUri == null) return
        if (_isSending.value) return

        observeChatWorker(context)
        viewModelScope.launch {
            _isSending.value = true
            _errorMessage.value = null
            try {
                val now = LocalDateTime.now().toString()
                val isFirstTurn: Boolean
                val threadId: Long
                val modelName: String

                val existingThread = uiState.value.activeThread
                if (existingThread == null) {
                    isFirstTurn = true
                    modelName = _selectedModel.value
                    val defaultTitle = text.ifBlank { "Photo Check" }.take(40)
                    threadId = chatRepository.insertThread(
                        ChatThread(
                            title = defaultTitle,
                            groundedRecipeId = _pendingRecipeId.value,
                            groundedRecipeScale = _pendingRecipeScale.value,
                            groundedShoppingListId = _pendingShoppingListId.value,
                            modelName = modelName,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    _activeThreadId.value = threadId
                } else {
                    isFirstTurn = uiState.value.messages.isEmpty()
                    threadId = existingThread.id
                    modelName = existingThread.modelName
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

                // 2. Run network + grounding + actions in WorkManager so minimizing/swiping doesn't cut it
                enqueueChatWorker(
                    context = context,
                    threadId = threadId,
                    model = modelName,
                    isFirstTurn = isFirstTurn,
                    imageUri = attachedImageUri?.toString()
                )
            } catch (e: Exception) {
                Log.e("CookChatVM", "sendMessage error", e)
                _errorMessage.value = e.message ?: "Unexpected chat error"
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

    fun decodeRichCards(raw: String?): List<ChatRichCard> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<ChatRichCard>>(raw) }.getOrDefault(emptyList())
    }

    fun toggleRichCardItem(message: ChatMessage, cardIndex: Int, itemIndex: Int) {
        viewModelScope.launch {
            val cards = decodeRichCards(message.richCardsJson).toMutableList()
            val card = cards.getOrNull(cardIndex) ?: return@launch
            val items = card.items.toMutableList()
            val item = items.getOrNull(itemIndex) ?: return@launch
            items[itemIndex] = item.copy(checked = !item.checked)
            cards[cardIndex] = card.copy(items = items)
            chatRepository.updateMessage(message.copy(richCardsJson = json.encodeToString(cards)))
        }
    }

    fun confirmDeleteAction(message: ChatMessage, cardIndex: Int) {
        viewModelScope.launch {
            val cards = decodeRichCards(message.richCardsJson).toMutableList()
            val card = cards.getOrNull(cardIndex) ?: return@launch
            withContext(Dispatchers.IO) {
                card.recipeId?.let { rid ->
                    runCatching { UUID.fromString(rid) }.getOrNull()?.let { uuid ->
                        recipeRepository.getRecipeById(uuid).first()?.let { recipe ->
                            recipeRepository.deleteRecipe(recipe)
                        }
                    }
                }
                card.shoppingListId?.let { lid ->
                    shoppingListRepository.getShoppingListById(lid).first()?.let { list ->
                        shoppingListRepository.deleteList(list)
                    }
                }
            }
            cards[cardIndex] = card.copy(actionStatus = "DELETED")
            chatRepository.updateMessage(message.copy(richCardsJson = json.encodeToString(cards)))
        }
    }

    fun cancelDeleteAction(message: ChatMessage, cardIndex: Int) {
        viewModelScope.launch {
            val cards = decodeRichCards(message.richCardsJson).toMutableList()
            val card = cards.getOrNull(cardIndex) ?: return@launch
            cards[cardIndex] = card.copy(actionStatus = "CANCELLED")
            chatRepository.updateMessage(message.copy(richCardsJson = json.encodeToString(cards)))
        }
    }

    private suspend fun applyPendingActions(
        actions: List<CookChatPendingAction>,
        cards: List<ChatRichCard>
    ): List<ChatRichCard> = withContext(Dispatchers.IO) {
        if (actions.isEmpty()) return@withContext cards
        val updatedCards = cards.toMutableList()

        for (action in actions) {
            when (action.actionType) {
                "CREATE_RECIPE", "UPDATE_RECIPE" -> {
                    val existingUuid = action.recipeId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    val existingRecipe = existingUuid?.let { recipeRepository.getRecipeById(it).first() }
                    val targetUuid = existingRecipe?.id ?: UUID.randomUUID()
                    val nowInstant = java.time.Instant.now()

                    val recipeObj = if (existingRecipe != null) {
                        existingRecipe.copy(
                            name = action.name,
                            description = action.description ?: existingRecipe.description,
                            prepTime = action.prepTime,
                            cookTime = action.cookTime,
                            servingSize = action.servingSize,
                            dateModified = nowInstant
                        )
                    } else {
                        Recipe(
                            id = targetUuid,
                            name = action.name,
                            description = action.description,
                            prepTime = action.prepTime,
                            cookTime = action.cookTime,
                            servingSize = action.servingSize,
                            reference = "Cook AI",
                            dateCreated = nowInstant,
                            dateModified = nowInstant,
                            dateAccessed = nowInstant
                        )
                    }

                    if (existingRecipe != null) {
                        recipeRepository.updateRecipe(recipeObj)
                        recipeIngredientRepository.getRecipeIngredientsForRecipe(targetUuid).first()
                            .filterNotNull().forEach { recipeIngredientRepository.deleteRecipeIngredient(it) }
                        instructionRepository.getInstructionsForRecipe(targetUuid).first()
                            .filterNotNull().forEach { instructionRepository.deleteInstruction(it) }
                    } else {
                        recipeRepository.insertRecipe(recipeObj)
                    }

                    val allIngredients = ingredientRepository.getAllIngredients().first().filterNotNull()
                    action.ingredients.forEach { ing ->
                        val ingUuid = allIngredients.find {
                            it.name.equals(ing.name, ignoreCase = true)
                        }?.id ?: UUID.randomUUID().also { newId ->
                            ingredientRepository.insertIngredient(
                                Ingredient(id = newId, name = ing.name)
                            )
                        }
                        recipeIngredientRepository.insertRecipeIngredient(
                            RecipeIngredient(
                                recipeId = targetUuid,
                                ingredientId = ingUuid,
                                foodDbId = null,
                                name = ing.name,
                                quantity = ing.quantity,
                                unit = ing.unit,
                                notes = ing.notes,
                                section = ing.section
                            )
                        )
                    }

                    action.instructions.forEachIndexed { idx, step ->
                        instructionRepository.insertInstruction(
                            Instruction(
                                recipeId = targetUuid,
                                sectionId = null,
                                stepNumber = idx + 1,
                                description = step
                            )
                        )
                    }

                    val cardIdx = updatedCards.indexOfFirst { it.id == action.cardId }
                    if (cardIdx >= 0) {
                        updatedCards[cardIdx] = updatedCards[cardIdx].copy(recipeId = targetUuid.toString())
                    }
                }

                "CREATE_SHOPPING_LIST", "UPDATE_SHOPPING_LIST" -> {
                    val nowStr = java.time.LocalDateTime.now().toString()
                    val existingList = action.shoppingListId?.let {
                        shoppingListRepository.getShoppingListById(it).first()
                    }
                    val targetListId = if (existingList != null) {
                        shoppingListRepository.updateList(
                            existingList.copy(name = action.name, dateModified = nowStr)
                        )
                        if (action.mode != "append") {
                            shoppingListRepository.getItemsForList(existingList.id).first()
                                .filterNotNull().forEach { shoppingListRepository.deleteItem(it) }
                        }
                        existingList.id
                    } else {
                        shoppingListRepository.insertList(
                            ShoppingList(name = action.name, dateCreated = nowStr, dateModified = nowStr)
                        )
                    }

                    val allIngredients = ingredientRepository.getAllIngredients().first().filterNotNull().toMutableList()
                    val allMeasures = measureRepository.getAllMeasures().first().filterNotNull().toMutableList()

                    action.shoppingItems.forEach { item ->
                        val ing = allIngredients.find { it.name.equals(item.name, ignoreCase = true) }
                            ?: Ingredient(id = UUID.randomUUID(), name = item.name).also {
                                ingredientRepository.insertIngredient(it)
                                allIngredients.add(it)
                            }
                        val unitStr = item.unit.ifBlank { "pcs" }
                        val existingMeasure = allMeasures.find {
                            it.abbreviation.equals(unitStr, ignoreCase = true) ||
                                it.name.equals(unitStr, ignoreCase = true)
                        }
                        val measureId = existingMeasure?.id ?: run {
                            val newMeasure = Measure(
                                name = unitStr,
                                abbreviation = unitStr,
                                type = MeasureType.COUNT.name
                            )
                            measureRepository.insertMeasure(newMeasure)
                            val refreshed = measureRepository.getAllMeasures().first().filterNotNull()
                            allMeasures.clear()
                            allMeasures.addAll(refreshed)
                            refreshed.find { it.abbreviation.equals(unitStr, ignoreCase = true) }?.id ?: 1L
                        }

                        shoppingListRepository.insertItem(
                            ShoppingListItem(
                                shoppingListId = targetListId,
                                ingredientId = ing.id,
                                quantity = item.quantity,
                                measureId = measureId,
                                checked = false,
                                store = item.store,
                                packsToBuy = item.packsToBuy,
                                packPrice = item.packPrice,
                                currency = if (item.packPrice != null) "LKR" else null
                            )
                        )
                    }

                    val cardIdx = updatedCards.indexOfFirst { it.id == action.cardId }
                    if (cardIdx >= 0) {
                        updatedCards[cardIdx] = updatedCards[cardIdx].copy(shoppingListId = targetListId)
                    }
                }
            }
        }
        updatedCards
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

        val allSavedRecipes = recipeRepository.getAllRecipes().first().filterNotNull()
        val libraryIndex = if (apiRecipe == null) {
            allSavedRecipes.map { it.name }.take(40)
        } else {
            emptyList()
        }
        val libraryRecipes = allSavedRecipes.take(40).map {
            CookChatLibraryRecipeSummary(
                id = it.id.toString(),
                name = it.name,
                servingSize = it.servingSize
            )
        }
        val shoppingLists = shoppingListRepository.getAllShoppingLists().first().filterNotNull()
            .take(40).map { list ->
                val count = shoppingListRepository.getItemsForList(list.id).first().filterNotNull().size
                CookChatShoppingListSummary(
                    id = list.id,
                    name = list.name,
                    itemCount = count,
                    completed = list.completed
                )
            }

        CookChatGroundingPayload(
            memories = relevantMemories,
            recipe = apiRecipe,
            shoppingList = apiShoppingList,
            libraryIndex = libraryIndex,
            libraryRecipes = libraryRecipes,
            shoppingLists = shoppingLists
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
