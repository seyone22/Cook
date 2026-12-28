package com.seyone22.cook.ui.screen.home.detail

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.Instruction
import com.seyone22.cook.data.model.InstructionSection
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.RecipeImage
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.ShoppingListItem
import com.seyone22.cook.data.repository.ingredient.IngredientRepository
import com.seyone22.cook.data.repository.ingredientVariant.IngredientVariantRepository
import com.seyone22.cook.data.repository.instruction.InstructionRepository
import com.seyone22.cook.data.repository.instructionsection.InstructionSectionRepository
import com.seyone22.cook.data.repository.measure.MeasureRepository
import com.seyone22.cook.data.repository.recipe.RecipeRepository
import com.seyone22.cook.data.repository.recipeImage.RecipeImageRepository
import com.seyone22.cook.data.repository.recipeIngredient.RecipeIngredientRepository
import com.seyone22.cook.data.repository.shoppingList.ShoppingListRepository
import com.seyone22.cook.helper.CookBomFileHandler
import com.seyone22.cook.helper.CookBomUsage
import com.seyone22.cook.service.fetchAndSaveLivePrices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class RecipeDetailUiState(
    val recipe: Recipe? = null,
    val images: List<RecipeImage> = emptyList(),
    val ingredients: List<RecipeIngredient> = emptyList(),
    val baseIngredients: List<Ingredient> = emptyList(),
    val instructions: List<Instruction> = emptyList(),
    val instructionSections: List<InstructionSection> = emptyList(),
    val measures: List<Measure> = emptyList(),
    val conversions: List<com.seyone22.cook.data.model.MeasureConversion> = emptyList(),
    val shoppingLists: List<ShoppingList> = emptyList(),
    val scaleFactor: Double = 1.0,
    val totalCost: Double = 0.0,
    val isLoading: Boolean = true,
    val ingredientPrices: Map<String, Double> = emptyMap()
)

class RecipeDetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val recipeRepository: RecipeRepository,
    private val recipeImageRepository: RecipeImageRepository,
    private val instructionRepository: InstructionRepository,
    private val instructionSectionRepository: InstructionSectionRepository,
    private val recipeIngredientRepository: RecipeIngredientRepository,
    private val ingredientRepository: IngredientRepository,
    private val measureRepository: MeasureRepository,
    private val measureConversionRepository: com.seyone22.cook.data.repository.measureConversion.MeasureConversionRepository,
    private val shoppingListRepository: ShoppingListRepository,
    private val ingredientVariantRepository: IngredientVariantRepository
) : ViewModel() {

    private val recipeIdString: String = checkNotNull(savedStateHandle["recipeId"])
    private val recipeId: UUID = UUID.fromString(recipeIdString)

    private val _scaleFactor = MutableStateFlow(1.0)
    private var hasAutoEnriched = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            enrichMissingIngredientsForRecipe()
        }
    }

    private suspend fun enrichMissingIngredientsForRecipe() {
        if (hasAutoEnriched) return
        val rIngredients = recipeIngredientRepository.getRecipeIngredientsForRecipe(recipeId)
            .firstOrNull().orEmpty().filterNotNull()
        if (rIngredients.isEmpty()) return
        hasAutoEnriched = true

        val jobs = rIngredients.map { ri ->
            viewModelScope.async(Dispatchers.IO) {
                val base = ingredientRepository.getIngredientById(ri.ingredientId).firstOrNull() ?: return@async
                val existingFoodId = ri.foodDbId?.takeIf { it.isNotBlank() }
                    ?: base.foodDbId?.takeIf { it.isNotBlank() }
                val hasCachedVariant = existingFoodId != null &&
                    ingredientVariantRepository.getCheapestPriceForIngredient(existingFoodId).firstOrNull() != null

                if (existingFoodId == null || !hasCachedVariant) {
                    val enriched = com.seyone22.cook.service.enrichAndFetchIngredientDetail(
                        ingredient = base,
                        ingredientRepository = ingredientRepository,
                        ingredientProductRepository = ingredientVariantRepository,
                        forceRefresh = false
                    )
                    if (enriched != null && ri.foodDbId != enriched.foodDbId) {
                        recipeIngredientRepository.updateRecipeIngredient(
                            ri.copy(foodDbId = enriched.foodDbId)
                        )
                    }
                } else if (ri.foodDbId.isNullOrBlank()) {
                    recipeIngredientRepository.updateRecipeIngredient(
                        ri.copy(foodDbId = existingFoodId)
                    )
                }
            }
        }
        jobs.awaitAll()
    }

    // Helper data class to group first batch of flows
    private data class RecipeData(
        val recipe: Recipe?,
        val images: List<RecipeImage>,
        val ingredients: List<RecipeIngredient>,
        val instructions: List<Instruction>
    )

    // Helper data class to group second batch of flows
    private data class AuxData(
        val measures: List<Measure>,
        val conversions: List<com.seyone22.cook.data.model.MeasureConversion>,
        val shoppingLists: List<ShoppingList>,
        val scale: Double
    )

    // 1. Combine core recipe data
    private val recipeDataFlow = combine(
        recipeRepository.getRecipeById(recipeId),
        recipeImageRepository.getImagesForRecipe(recipeId), // Ensure this method exists or use getAll().filter...
        recipeIngredientRepository.getRecipeIngredientsForRecipe(recipeId),
        instructionRepository.getInstructionsForRecipe(recipeId)
    ) { recipe, images, ingredients, instructions ->
        RecipeData(
            recipe = recipe,
            images = images.filterNotNull(),           // Converts List<T?> to List<T>
            ingredients = ingredients.filterNotNull(), // Converts List<T?> to List<T>
            instructions = instructions.filterNotNull()
        )
    }

    // 2. Combine auxiliary data
    private val auxDataFlow = combine(
        measureRepository.getAllMeasures(),
        measureConversionRepository.getAllMeasureConversions(),
        shoppingListRepository.getAllShoppingLists(),
        _scaleFactor
    ) { measures, conversions, shoppingLists, scale ->
        AuxData(
            measures.filterNotNull(),
            conversions.filterNotNull(),
            shoppingLists.filterNotNull(),
            scale
        )
    }

    // 3. Merge everything into UiState
    val uiState: StateFlow<RecipeDetailUiState> = combine(
        recipeDataFlow,
        auxDataFlow
    ) { rData, aData ->
        // Fetch remaining one-off data (Sections, Base Ingredients, Costs)
        // Note: For strict correctness these should be flows too, but fetching on data change is acceptable here
        val sections = (instructionSectionRepository.getSectionsForRecipe(recipeId).firstOrNull() ?: emptyList()).filterNotNull()

        val baseIngredients = rData.ingredients.mapNotNull { ri ->
            ingredientRepository.getIngredientById(ri.ingredientId).firstOrNull()
        }
        val baseById = baseIngredients.associateBy { it.id }

        // Calculate proportional cost per RecipeIngredient AND build Price Map
        val priceMap = mutableMapOf<String, Double>()
        var cost = 0.0

        rData.ingredients.forEach { ri ->
            val baseIng = baseById[ri.ingredientId]
            val foodId = baseIng?.foodDbId?.takeIf { it.isNotBlank() }
                ?: ri.foodDbId?.takeIf { it.isNotBlank() }
            val preferredUniqueId = baseIng?.preferredProductUniqueId?.takeIf { it.isNotBlank() }
            val selectedProduct = preferredUniqueId?.let {
                ingredientVariantRepository.getIngredientProductByUniqueId(it).firstOrNull()
            } ?: if (!foodId.isNullOrBlank()) {
                ingredientVariantRepository.getCheapestPriceForIngredient(foodId).firstOrNull()
            } else {
                null
            }

            val prodPrice = selectedProduct?.price ?: 0.0
            val lineCost = if (selectedProduct != null && prodPrice > 0.0) {
                computeProportionalCost(
                    ingredientName = ri.name,
                    reqQty = ri.quantity,
                    reqUnit = ri.unit,
                    prodPrice = prodPrice,
                    prodQty = selectedProduct.quantity,
                    prodUnit = selectedProduct.item_unit
                )
            } else {
                0.0
            }

            priceMap[ri.id.toString()] = lineCost
            if (!foodId.isNullOrBlank() && !priceMap.containsKey(foodId)) {
                priceMap[foodId] = lineCost
            }
            cost += lineCost
        }

        RecipeDetailUiState(
            recipe = rData.recipe,
            images = rData.images,
            ingredients = rData.ingredients,
            baseIngredients = baseIngredients,
            instructions = rData.instructions,
            instructionSections = sections,
            measures = aData.measures,
            conversions = aData.conversions,
            shoppingLists = aData.shoppingLists,
            scaleFactor = aData.scale,
            totalCost = cost * aData.scale,
            isLoading = false,
            ingredientPrices = priceMap
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RecipeDetailUiState(isLoading = true)
    )

    fun updateScaleFactor(newFactor: Double) {
        _scaleFactor.value = newFactor
    }

    fun incrementMakeCounter() {
        viewModelScope.launch(Dispatchers.IO) {
            recipeRepository.incrementTimesMade(recipeId)
        }
    }

    private fun computeProportionalCost(
        ingredientName: String,
        reqQty: Double,
        reqUnit: String,
        prodPrice: Double,
        prodQty: Double,
        prodUnit: String?
    ): Double {
        if (reqQty <= 0.0 || prodPrice <= 0.0 || prodQty <= 0.0) return 0.0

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
                "", "pc", "pcs", "piece", "unit", "whole", "large", "medium", "small", "pack", "clove" -> "count" to qty
                else -> null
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
        val prodBase = toBase(prodQty, prodUnit)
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
            reqUnit.trim().equals(prodUnit?.trim(), ignoreCase = true) && prodQty > 0.0 -> {
                (reqQty / prodQty) * prodPrice
            }
            else -> 0.0
        }
    }

    fun deleteRecipe() {
        viewModelScope.launch {
            val recipe = uiState.value.recipe ?: return@launch
            recipeRepository.deleteRecipe(recipe)
        }
    }

    fun addAllToShoppingList(listId: Long) {
        viewModelScope.launch {
            val state = uiState.value
            val recipe = state.recipe ?: return@launch
            val allMeasures = state.measures
            val existingItems = shoppingListRepository.getAllItems().first()
                .filterNotNull()
                .filter { it.shoppingListId == listId }
                .toMutableList()

            state.ingredients.forEach { ri ->
                val scaledQty = ri.quantity * _scaleFactor.value
                val unitKey = ri.unit.trim()
                val measureId = allMeasures.find {
                    it.abbreviation.equals(unitKey, ignoreCase = true) ||
                        it.name.equals(unitKey, ignoreCase = true)
                }?.id ?: 1L
                val sectionName = ri.section?.takeIf { it.isNotBlank() } ?: recipe.name
                val newUsage = CookBomUsage(
                    section = sectionName,
                    quantity = scaledQty,
                    unit = unitKey.ifBlank { "pcs" },
                    note = ri.notes?.takeIf { it.isNotBlank() }
                )

                val existing = existingItems.find {
                    it.ingredientId == ri.ingredientId && it.measureId == measureId
                }
                if (existing != null) {
                    val mergedBreakdowns = CookBomFileHandler.decodeBreakdowns(existing.breakdownsJson) + newUsage
                    val updated = existing.copy(
                        quantity = existing.quantity + scaledQty,
                        breakdownsJson = CookBomFileHandler.encodeBreakdowns(mergedBreakdowns)
                    )
                    shoppingListRepository.updateItem(updated)
                    existingItems[existingItems.indexOf(existing)] = updated
                } else {
                    val created = ShoppingListItem(
                        ingredientId = ri.ingredientId,
                        quantity = scaledQty,
                        measureId = measureId,
                        shoppingListId = listId,
                        breakdownsJson = CookBomFileHandler.encodeBreakdowns(listOf(newUsage))
                    )
                    shoppingListRepository.insertItem(created)
                    existingItems.add(created)
                }
            }
        }
    }

    fun generateShoppingList(
        onCreated: (Long) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val state = uiState.value
                val recipe = state.recipe ?: throw IllegalStateException("Recipe not loaded")
                val bomJson = CookBomFileHandler.buildCookBomFromRecipeJson(
                    recipe = recipe,
                    recipeIngredients = state.ingredients,
                    baseIngredients = state.baseIngredients,
                    scaleFactor = _scaleFactor.value
                )
                val listId = CookBomFileHandler.importCookBomJson(
                    rawJson = bomJson,
                    shoppingListRepository = shoppingListRepository,
                    ingredientRepository = ingredientRepository,
                    ingredientVariantRepository = ingredientVariantRepository,
                    measureRepository = measureRepository
                )
                onCreated(listId)

                // Fetch live FoodRepo prices across all supermarkets in the background
                val foodDbIds = state.ingredients.mapNotNull { ri ->
                    ri.foodDbId?.takeIf { it.isNotBlank() }
                        ?: state.baseIngredients.find { it.id == ri.ingredientId }?.foodDbId?.takeIf { it.isNotBlank() }
                }.distinct()
                withContext(Dispatchers.IO) {
                    for (foodDbId in foodDbIds) {
                        fetchAndSaveLivePrices(
                            foodDbId = foodDbId,
                            ingredientProductRepository = ingredientVariantRepository
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e("RecipeDetailVM", "Failed to generate shopping list", e)
                onError(e.message ?: "Failed to generate shopping list")
            }
        }
    }

    fun exportRecipeAsCookBom(
        context: Context,
        uri: Uri,
        onExported: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val state = uiState.value
                val recipe = state.recipe ?: throw IllegalStateException("Recipe not loaded")
                val bomJson = CookBomFileHandler.buildCookBomFromRecipeJson(
                    recipe = recipe,
                    recipeIngredients = state.ingredients,
                    baseIngredients = state.baseIngredients,
                    scaleFactor = _scaleFactor.value
                )
                CookBomFileHandler.exportCookBomToUri(context, uri, bomJson)
                onExported()
            } catch (e: Exception) {
                Log.e("RecipeDetailVM", "Failed to export .cookbom", e)
                onError(e.message ?: "Failed to export .cookbom")
            }
        }
    }
}