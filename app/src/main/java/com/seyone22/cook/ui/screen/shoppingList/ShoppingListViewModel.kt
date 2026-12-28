package com.seyone22.cook.ui.screen.shoppingList

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.IngredientProduct
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.ShoppingListItem
import com.seyone22.cook.data.repository.ingredient.IngredientRepository
import com.seyone22.cook.data.repository.ingredientVariant.IngredientVariantRepository
import com.seyone22.cook.data.repository.instruction.InstructionRepository
import com.seyone22.cook.data.repository.measure.MeasureRepository
import com.seyone22.cook.data.repository.recipe.RecipeRepository
import com.seyone22.cook.data.repository.recipeImage.RecipeImageRepository
import com.seyone22.cook.data.repository.recipeIngredient.RecipeIngredientRepository
import com.seyone22.cook.data.repository.shoppingList.ShoppingListRepository
import com.seyone22.cook.helper.CookBomFileHandler
import com.seyone22.cook.helper.CookBomUsage
import com.seyone22.cook.parser.parseItemString
import com.seyone22.cook.service.fetchAndSaveLivePrices
import com.seyone22.cook.ui.common.ViewState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.ceil

class ShoppingListViewModel(
    private val recipeRepository: RecipeRepository,
    private val recipeImageRepository: RecipeImageRepository,
    private val instructionRepository: InstructionRepository,
    private val recipeIngredientRepository: RecipeIngredientRepository,
    private val ingredientVariantRepository: IngredientVariantRepository,
    private val measureRepository: MeasureRepository,
    private val ingredientRepository: IngredientRepository,
    private val shoppingListRepository: ShoppingListRepository
) : ViewModel() {

    enum class GroupingMode {
        BY_STORE,
        BY_COMPONENT,
        BY_CATEGORY
    }

    // --- LEGACY STATE (Keep for Main Screen) ---
    private val _shoppingListViewState = MutableStateFlow(ViewState())
    val shoppingListViewState: StateFlow<ViewState> get() = _shoppingListViewState

    // --- NEW SMART STATE (For Detail Screen) ---
    data class ShoppingListUiState(
        val listName: String = "",
        val shoppingList: ShoppingList? = null,
        val categories: Map<String, List<ShoppingItemDisplay>> = emptyMap(),
        val progress: Float = 0f,
        val isLoading: Boolean = true,
        val groupingMode: GroupingMode = GroupingMode.BY_STORE,
        val hasStoreData: Boolean = false,
        val hasBreakdowns: Boolean = false,
        val hasFoodRepoLinks: Boolean = false,
        val availableStores: List<String> = emptyList(),
        val selectedStore: String? = null,
        val isRefreshingPrices: Boolean = false,
        val estimatedTotal: Double = 0.0,
        val checkedTotal: Double = 0.0,
        val currency: String = "LKR"
    )

    data class ShoppingItemDisplay(
        val item: ShoppingListItem,
        val ingredientName: String,
        val measureName: String,
        val category: String,
        val productName: String? = null,
        val store: String? = null,
        val packsToBuy: Int? = null,
        val packPrice: Double? = null,
        val currency: String = "LKR",
        val estimatedLineTotal: Double? = null,
        val isPantryCheck: Boolean = false,
        val breakdowns: List<CookBomUsage> = emptyList(),
        val availableProducts: List<IngredientProduct> = emptyList(),
        val activeSectionLabel: String? = null,
        val sectionQuantity: Double? = null,
        val sectionUnit: String? = null,
        val sectionNote: String? = null
    )

    private val _uiState = MutableStateFlow(ShoppingListUiState())
    val uiState: StateFlow<ShoppingListUiState> = _uiState

    private val _groupingMode = MutableStateFlow(GroupingMode.BY_STORE)
    private val _selectedStore = MutableStateFlow<String?>(null)
    private val _isRefreshingPrices = MutableStateFlow(false)

    fun setGroupingMode(mode: GroupingMode) {
        _groupingMode.value = mode
    }

    fun selectStore(store: String?) {
        _selectedStore.value = store
    }

    fun selectProductForItem(item: ShoppingListItem, product: IngredientProduct, recipeUnit: String) {
        viewModelScope.launch {
            val packs = computePacksToBuy(
                recipeQty = item.quantity,
                recipeUnit = recipeUnit,
                packQty = product.quantity,
                packUnit = product.item_unit
            )
            shoppingListRepository.updateItem(
                item.copy(
                    productUniqueId = product.uniqueId,
                    store = product.source?.takeIf { it.isNotBlank() } ?: item.store,
                    packPrice = product.price ?: item.packPrice,
                    packsToBuy = packs,
                    currency = product.currency.ifBlank { item.currency ?: "LKR" }
                )
            )
        }
    }

    fun refreshPricesFromFoodRepo(
        listId: Long,
        onComplete: ((Int) -> Unit)? = null
    ) {
        if (_isRefreshingPrices.value) return
        viewModelScope.launch {
            _isRefreshingPrices.value = true
            var totalSaved = 0
            try {
                totalSaved = withContext(Dispatchers.IO) {
                    val items = shoppingListRepository.getAllItems().first()
                        .filterNotNull()
                        .filter { it.shoppingListId == listId }
                    val ingredients = ingredientRepository.getAllIngredients().first().filterNotNull()
                    val foodDbIds = items.mapNotNull { item ->
                        ingredients.find { it.id == item.ingredientId }?.foodDbId?.takeIf { it.isNotBlank() }
                    }.distinct()

                    var count = 0
                    for (foodDbId in foodDbIds) {
                        count += fetchAndSaveLivePrices(
                            foodDbId = foodDbId,
                            ingredientProductRepository = ingredientVariantRepository
                        )
                    }
                    count
                }
            } finally {
                _isRefreshingPrices.value = false
                onComplete?.invoke(totalSaved)
            }
        }
    }

    fun exportCookBom(
        context: Context,
        uri: Uri,
        listId: Long,
        onExported: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val list = shoppingListRepository.getAllShoppingLists().first()
                    .filterNotNull()
                    .find { it.id == listId }
                    ?: throw IllegalStateException("Shopping list not found")
                val items = shoppingListRepository.getAllItems().first()
                    .filterNotNull()
                    .filter { it.shoppingListId == listId }
                val ingredients = ingredientRepository.getAllIngredients().first().filterNotNull()
                val measures = measureRepository.getAllMeasures().first().filterNotNull()
                val variants = ingredientVariantRepository.getAllIngredientVariants().first().filterNotNull()

                val jsonString = CookBomFileHandler.exportCookBomJson(
                    shoppingList = list,
                    items = items,
                    ingredients = ingredients,
                    measures = measures,
                    variants = variants,
                    preferredStore = _selectedStore.value
                )
                CookBomFileHandler.exportCookBomToUri(context, uri, jsonString)
                onExported()
            } catch (e: Exception) {
                Log.e("ShoppingVM", "Error exporting .cookbom", e)
                onError(e.message ?: "Failed to export .cookbom file")
            }
        }
    }

    fun importCookBom(
        context: Context,
        uri: Uri,
        onImported: (Long) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val listId = CookBomFileHandler.importCookBom(
                    context = context,
                    uri = uri,
                    shoppingListRepository = shoppingListRepository,
                    ingredientRepository = ingredientRepository,
                    ingredientVariantRepository = ingredientVariantRepository,
                    measureRepository = measureRepository
                )
                fetchData()
                onImported(listId)
                // Kick off live FoodRepo price sync in the background so all supermarkets are populated dynamically
                refreshPricesFromFoodRepo(listId)
            } catch (e: Exception) {
                Log.e("ShoppingVM", "Error importing .cookbom", e)
                onError(e.message ?: "Failed to import .cookbom file")
            }
        }
    }

    // 1. Legacy Fetch (Keep for the 'My Lists' screen)
    fun fetchData() {
        viewModelScope.launch {
            val shoppingLists = shoppingListRepository.getAllShoppingLists().first()
            val shoppingListItems = shoppingListRepository.getAllItems().first()
            val ingredients = ingredientRepository.getAllIngredients().first()
            val measures = measureRepository.getAllMeasures().first()

            _shoppingListViewState.value = ViewState(
                measures = measures,
                ingredients = ingredients,
                shoppingLists = shoppingLists,
                shoppingListItems = shoppingListItems,
            )
        }
    }

    // 2. NEW: Reactive Detail Loader with Dynamic FoodRepo Store Selection & Sub-Ingredient Breakdowns
    fun loadShoppingListDetails(listId: Long) {
        viewModelScope.launch {
            combine(
                shoppingListRepository.getAllShoppingLists(),
                shoppingListRepository.getAllItems(),
                ingredientRepository.getAllIngredients(),
                measureRepository.getAllMeasures(),
                ingredientVariantRepository.getAllIngredientVariants(),
                _groupingMode,
                _selectedStore,
                _isRefreshingPrices
            ) { values ->
                @Suppress("UNCHECKED_CAST")
                val lists = values[0] as List<ShoppingList?>
                @Suppress("UNCHECKED_CAST")
                val items = values[1] as List<ShoppingListItem?>
                @Suppress("UNCHECKED_CAST")
                val ingredients = values[2] as List<Ingredient?>
                @Suppress("UNCHECKED_CAST")
                val measures = values[3] as List<Measure?>
                @Suppress("UNCHECKED_CAST")
                val variants = values[4] as List<IngredientProduct?>
                val groupingMode = values[5] as GroupingMode
                val selectedStore = values[6] as String?
                val isRefreshingPrices = values[7] as Boolean

                val currentList = lists.find { it?.id == listId }
                val listItems = items.filterNotNull().filter { it.shoppingListId == listId }
                val nonNullVariants = variants.filterNotNull()

                // Collect all dynamically available stores from FoodRepo variants + optional item presets
                val discoveredStores = linkedSetOf<String>()

                val baseDisplayItems = listItems.map { item ->
                    val ingredient = ingredients.find { it?.id == item.ingredientId }
                    val measure = measures.find { it?.id == item.measureId }
                    val breakdowns = CookBomFileHandler.decodeBreakdowns(item.breakdownsJson)
                    val breakdownUnits = breakdowns
                        .mapNotNull { it.unit.trim().takeIf { u -> u.isNotBlank() } }
                        .distinctBy { it.lowercase() }
                    val rawMeasureLabel = measure?.abbreviation?.ifBlank { measure.name } ?: ""
                    val measureLabel = if (
                        item.measureId == 1L &&
                        rawMeasureLabel.equals("g", ignoreCase = true) &&
                        breakdownUnits.size == 1 &&
                        !breakdownUnits.first().equals("g", ignoreCase = true)
                    ) {
                        breakdownUnits.first()
                    } else {
                        rawMeasureLabel
                    }

                    // Match all FoodRepo products for this ingredient (by foodDbId OR local UUID OR productUniqueId)
                    val matchingVariants = nonNullVariants.filter { v ->
                        (!ingredient?.foodDbId.isNullOrBlank() && v.ingredientId == ingredient?.foodDbId) ||
                            v.ingredientId == item.ingredientId.toString() ||
                            (!item.productUniqueId.isNullOrBlank() && v.uniqueId == item.productUniqueId)
                    }.sortedWith(
                        compareBy<IngredientProduct> { v ->
                            val price = v.price
                            if (price == null || price <= 0.0) {
                                Double.MAX_VALUE
                            } else {
                                price * computePacksToBuy(item.quantity, measureLabel, v.quantity, v.item_unit)
                            }
                        }
                    )

                    matchingVariants.mapNotNull { it.source?.trim()?.takeIf { s -> s.isNotBlank() } }
                        .forEach { discoveredStores.add(it) }
                    item.store?.trim()?.takeIf { it.isNotBlank() }?.let { discoveredStores.add(it) }

                    // Dynamic store resolution:
                    // 1. If user picked a specific store filter, prefer the cheapest live product from that store
                    // 2. Otherwise use explicit item productUniqueId preset if set
                    // 3. Otherwise pick the cheapest available live FoodRepo product
                    val storeVariant = selectedStore?.let { targetStore ->
                        matchingVariants.filter {
                            it.source.equals(targetStore, ignoreCase = true) && (it.price ?: 0.0) > 0.0
                        }.minByOrNull { v ->
                            val packs = computePacksToBuy(item.quantity, measureLabel, v.quantity, v.item_unit)
                            (v.price ?: Double.MAX_VALUE) * packs
                        }
                    }
                    val presetVariant = item.productUniqueId?.let { uid ->
                        matchingVariants.firstOrNull { it.uniqueId == uid }
                    }
                    val bestVariant = storeVariant ?: presetVariant ?: matchingVariants.firstOrNull()

                    val usingDynamicOverride = storeVariant != null
                    val resolvedStore = when {
                        usingDynamicOverride -> storeVariant.source
                        !item.store.isNullOrBlank() -> item.store
                        else -> bestVariant?.source
                    }
                    val resolvedPackPrice = when {
                        usingDynamicOverride -> storeVariant.price
                        item.packPrice != null -> item.packPrice
                        else -> bestVariant?.price
                    }
                    val resolvedCurrency = when {
                        usingDynamicOverride && storeVariant.currency.isNotBlank() -> storeVariant.currency
                        !item.currency.isNullOrBlank() -> item.currency
                        !bestVariant?.currency.isNullOrBlank() -> bestVariant.currency
                        else -> "LKR"
                    }
                    val resolvedPacks = when {
                        usingDynamicOverride -> computePacksToBuy(
                            recipeQty = item.quantity,
                            recipeUnit = measureLabel,
                            packQty = storeVariant.quantity,
                            packUnit = storeVariant.item_unit
                        )
                        item.packsToBuy != null -> item.packsToBuy
                        bestVariant != null -> computePacksToBuy(
                            recipeQty = item.quantity,
                            recipeUnit = measureLabel,
                            packQty = bestVariant.quantity,
                            packUnit = bestVariant.item_unit
                        )
                        else -> null
                    }
                    val lineTotal = when {
                        resolvedPackPrice != null && resolvedPacks != null -> resolvedPackPrice * resolvedPacks
                        resolvedPackPrice != null -> resolvedPackPrice
                        else -> null
                    }

                    ShoppingItemDisplay(
                        item = item,
                        ingredientName = ingredient?.name ?: "Unknown Item",
                        measureName = measureLabel,
                        category = ingredient?.category?.ifBlank { "Uncategorized" } ?: "Uncategorized",
                        productName = bestVariant?.productName,
                        store = resolvedStore,
                        packsToBuy = resolvedPacks,
                        packPrice = resolvedPackPrice,
                        currency = resolvedCurrency,
                        estimatedLineTotal = lineTotal,
                        isPantryCheck = item.isPantryCheck,
                        breakdowns = breakdowns,
                        availableProducts = matchingVariants
                    )
                }

                val hasFoodRepoLinks = listItems.any { item ->
                    !ingredients.find { it?.id == item.ingredientId }?.foodDbId.isNullOrBlank()
                }
                val hasStoreData = baseDisplayItems.any {
                    !it.store.isNullOrBlank() || it.isPantryCheck || it.packPrice != null || it.availableProducts.isNotEmpty()
                }
                val hasBreakdowns = baseDisplayItems.any { it.breakdowns.isNotEmpty() }

                val effectiveMode = groupingMode

                val grouped: Map<String, List<ShoppingItemDisplay>> = when (effectiveMode) {
                    GroupingMode.BY_COMPONENT -> {
                        val sectionMap = linkedMapOf<String, MutableList<ShoppingItemDisplay>>()
                        for (display in baseDisplayItems) {
                            if (display.breakdowns.isNotEmpty()) {
                                for (usage in display.breakdowns) {
                                    sectionMap.getOrPut(usage.section) { mutableListOf() }.add(
                                        display.copy(
                                            activeSectionLabel = usage.section,
                                            sectionQuantity = usage.quantity,
                                            sectionUnit = usage.unit.ifBlank { display.measureName },
                                            sectionNote = usage.note
                                        )
                                    )
                                }
                            } else {
                                sectionMap.getOrPut("General / Unassigned") { mutableListOf() }.add(display)
                            }
                        }
                        sectionMap
                    }

                    GroupingMode.BY_STORE -> {
                        baseDisplayItems.groupBy { display ->
                            when {
                                display.item.checked -> "Completed"
                                display.isPantryCheck -> "Pantry Check"
                                !display.store.isNullOrBlank() -> display.store
                                else -> "Unassigned Store (Tap Refresh)"
                            }
                        }.toSortedMap { c1, c2 ->
                            fun rank(label: String) = when (label) {
                                "Completed" -> 3
                                "Pantry Check" -> 2
                                "Unassigned Store (Tap Refresh)" -> 1
                                else -> 0
                            }
                            val r = rank(c1).compareTo(rank(c2))
                            if (r != 0) r else c1.compareTo(c2)
                        }
                    }

                    GroupingMode.BY_CATEGORY -> {
                        baseDisplayItems.groupBy { display ->
                            if (display.item.checked) "Completed" else display.category
                        }.toSortedMap { c1, c2 ->
                            when {
                                c1 == "Completed" -> 1
                                c2 == "Completed" -> -1
                                else -> c1.compareTo(c2)
                            }
                        }
                    }
                }

                val total = baseDisplayItems.size
                val checked = baseDisplayItems.count { it.item.checked }
                val progress = if (total > 0) checked.toFloat() / total else 0f

                val activeBillItems = baseDisplayItems.filter { !it.isPantryCheck }
                val estimatedTotal = activeBillItems.sumOf { it.estimatedLineTotal ?: 0.0 }
                val checkedTotal = activeBillItems.filter { it.item.checked }.sumOf { it.estimatedLineTotal ?: 0.0 }
                val currency = baseDisplayItems.firstOrNull()?.currency ?: "LKR"

                ShoppingListUiState(
                    listName = currentList?.name ?: "",
                    shoppingList = currentList,
                    categories = grouped,
                    progress = progress,
                    isLoading = false,
                    groupingMode = effectiveMode,
                    hasStoreData = hasStoreData,
                    hasBreakdowns = hasBreakdowns,
                    hasFoodRepoLinks = hasFoodRepoLinks,
                    availableStores = discoveredStores.sorted(),
                    selectedStore = selectedStore,
                    isRefreshingPrices = isRefreshingPrices,
                    estimatedTotal = estimatedTotal,
                    checkedTotal = checkedTotal,
                    currency = currency
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    // 3. SMART ADD: Parse + Merge + Insert
    fun addSmartItem(listId: Long, rawText: String) {
        viewModelScope.launch {
            try {
                val parsed = parseItemString(rawText)
                val qty = parsed.second
                val unitName = parsed.third
                val name = parsed.first

                val allIngredients = ingredientRepository.getAllIngredients().first()
                var ingredient = allIngredients.find { it?.name.equals(name, ignoreCase = true) }

                if (ingredient == null) {
                    ingredient = Ingredient(
                        id = UUID.randomUUID(),
                        name = name,
                        category = "Uncategorized"
                    )
                    ingredientRepository.insertIngredient(ingredient)
                }

                val allMeasures = measureRepository.getAllMeasures().first()
                val measure = allMeasures.find {
                    it?.name.equals(unitName, ignoreCase = true) ||
                        it?.abbreviation.equals(unitName, ignoreCase = true)
                }
                val measureId = measure?.id ?: 1L

                val existingItems = shoppingListRepository.getAllItems().first()
                    .filter { it?.shoppingListId == listId && it?.ingredientId == ingredient.id }

                if (existingItems.isNotEmpty()) {
                    val existing = existingItems.first() ?: throw Exception("Null existing item")
                    shoppingListRepository.updateItem(existing.copy(quantity = existing.quantity + qty))
                } else {
                    shoppingListRepository.insertItem(
                        ShoppingListItem(
                            shoppingListId = listId,
                            ingredientId = ingredient.id,
                            quantity = qty.toDouble(),
                            measureId = measureId,
                            checked = false
                        )
                    )
                }
            } catch (e: Exception) {
                Log.e("ShoppingVM", "Error adding smart item", e)
            }
        }
    }

    fun removeFromShoppingList(shoppingListItem: ShoppingListItem) {
        viewModelScope.launch {
            shoppingListRepository.deleteItem(shoppingListItem)
        }
    }

    fun toggleItemCheck(item: ShoppingListItem) {
        viewModelScope.launch {
            shoppingListRepository.updateItem(item.copy(checked = !item.checked))
        }
    }

    fun updateShoppingListItem(item: ShoppingListItem) {
        viewModelScope.launch {
            shoppingListRepository.updateItem(item)
        }
    }

    fun addShoppingList(shoppingList: ShoppingList) = viewModelScope.launch { shoppingListRepository.insertList(shoppingList) }
    fun completeShoppingList(shoppingList: ShoppingList) = viewModelScope.launch { shoppingListRepository.updateList(shoppingList.copy(completed = !shoppingList.completed)) }
    fun renameShoppingList(shoppingList: ShoppingList) = viewModelScope.launch { shoppingListRepository.updateList(shoppingList) }
    fun deleteShoppingList(shoppingList: ShoppingList) = viewModelScope.launch { shoppingListRepository.deleteList(shoppingList) }

    companion object {
        fun computePacksToBuy(
            recipeQty: Double,
            recipeUnit: String,
            packQty: Double,
            packUnit: String?
        ): Int {
            if (packQty <= 0.0) return 1
            val rUnit = recipeUnit.trim().lowercase()
            val pUnit = packUnit?.trim()?.lowercase().orEmpty()
            val normalizedPackQty = when {
                (rUnit == "g" || rUnit == "gram" || rUnit == "grams") && (pUnit == "kg" || pUnit == "kilogram") -> packQty * 1000.0
                (rUnit == "kg" || rUnit == "kilogram") && (pUnit == "g" || pUnit == "gram") -> packQty / 1000.0
                (rUnit == "ml" || rUnit == "milliliter") && (pUnit == "l" || pUnit == "liter" || pUnit == "litre") -> packQty * 1000.0
                (rUnit == "l" || rUnit == "liter" || rUnit == "litre") && (pUnit == "ml" || pUnit == "milliliter") -> packQty / 1000.0
                else -> packQty
            }
            return ceil(recipeQty / normalizedPackQty).toInt().coerceAtLeast(1)
        }
    }
}
