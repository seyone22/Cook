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
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.util.Locale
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

                    val allIngredients = container.ingredientRepository.getAllIngredients().first()
                        .filterNotNull().toMutableList()
                    action.ingredients.forEach { ing ->
                        val cleanedName = com.seyone22.cook.helper.IngredientMatcher.normalizeIngredientName(ing.name)
                            .ifBlank { ing.name.trim() }
                        val ingKey = com.seyone22.cook.helper.IngredientMatcher.canonicalDedupeKey(cleanedName)
                        var matchedIng = allIngredients.find {
                            com.seyone22.cook.helper.IngredientMatcher.canonicalDedupeKey(it.name) == ingKey ||
                                it.name.equals(cleanedName, ignoreCase = true) ||
                                it.name.equals(ing.name, ignoreCase = true)
                        }
                        if (matchedIng == null) {
                            val created = Ingredient(id = UUID.randomUUID(), name = cleanedName)
                            container.ingredientRepository.insertIngredient(created)
                            allIngredients.add(created)
                            matchedIng = created
                        }
                        if (matchedIng.foodDbId.isNullOrBlank()) {
                            runCatching {
                                enrichAndFetchIngredientDetail(
                                    ingredient = matchedIng,
                                    ingredientRepository = container.ingredientRepository,
                                    ingredientProductRepository = container.ingredientVariantRepository,
                                    forceRefresh = false
                                )
                            }
                            matchedIng = container.ingredientRepository.getIngredientById(matchedIng.id).firstOrNull()
                                ?: matchedIng
                        }
                        container.recipeIngredientRepository.insertRecipeIngredient(
                            RecipeIngredient(
                                recipeId = targetUuid,
                                ingredientId = matchedIng.id,
                                foodDbId = matchedIng.foodDbId,
                                name = matchedIng.name,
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

    /**
     * Executes device-local steps and returns native Gemini `functionResponse` parts
     * so multi-round continuations preserve exact `functionCall` -> `functionResponse` pairing.
     */
    suspend fun executeClientStepsAsFunctionResponses(
        container: AppContainer,
        steps: List<CookChatClientStep>,
        fallbackRecipeId: String? = null
    ): List<kotlinx.serialization.json.JsonObject> = withContext(Dispatchers.IO) {
        steps.map { step ->
            val toolName = step.toolName?.takeIf { it.isNotBlank() } ?: when (step.stepType) {
                "READ_RECIPE" -> "read_saved_recipe"
                "ENRICH_AND_VERIFY_PRICING" -> "enrich_and_verify_recipe_pricing"
                "DEDUPE_INGREDIENTS" -> "deduplicate_ingredients"
                "AUDIT_INGREDIENT_MAPPINGS" -> "audit_ingredient_mappings"
                "FIX_INGREDIENT_MAPPING" -> "fix_ingredient_mapping"
                else -> step.stepType.lowercase()
            }
            val report = executeClientSteps(
                container = container,
                steps = listOf(step),
                fallbackRecipeId = fallbackRecipeId
            )
            kotlinx.serialization.json.buildJsonObject {
                put(
                    "functionResponse",
                    kotlinx.serialization.json.buildJsonObject {
                        put("name", kotlinx.serialization.json.JsonPrimitive(toolName))
                        put(
                            "response",
                            kotlinx.serialization.json.buildJsonObject {
                                put("ok", kotlinx.serialization.json.JsonPrimitive(true))
                                put("stepType", kotlinx.serialization.json.JsonPrimitive(step.stepType))
                                put("report", kotlinx.serialization.json.JsonPrimitive(report))
                            }
                        )
                    }
                )
            }
        }
    }

    /**
     * Executes device-local multi-step agent actions (reading ungrounded recipes,
     * running FoodRepo enrichment + proportional LKR cost verification, and deduplicating
     * the ingredient library) and returns a structured report for the next LLM round.
     */
    suspend fun executeClientSteps(
        container: AppContainer,
        steps: List<CookChatClientStep>,
        fallbackRecipeId: String? = null
    ): String = withContext(Dispatchers.IO) {
        if (steps.isEmpty()) return@withContext ""
        val sb = StringBuilder()
        sb.appendLine("[DEVICE_TOOL_RESULTS]")

        for (step in steps) {
            when (step.stepType) {
                "READ_RECIPE" -> {
                    val recipe = resolveRecipe(container, step.recipeId, step.recipeName)
                    if (recipe == null) {
                        sb.appendLine(
                            "READ_RECIPE: Not found (recipeId=${step.recipeId ?: "null"}, recipeName=${step.recipeName ?: "null"})"
                        )
                    } else {
                        sb.appendLine(formatRecipeForDeviceResult(container, recipe))
                    }
                }

                "ENRICH_AND_VERIFY_PRICING" -> {
                    val targetId = step.recipeId?.takeIf { it.isNotBlank() } ?: fallbackRecipeId
                    val recipe = resolveRecipe(container, targetId, step.recipeName)
                    if (recipe == null) {
                        sb.appendLine(
                            "ENRICH_AND_VERIFY_PRICING: Recipe not found (recipeId=${targetId ?: "null"}, recipeName=${step.recipeName ?: "null"})"
                        )
                    } else {
                        sb.appendLine(enrichAndVerifyRecipePricing(container, recipe, forceRefresh = step.forceRefresh))
                    }
                }

                "DEDUPE_INGREDIENTS" -> {
                    val merged = deduplicateIngredients(
                        ingredientRepository = container.ingredientRepository,
                        recipeIngredientRepository = container.recipeIngredientRepository,
                        shoppingListRepository = container.shoppingListRepository
                    )
                    sb.appendLine("DEDUPE_INGREDIENTS: Merged $merged duplicate ingredient(s).")
                }

                "AUDIT_INGREDIENT_MAPPINGS" -> {
                    sb.appendLine(auditIngredientMappings(container, step.filter ?: "all"))
                }

                "FIX_INGREDIENT_MAPPING" -> {
                    sb.appendLine(fixIngredientMappings(container, step.fixes))
                }

                else -> {
                    sb.appendLine("UNKNOWN_STEP: ${step.stepType}")
                }
            }
        }

        sb.toString().trim()
    }

    private suspend fun resolveRecipe(
        container: AppContainer,
        recipeId: String?,
        recipeName: String?
    ): Recipe? {
        val allRecipes = container.recipeRepository.getAllRecipes().first().filterNotNull()
        val parsedUuid = recipeId?.trim()?.takeIf { it.isNotBlank() }?.let {
            runCatching { UUID.fromString(it) }.getOrNull()
        }
        if (parsedUuid != null) {
            allRecipes.find { it.id == parsedUuid }?.let { return it }
        }
        val targetName = recipeName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return allRecipes.find { it.name.equals(targetName, ignoreCase = true) }
            ?: allRecipes.find { it.name.contains(targetName, ignoreCase = true) }
    }

    private suspend fun formatRecipeForDeviceResult(
        container: AppContainer,
        recipe: Recipe
    ): String {
        val allIngredients = container.ingredientRepository.getAllIngredients().first().filterNotNull()
        val ingredientById = allIngredients.associateBy { it.id }
        val recipeIngredients = container.recipeIngredientRepository
            .getRecipeIngredientsForRecipe(recipe.id).first().filterNotNull()
        val sections = container.instructionSectionRepository
            .getSectionsForRecipe(recipe.id).first().filterNotNull()
            .associateBy { it.id.toString() }
        val instructions = container.instructionRepository
            .getInstructionsForRecipe(recipe.id).first().filterNotNull()
            .sortedBy { it.stepNumber }

        val sb = StringBuilder()
        sb.appendLine("READ_RECIPE:")
        sb.appendLine("Recipe ID: ${recipe.id}")
        sb.appendLine("Name: ${recipe.name}")
        sb.appendLine("Servings: ${recipe.servingSize} | Prep: ${recipe.prepTime}m | Cook: ${recipe.cookTime}m")
        if (!recipe.description.isNullOrBlank()) {
            sb.appendLine("Description: ${recipe.description}")
        }
        sb.appendLine("Ingredients (${recipeIngredients.size}):")
        for (ri in recipeIngredients) {
            val baseIng = ingredientById[ri.ingredientId]
            val foodId = ri.foodDbId?.takeIf { it.isNotBlank() } ?: baseIng?.foodDbId?.takeIf { it.isNotBlank() }
            val lineCost = computeLineCostForRecipeIngredient(container, ri, baseIng)
            val costTag = if (lineCost > 0.0) {
                String.format(Locale.US, "LKR %.2f", lineCost)
            } else {
                "UNPRICED"
            }
            val secPrefix = ri.section?.takeIf { it.isNotBlank() }?.let { "[$it] " } ?: ""
            val noteSuffix = ri.notes?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            sb.appendLine(
                "- $secPrefix${ri.name}: ${ri.quantity} ${ri.unit}$noteSuffix | foodDbId=${foodId ?: "UNMAPPED"} | cost=$costTag"
            )
        }
        sb.appendLine("Instructions (${instructions.size}):")
        for (inst in instructions) {
            val secName = inst.sectionId?.toString()?.let { sections[it]?.name }?.takeIf { it.isNotBlank() }
            val prefix = if (secName != null) "[$secName] " else ""
            sb.appendLine("${inst.stepNumber}. $prefix${inst.description}")
        }
        return sb.toString().trim()
    }

    private suspend fun enrichAndVerifyRecipePricing(
        container: AppContainer,
        recipe: Recipe,
        forceRefresh: Boolean = false
    ): String {
        val recipeIngredients = container.recipeIngredientRepository
            .getRecipeIngredientsForRecipe(recipe.id).first().filterNotNull()
        val allIngredients = container.ingredientRepository.getAllIngredients().first().filterNotNull()
        val ingredientById = allIngredients.associateBy { it.id }.toMutableMap()

        var totalCost = 0.0
        var pricedCount = 0
        var mappedCount = 0
        val lineReports = mutableListOf<String>()

        for (ri in recipeIngredients) {
            var baseIng = ingredientById[ri.ingredientId]
            var foodId = ri.foodDbId?.takeIf { it.isNotBlank() }
                ?: baseIng?.foodDbId?.takeIf { it.isNotBlank() }

            val existingCheapest = foodId?.let {
                container.ingredientVariantRepository.getCheapestPriceForIngredient(it).firstOrNull()
            }
            val hasValidExistingPrice = existingCheapest != null && (existingCheapest.price ?: 0.0) >= 15.0

            if (baseIng != null && (forceRefresh || foodId == null || !hasValidExistingPrice)) {
                enrichAndFetchIngredientDetail(
                    ingredient = baseIng,
                    ingredientRepository = container.ingredientRepository,
                    ingredientProductRepository = container.ingredientVariantRepository,
                    forceRefresh = forceRefresh
                )
                val refreshed = container.ingredientRepository.getIngredientById(baseIng.id).firstOrNull()
                if (refreshed != null) {
                    baseIng = refreshed
                    ingredientById[refreshed.id] = refreshed
                }
                foodId = refreshed?.foodDbId?.takeIf { it.isNotBlank() } ?: foodId

                if (!foodId.isNullOrBlank() && ri.foodDbId.isNullOrBlank()) {
                    container.recipeIngredientRepository.updateRecipeIngredient(
                        ri.copy(foodDbId = foodId)
                    )
                }
            }

            if (!foodId.isNullOrBlank()) {
                mappedCount++
                val existingCheapest = container.ingredientVariantRepository
                    .getCheapestPriceForIngredient(foodId).firstOrNull()
                if (existingCheapest == null) {
                    fetchAndSaveLivePrices(foodId, container.ingredientVariantRepository)
                }
            }

            val lineCost = computeLineCostForRecipeIngredient(container, ri.copy(foodDbId = foodId), baseIng)
            if (lineCost > 0.0) {
                pricedCount++
                totalCost += lineCost
            }
            val costLabel = if (lineCost > 0.0) {
                String.format(Locale.US, "LKR %.2f", lineCost)
            } else {
                "UNPRICED"
            }
            lineReports.add(
                "- ${ri.name} (${ri.quantity} ${ri.unit}): foodDbId=${foodId ?: "UNMAPPED"}, cost=$costLabel"
            )
        }

        val sb = StringBuilder()
        sb.appendLine(
            String.format(
                Locale.US,
                "ENRICH_AND_VERIFY_PRICING: Recipe=\"%s\" (id=%s) | Mapped=%d/%d | Priced=%d/%d | Total=LKR %.2f",
                recipe.name,
                recipe.id.toString(),
                mappedCount,
                recipeIngredients.size,
                pricedCount,
                recipeIngredients.size,
                totalCost
            )
        )
        lineReports.forEach { sb.appendLine(it) }
        return sb.toString().trim()
    }

    private suspend fun computeLineCostForRecipeIngredient(
        container: AppContainer,
        ri: RecipeIngredient,
        baseIng: Ingredient?
    ): Double {
        val foodId = ri.foodDbId?.takeIf { it.isNotBlank() }
            ?: baseIng?.foodDbId?.takeIf { it.isNotBlank() }
            ?: return 0.0
        val preferredUniqueId = baseIng?.preferredProductUniqueId?.takeIf { it.isNotBlank() }
        val selectedProduct = if (preferredUniqueId != null) {
            container.ingredientVariantRepository.getIngredientProductByUniqueId(preferredUniqueId).firstOrNull()
                ?: container.ingredientVariantRepository.getCheapestPriceForIngredient(foodId).firstOrNull()
        } else {
            container.ingredientVariantRepository.getCheapestPriceForIngredient(foodId).firstOrNull()
        } ?: return 0.0
        val prodPrice = selectedProduct.price ?: 0.0
        if (prodPrice <= 0.0) return 0.0
        return computeProportionalCost(
            ingredientName = ri.name,
            reqQty = ri.quantity,
            reqUnit = ri.unit,
            prodPrice = prodPrice,
            prodQty = selectedProduct.quantity,
            prodUnit = selectedProduct.item_unit,
            productName = selectedProduct.productName
        )
    }

    internal fun computeProportionalCost(
        ingredientName: String,
        reqQty: Double,
        reqUnit: String,
        prodPrice: Double,
        prodQty: Double,
        prodUnit: String?,
        productName: String = ""
    ): Double {
        if (reqQty <= 0.0 || prodPrice <= 0.0) return 0.0

        var effectiveProdQty = if (prodQty > 0.0) prodQty else 1.0
        var effectiveProdUnit = prodUnit?.trim().orEmpty()

        // Handle compound item_unit strings like "10 pcs" or "500g" when prodQty is 1.0
        if (effectiveProdQty == 1.0 && effectiveProdUnit.isNotBlank()) {
            val embedded = Regex("""^(\d+(?:\.\d+)?)\s*([a-zA-Z]+)$""").find(effectiveProdUnit)
            if (embedded != null) {
                val parsedNum = embedded.groupValues[1].toDoubleOrNull()
                if (parsedNum != null && parsedNum > 0.0) {
                    effectiveProdQty = parsedNum
                    effectiveProdUnit = embedded.groupValues[2]
                }
            }
        }

        fun toBase(qty: Double, unitRaw: String?): Pair<String, Double>? {
            val u = unitRaw?.trim()?.lowercase()?.removeSuffix("s").orEmpty()
            return when (u) {
                "g", "gram" -> "mass" to qty
                "kg", "kilogram" -> "mass" to qty * 1000.0
                "mg" -> "mass" to qty * 0.001
                "oz", "ounce" -> "mass" to qty * 28.3495
                "lb", "pound" -> "mass" to qty * 453.592
                "ml", "milliliter", "millilitre" -> "vol" to qty
                "l", "liter", "litre" -> "vol" to qty * 1000.0
                "tsp", "teaspoon" -> "vol" to qty * 5.0
                "tbsp", "tablespoon" -> "vol" to qty * 15.0
                "cup" -> "vol" to qty * 240.0
                "pinch" -> "vol" to qty * 0.3
                "dash" -> "vol" to qty * 0.6
                "doz", "dozen" -> "count" to qty * 12.0
                "", "pc", "piece", "unit", "whole", "large", "medium", "small",
                "ea", "each", "no", "egg", "clove", "pack", "pkt", "packet",
                "box", "tray", "carton", "tin", "can", "jar", "bottle",
                "bar", "block", "bunch", "head", "sprig", "slice", "sheet", "stick" -> "count" to qty
                else -> null
            }
        }

        // If a count-based product is stored as 1 pack/tray/box, extract e.g. "10s" or "12 pcs" from productName
        val prodUnitClean = effectiveProdUnit.lowercase().removeSuffix("s")
        if (effectiveProdQty == 1.0 && productName.isNotBlank() &&
            prodUnitClean in setOf("", "pack", "pkt", "packet", "tray", "box", "carton", "pc", "unit", "ea", "each")
        ) {
            val packMatch = Regex("""\b(\d{1,3})\s*(?:s|pcs|pc|pack|eggs?|count)\b""", RegexOption.IGNORE_CASE)
                .find(productName)
            val packCount = packMatch?.groupValues?.get(1)?.toDoubleOrNull()
            if (packCount != null && packCount > 1.0) {
                effectiveProdQty = packCount
            }
        }

        fun avgUnitGrams(name: String): Double {
            val n = name.lowercase()
            return when {
                n.contains("egg") -> 55.0
                n.contains("apple") || n.contains("onion") || n.contains("potato") || n.contains("tomato") -> 150.0
                n.contains("banana") || n.contains("orange") -> 120.0
                n.contains("lemon") || n.contains("lime") -> 70.0
                n.contains("garlic") -> 5.0
                else -> 100.0
            }
        }

        val reqBase = toBase(reqQty, reqUnit)
        val prodBase = toBase(effectiveProdQty, effectiveProdUnit)
        val density = com.seyone22.cook.helper.MeasurementConverter.getDensityFor(ingredientName)

        return when {
            reqBase != null && prodBase != null && reqBase.first == prodBase.first && prodBase.second > 0.0 -> {
                (reqBase.second / prodBase.second) * prodPrice
            }
            reqBase?.first == "vol" && prodBase?.first == "mass" && prodBase.second > 0.0 -> {
                val reqGrams = reqBase.second * density
                (reqGrams / prodBase.second) * prodPrice
            }
            reqBase?.first == "mass" && prodBase?.first == "vol" && prodBase.second > 0.0 -> {
                val reqMl = reqBase.second / density
                (reqMl / prodBase.second) * prodPrice
            }
            reqBase?.first == "count" && prodBase?.first == "mass" && prodBase.second > 0.0 -> {
                val reqGrams = reqBase.second * avgUnitGrams(ingredientName)
                (reqGrams / prodBase.second) * prodPrice
            }
            reqUnit.trim().equals(effectiveProdUnit, ignoreCase = true) && effectiveProdQty > 0.0 -> {
                (reqQty / effectiveProdQty) * prodPrice
            }
            else -> 0.0
        }
    }

    suspend fun deduplicateIngredients(
        ingredientRepository: com.seyone22.cook.data.repository.ingredient.IngredientRepository,
        recipeIngredientRepository: com.seyone22.cook.data.repository.recipeIngredient.RecipeIngredientRepository,
        shoppingListRepository: com.seyone22.cook.data.repository.shoppingList.ShoppingListRepository
    ): Int = withContext(Dispatchers.IO) {
        val allIngredients = ingredientRepository.getAllIngredients().first().filterNotNull()
        val allRecipeIngredients = recipeIngredientRepository.getAllRecipeIngredients().first().filterNotNull()
        val allShoppingItems = shoppingListRepository.getAllItems().first().filterNotNull()

        val groups = allIngredients.groupBy {
            com.seyone22.cook.helper.IngredientMatcher.canonicalDedupeKey(it.name)
        }.filterKeys { it.isNotBlank() }

        var mergedCount = 0
        for ((_, group) in groups) {
            if (group.size <= 1) continue

            val sorted = group.sortedWith(
                compareByDescending<Ingredient> { !it.foodDbId.isNullOrBlank() }
                    .thenByDescending { it.image.isNotBlank() }
                    .thenByDescending { it.comment.isNotBlank() }
                    .thenBy { it.name.contains("(") || it.name.contains(" or ", ignoreCase = true) }
                    .thenBy { it.name.length }
            )
            val survivor = sorted.first()
            val duplicates = sorted.drop(1)

            val cleanerName = group
                .map { com.seyone22.cook.helper.IngredientMatcher.normalizeIngredientName(it.name) }
                .filter { it.isNotBlank() }
                .minByOrNull { it.length } ?: survivor.name

            val mergedSurvivor = survivor.copy(
                name = if (survivor.name.contains("(") || survivor.name.startsWith("of ", ignoreCase = true)) cleanerName else survivor.name,
                foodDbId = survivor.foodDbId ?: duplicates.firstNotNullOfOrNull { it.foodDbId?.takeIf { id -> id.isNotBlank() } },
                image = survivor.image.ifBlank { duplicates.firstOrNull { it.image.isNotBlank() }?.image.orEmpty() },
                comment = survivor.comment.ifBlank { duplicates.firstOrNull { it.comment.isNotBlank() }?.comment.orEmpty() },
                dietary_flags = survivor.dietary_flags.ifEmpty { duplicates.firstOrNull { it.dietary_flags.isNotEmpty() }?.dietary_flags.orEmpty() },
                flavor_profile = survivor.flavor_profile.ifEmpty { duplicates.firstOrNull { it.flavor_profile.isNotEmpty() }?.flavor_profile.orEmpty() },
                preferredProductUniqueId = survivor.preferredProductUniqueId ?: duplicates.firstNotNullOfOrNull { it.preferredProductUniqueId }
            )
            if (mergedSurvivor != survivor) {
                ingredientRepository.updateIngredient(mergedSurvivor)
            }

            val dupIds = duplicates.map { it.id }.toSet()

            allRecipeIngredients
                .filter { it.ingredientId in dupIds }
                .forEach { ri ->
                    recipeIngredientRepository.updateRecipeIngredient(
                        ri.copy(
                            ingredientId = mergedSurvivor.id,
                            foodDbId = ri.foodDbId ?: mergedSurvivor.foodDbId
                        )
                    )
                }

            allShoppingItems
                .filter { it.ingredientId in dupIds }
                .forEach { si ->
                    shoppingListRepository.updateItem(si.copy(ingredientId = mergedSurvivor.id))
                }

            duplicates.forEach { dup ->
                ingredientRepository.deleteIngredient(dup)
                mergedCount++
            }
        }
        mergedCount
    }

    private suspend fun auditIngredientMappings(
        container: AppContainer,
        filter: String
    ): String {
        val allIngredients = container.ingredientRepository.getAllIngredients().first()
            .filterNotNull().sortedBy { it.name.lowercase() }
        val allRecipeIngredients = container.recipeIngredientRepository.getAllRecipeIngredients().first()
            .filterNotNull()
        val usageCounts = allRecipeIngredients.groupingBy { it.ingredientId }.eachCount()

        val rows = mutableListOf<String>()
        var unmappedCount = 0
        var unpricedCount = 0

        for (ing in allIngredients) {
            val foodId = ing.foodDbId?.takeIf { it.isNotBlank() }
            val cheapest = foodId?.let {
                container.ingredientVariantRepository.getCheapestPriceForIngredient(it).firstOrNull()
            }
            val price = cheapest?.price
            val isUnmapped = foodId == null
            val isUnpricedOrSuspicious = price == null || price <= 0.0 || price < 15.0
            if (isUnmapped) unmappedCount++
            if (isUnpricedOrSuspicious) unpricedCount++

            val hasIssue = isUnmapped || isUnpricedOrSuspicious || ing.name.contains("(") ||
                ing.name.contains(" or ", ignoreCase = true)
            if (filter.equals("issues", ignoreCase = true) && !hasIssue) continue

            val priceLabel = if (price != null && price > 0.0) {
                String.format(Locale.US, "LKR %.2f/%s%s", price, cheapest.quantity, cheapest.item_unit)
            } else {
                "NO_PRICE"
            }
            rows.add(
                "- ${ing.name} (id=${ing.id}) | foodDbId=${foodId ?: "UNMAPPED"} | cheapest=$priceLabel | usedIn=${usageCounts[ing.id] ?: 0}"
            )
        }

        val sb = StringBuilder()
        sb.appendLine(
            "AUDIT_INGREDIENT_MAPPINGS: Total=${allIngredients.size}, Unmapped=$unmappedCount, UnpricedOrLow=$unpricedCount, Shown=${rows.take(120).size}"
        )
        rows.take(120).forEach { sb.appendLine(it) }
        return sb.toString().trim()
    }

    private suspend fun fixIngredientMappings(
        container: AppContainer,
        fixes: List<CookChatIngredientFix>
    ): String {
        if (fixes.isEmpty()) return "FIX_INGREDIENT_MAPPING: No fixes provided."
        val allIngredients = container.ingredientRepository.getAllIngredients().first().filterNotNull()
        val allRecipeIngredients = container.recipeIngredientRepository.getAllRecipeIngredients().first().filterNotNull()
        val reports = mutableListOf<String>()

        for (fix in fixes) {
            val targetUuid = fix.ingredientId?.trim()?.takeIf { it.isNotBlank() }?.let {
                runCatching { UUID.fromString(it) }.getOrNull()
            }
            val ing = (if (targetUuid != null) allIngredients.find { it.id == targetUuid } else null)
                ?: allIngredients.find { it.name.equals(fix.currentName.trim(), ignoreCase = true) }

            if (ing == null) {
                reports.add("- ${fix.currentName}: NOT_FOUND")
                continue
            }

            val updatedName = fix.newName?.trim()?.takeIf { it.isNotBlank() } ?: ing.name
            val updatedFoodId = fix.newFoodDbId?.trim()?.takeIf { it.isNotBlank() } ?: ing.foodDbId

            var updatedIng = ing.copy(name = updatedName, foodDbId = updatedFoodId)
            container.ingredientRepository.updateIngredient(updatedIng)

            // Propagate clean name and foodDbId to all recipe_ingredients referencing this Ingredient
            allRecipeIngredients
                .filter { it.ingredientId == ing.id }
                .forEach { ri ->
                    container.recipeIngredientRepository.updateRecipeIngredient(
                        ri.copy(
                            name = updatedName,
                            foodDbId = updatedFoodId ?: ri.foodDbId
                        )
                    )
                }

            if (fix.refreshPrices) {
                enrichAndFetchIngredientDetail(
                    ingredient = updatedIng,
                    ingredientRepository = container.ingredientRepository,
                    ingredientProductRepository = container.ingredientVariantRepository,
                    forceRefresh = true
                )
                updatedIng = container.ingredientRepository.getIngredientById(ing.id).firstOrNull() ?: updatedIng
            }

            val cheapest = updatedIng.foodDbId?.takeIf { it.isNotBlank() }?.let { fid ->
                container.ingredientVariantRepository.getCheapestPriceForIngredient(fid).firstOrNull()
            }
            val priceTag = cheapest?.price?.let { String.format(Locale.US, "LKR %.2f", it) } ?: "NO_PRICE"
            reports.add(
                "- ${fix.currentName} -> ${updatedIng.name} | foodDbId=${updatedIng.foodDbId ?: "UNMAPPED"} | cheapest=$priceTag"
            )
        }

        return buildString {
            appendLine("FIX_INGREDIENT_MAPPING: Processed ${fixes.size} fix(es):")
            reports.forEach { appendLine(it) }
        }.trim()
    }
}
