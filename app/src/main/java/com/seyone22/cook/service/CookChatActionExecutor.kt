package com.seyone22.cook.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.seyone22.cook.data.AppContainer
import com.seyone22.cook.data.model.ChatRichCard
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.Instruction
import com.seyone22.cook.data.model.InstructionSection
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.MeasureType
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.ShoppingListItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

/**
 * Shared grounding and Room CRUD executor used by both CookChatWorker and CookChatViewModel.
 */
object CookChatActionExecutor {

    suspend fun buildGroundingPayload(
        container: AppContainer,
        recipeId: String?,
        recipeScale: Double,
        shoppingListId: Long?,
        lastUserText: String = ""
    ): CookChatGroundingPayload = withContext(Dispatchers.IO) {
        val allMemories = container.chatRepository.getAllMemories().first()
        val relevantMemories = allMemories.filter {
            it.recipeId == null || it.recipeId == recipeId
        }.map {
            CookChatApiMemory(
                category = it.category,
                content = it.content,
                recipeId = it.recipeId
            )
        }

        val allSavedRecipes = container.recipeRepository.getAllRecipes().first().filterNotNull()

        // Auto-ground a mentioned saved recipe when no recipe is explicitly grounded
        val effectiveRecipeId = recipeId?.takeIf { it.isNotBlank() } ?: run {
            val q = lastUserText.trim().lowercase()
            if (q.isNotBlank()) {
                allSavedRecipes.firstOrNull { r ->
                    val cleanTitle = r.name.replace(Regex("\\([^)]*\\)"), " ")
                        .replace(Regex("\\s+"), " ").trim().lowercase()
                    cleanTitle.length >= 3 && (q.contains(cleanTitle) || q.contains(r.name.lowercase()))
                }?.id?.toString()
            } else null
        }

        val apiRecipe = effectiveRecipeId?.let { rid ->
            runCatching { UUID.fromString(rid) }.getOrNull()?.let { uuid ->
                val recipe = container.recipeRepository.getRecipeById(uuid).first() ?: return@let null
                val rIngredients = container.recipeIngredientRepository
                    .getRecipeIngredientsForRecipe(uuid).first().filterNotNull()
                val instructions = container.instructionRepository
                    .getInstructionsForRecipe(uuid).first().filterNotNull()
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
            val list = container.shoppingListRepository.getShoppingListById(lid).first() ?: return@let null
            val items = container.shoppingListRepository.getItemsForList(lid).first().filterNotNull()
            val ingredients = container.ingredientRepository.getAllIngredients().first().filterNotNull()
            val measures = container.measureRepository.getAllMeasures().first().filterNotNull()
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
        val shoppingLists = container.shoppingListRepository.getAllShoppingLists().first().filterNotNull()
            .take(40).map { list ->
                val count = container.shoppingListRepository.getItemsForList(list.id).first().filterNotNull().size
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

    suspend fun applyPendingActions(
        container: AppContainer,
        actions: List<CookChatPendingAction>,
        cards: List<ChatRichCard>
    ): List<ChatRichCard> = withContext(Dispatchers.IO) {
        if (actions.isEmpty()) return@withContext cards
        val updatedCards = cards.toMutableList()

        for (action in actions) {
            when (action.actionType) {
                "CREATE_RECIPE", "UPDATE_RECIPE" -> {
                    val existingUuid = action.recipeId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    val existingRecipe = existingUuid?.let { container.recipeRepository.getRecipeById(it).first() }
                    val targetUuid = existingRecipe?.id ?: UUID.randomUUID()
                    val nowInstant = Instant.now()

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
                        container.recipeRepository.updateRecipe(recipeObj)
                        container.recipeIngredientRepository.getRecipeIngredientsForRecipe(targetUuid).first()
                            .filterNotNull().forEach { container.recipeIngredientRepository.deleteRecipeIngredient(it) }
                        container.instructionRepository.getInstructionsForRecipe(targetUuid).first()
                            .filterNotNull().forEach { container.instructionRepository.deleteInstruction(it) }
                        container.instructionSectionRepository.getSectionsForRecipe(targetUuid).first()
                            .filterNotNull().forEach { container.instructionSectionRepository.deleteSection(it) }
                    } else {
                        container.recipeRepository.insertRecipe(recipeObj)
                    }

                    val allIngredients = container.ingredientRepository.getAllIngredients().first().filterNotNull()
                    action.ingredients.forEach { ing ->
                        val ingUuid = allIngredients.find {
                            it.name.equals(ing.name, ignoreCase = true)
                        }?.id ?: UUID.randomUUID().also { newId ->
                            container.ingredientRepository.insertIngredient(
                                Ingredient(id = newId, name = ing.name)
                            )
                        }
                        container.recipeIngredientRepository.insertRecipeIngredient(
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

                    if (action.instructions.isNotEmpty()) {
                        container.instructionSectionRepository.insertSection(
                            InstructionSection(
                                recipeId = targetUuid,
                                sectionNumber = 1,
                                name = "Instructions"
                            )
                        )
                    }

                    action.instructions.forEachIndexed { idx, step ->
                        container.instructionRepository.insertInstruction(
                            Instruction(
                                recipeId = targetUuid,
                                sectionId = 1,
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
                    val nowStr = LocalDateTime.now().toString()
                    val existingList = action.shoppingListId?.let {
                        container.shoppingListRepository.getShoppingListById(it).first()
                    }
                    val targetListId = if (existingList != null) {
                        container.shoppingListRepository.updateList(
                            existingList.copy(name = action.name, dateModified = nowStr)
                        )
                        if (action.mode != "append") {
                            container.shoppingListRepository.getItemsForList(existingList.id).first()
                                .filterNotNull().forEach { container.shoppingListRepository.deleteItem(it) }
                        }
                        existingList.id
                    } else {
                        container.shoppingListRepository.insertList(
                            ShoppingList(name = action.name, dateCreated = nowStr, dateModified = nowStr)
                        )
                    }

                    val allIngredients = container.ingredientRepository.getAllIngredients().first()
                        .filterNotNull().toMutableList()
                    val allMeasures = container.measureRepository.getAllMeasures().first()
                        .filterNotNull().toMutableList()

                    action.shoppingItems.forEach { item ->
                        val cleanedName = com.seyone22.cook.helper.IngredientMatcher.normalizeIngredientName(item.name)
                            .ifBlank { item.name.trim() }
                        val itemKey = com.seyone22.cook.helper.IngredientMatcher.canonicalDedupeKey(cleanedName)
                        val ing = allIngredients.find {
                            com.seyone22.cook.helper.IngredientMatcher.canonicalDedupeKey(it.name) == itemKey ||
                                it.name.equals(cleanedName, ignoreCase = true)
                        } ?: Ingredient(id = UUID.randomUUID(), name = cleanedName).also {
                            container.ingredientRepository.insertIngredient(it)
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
                            container.measureRepository.insertMeasure(newMeasure)
                            val refreshed = container.measureRepository.getAllMeasures().first().filterNotNull()
                            allMeasures.clear()
                            allMeasures.addAll(refreshed)
                            refreshed.find { it.abbreviation.equals(unitStr, ignoreCase = true) }?.id ?: 1L
                        }

                        container.shoppingListRepository.insertItem(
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

    suspend fun encodeImageToBase64(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri) ?: return@runCatching null
            val decoded = BitmapFactory.decodeStream(stream)
            stream.close()
            if (decoded == null) return@runCatching null
            val original = context.contentResolver.openInputStream(uri)?.use { exifStream ->
                com.seyone22.cook.helper.ImageStorageHelper.applyExifOrientation(decoded, exifStream)
            } ?: decoded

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
}
