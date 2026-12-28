package com.seyone22.cook.ui.screen.ingredients

import androidx.lifecycle.viewModelScope
import com.seyone22.cook.BaseViewModel
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.IngredientProductDetails
import com.seyone22.cook.data.model.ShoppingListItem
import com.seyone22.cook.data.model.toIngredientVariant
import com.seyone22.cook.data.repository.ingredient.IngredientRepository
import com.seyone22.cook.data.repository.ingredientImage.IngredientImageRepository
import com.seyone22.cook.data.repository.ingredientVariant.IngredientVariantRepository
import com.seyone22.cook.data.repository.measure.MeasureRepository
import com.seyone22.cook.data.repository.recipeIngredient.RecipeIngredientRepository
import com.seyone22.cook.data.repository.shoppingList.ShoppingListRepository
import com.seyone22.cook.service.FoodRepoRichDetail
import com.seyone22.cook.service.enrichAndFetchIngredientDetail
import com.seyone22.cook.ui.common.ViewState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

class IngredientsViewModel(
    private val ingredientRepository: IngredientRepository,
    private val ingredientVariantRepository: IngredientVariantRepository,
    private val ingredientImageRepository: IngredientImageRepository,
    private val recipeIngredientRepository: RecipeIngredientRepository,
    private val measureRepository: MeasureRepository,
    private val shoppingListRepository: ShoppingListRepository
) : BaseViewModel() {
    // Create a StateFlow to emit the combined data
    private val _ingredientsViewState = MutableStateFlow(ViewState())
    val ingredientsViewState: StateFlow<ViewState> get() = _ingredientsViewState

    private val _richDetail = MutableStateFlow<FoodRepoRichDetail?>(null)
    val richDetail: StateFlow<FoodRepoRichDetail?> get() = _richDetail

    private val _isEnriching = MutableStateFlow(false)
    val isEnriching: StateFlow<Boolean> get() = _isEnriching

    private val richCache = mutableMapOf<UUID, FoodRepoRichDetail>()
    private var lastEnrichedId: UUID? = null


    // Function to fetch both ingredients and images
    fun fetchData() {
        viewModelScope.launch {
            val ingredients = ingredientRepository.getAllIngredients().first()
            val variants = ingredientVariantRepository.getAllIngredientVariants().first()
            val images = ingredientImageRepository.getAllIngredientImages().first()
            val measures = measureRepository.getAllMeasures().first()
            val shoppingLists = shoppingListRepository.getAllShoppingLists().first()
            _ingredientsViewState.value = ViewState(
                ingredientImages = images,
                measures = measures,
                ingredients = ingredients,
                variants = variants,
                shoppingLists = shoppingLists,
            )
        }
    }

    suspend fun deleteIngredient(ingredient: Ingredient): Boolean {
        val usedCount = recipeIngredientRepository.ingredientIsUsed(ingredient.id)
        if (usedCount == 0) {
            ingredientRepository.deleteIngredient(ingredient)
            return true
        } else {
            return false
        }
    }

    fun updateStock(ingredient: Ingredient) {
        viewModelScope.launch {
            ingredientRepository.updateIngredient(ingredient)
        }
    }

    fun addVariant(ingredientId: String, variant: IngredientProductDetails) {
        viewModelScope.launch {
            ingredientVariantRepository.insertIngredientVariant(
                variant.toIngredientVariant().copy(ingredientId = ingredientId)
            )
        }
    }

    fun addToShoppingList(it: ShoppingListItem) {
        viewModelScope.launch {
            shoppingListRepository.insertItem(it)
        }
    }

    fun togglePreferredProduct(ingredient: Ingredient, productUniqueId: String) {
        if (productUniqueId.isBlank()) return
        viewModelScope.launch {
            val next = if (ingredient.preferredProductUniqueId == productUniqueId) null else productUniqueId
            ingredientRepository.updateIngredient(ingredient.copy(preferredProductUniqueId = next))
            fetchData()
        }
    }

    fun updateIngredient(foodDbId: String) {
        viewModelScope.launch {
            com.seyone22.cook.service.updateIngredient(
                foodDbId, ingredientRepository, ingredientVariantRepository
            )
            fetchData()
        }
    }

    fun loadFoodRepoDetail(ingredient: Ingredient, forceRefresh: Boolean = false) {
        if (!forceRefresh) {
            richCache[ingredient.id]?.let { cached ->
                _richDetail.value = cached
                lastEnrichedId = ingredient.id
                return
            }
            if (lastEnrichedId == ingredient.id && _isEnriching.value) return
        }
        lastEnrichedId = ingredient.id
        _richDetail.value = richCache[ingredient.id]
        viewModelScope.launch {
            _isEnriching.value = true
            try {
                val detail = enrichAndFetchIngredientDetail(
                    ingredient = ingredient,
                    ingredientRepository = ingredientRepository,
                    ingredientProductRepository = ingredientVariantRepository,
                    forceRefresh = forceRefresh
                )
                if (detail != null) {
                    richCache[ingredient.id] = detail
                    if (lastEnrichedId == ingredient.id) {
                        _richDetail.value = detail
                    }
                    fetchData()
                }
            } finally {
                _isEnriching.value = false
            }
        }
    }
}