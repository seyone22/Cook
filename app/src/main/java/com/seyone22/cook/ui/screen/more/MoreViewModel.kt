package com.seyone22.cook.ui.screen.more

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Tasks.await
import com.seyone22.cook.BaseViewModel
import com.seyone22.cook.data.repository.ingredient.IngredientRepository
import com.seyone22.cook.data.repository.ingredientVariant.IngredientVariantRepository
import com.seyone22.cook.data.repository.instruction.InstructionRepository
import com.seyone22.cook.data.repository.recipe.RecipeRepository
import com.seyone22.cook.data.repository.recipeImage.RecipeImageRepository
import com.seyone22.cook.data.repository.recipeIngredient.RecipeIngredientRepository
import com.seyone22.cook.data.repository.shoppingList.ShoppingListRepository
import com.seyone22.cook.data.repository.tag.TagRepository
import com.seyone22.cook.helper.RecipeFileHandler
import com.seyone22.cook.service.RecipeImportService
import com.seyone22.cook.service.getIngredientPrices
import com.seyone22.cook.ui.common.ViewState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import com.seyone22.cook.provider.KtorClientProvider.client
import com.seyone22.cook.service.getProducts
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

class MoreViewModel(
    private val recipeRepository: RecipeRepository,
    private val recipeImageRepository: RecipeImageRepository,
    private val instructionRepository: InstructionRepository,
    private val recipeIngredientRepository: RecipeIngredientRepository,
    private val ingredientProductRepository: IngredientVariantRepository,
    private val ingredientRepository: IngredientRepository,
    private val tagRepository: TagRepository,
    private val shoppingListRepository: ShoppingListRepository,
    private val recipeImportService: RecipeImportService = RecipeImportService() // default instance
) : BaseViewModel() {
    private val _moreViewState = MutableStateFlow(ViewState())
    val moreViewState: StateFlow<ViewState> get() = _moreViewState

    data class BackgroundTaskState(
        val isRunning: Boolean = false,
        val label: String = "",
        val progress: Float? = null
    )

    private val _taskState = MutableStateFlow(BackgroundTaskState())
    val taskState: StateFlow<BackgroundTaskState> get() = _taskState

    fun fetchTags() {
        viewModelScope.launch {
            val tags = tagRepository.getAllTags().first()
            _moreViewState.value = _moreViewState.value.copy(tags = tags,)
        }
    }

    fun importRecipe(context: Context, it: Uri) {
        if (_taskState.value.isRunning) return
        viewModelScope.launch {
            _taskState.value = BackgroundTaskState(isRunning = true, label = "Importing recipe...")
            try {
                RecipeFileHandler.importRecipe(
                    context,
                    it,
                    recipeRepository,
                    instructionRepository,
                    recipeIngredientRepository,
                    recipeImageRepository,
                    ingredientRepository
                )
                Toast.makeText(context, "Successfully imported recipe!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                //Handle the exception here
                Toast.makeText(context, "Unable to import: ${e.message}", Toast.LENGTH_SHORT).show()
                Log.e("ImportError", "Error importing recipe: ", e)
            } finally {
                _taskState.value = BackgroundTaskState()
            }
        }
    }

    fun updateIngredients(context: Context) {
        if (_taskState.value.isRunning) return
        viewModelScope.launch {
            try {
                _taskState.value = BackgroundTaskState(isRunning = true, label = "Loading ingredients...")
                // 1️⃣ Get all ingredients from Room (including unlinked ones so FoodRepo can enrich & self-heal all)
                val allIngredients = ingredientRepository.getAllIngredients().first().filterNotNull()

                if (allIngredients.isEmpty()) {
                    Toast.makeText(context, "No ingredients found.", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                var updatedCount = 0
                val total = allIngredients.size
                allIngredients.forEachIndexed { index, ingredient ->
                    _taskState.value = BackgroundTaskState(
                        isRunning = true,
                        label = "Refreshing ${index + 1}/$total: ${ingredient.name}",
                        progress = (index + 1f) / total.toFloat()
                    )
                    try {
                        val result = com.seyone22.cook.service.enrichAndFetchIngredientDetail(
                            ingredient = ingredient,
                            ingredientRepository = ingredientRepository,
                            ingredientProductRepository = ingredientProductRepository,
                            forceRefresh = true
                        )
                        if (result != null) {
                            updatedCount++
                        }
                    } catch (e: Exception) {
                        Log.e("UpdateIngredients", "Failed to update ingredient ${ingredient.name}: ${e.localizedMessage}")
                    }
                }

                if (updatedCount > 0) {
                    Toast.makeText(context, "Refreshed data for $updatedCount ingredients!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "No ingredient updates found.", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e("UpdateIngredients", "Error updating ingredients: ${e.localizedMessage}")
                Toast.makeText(context, "Failed to refresh ingredients.", Toast.LENGTH_SHORT).show()
            } finally {
                _taskState.value = BackgroundTaskState()
            }
        }
    }

    fun deduplicateIngredients(context: Context) {
        if (_taskState.value.isRunning) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _taskState.value = BackgroundTaskState(isRunning = true, label = "Scanning for duplicate ingredients...")
            try {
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
                        compareByDescending<com.seyone22.cook.data.model.Ingredient> { !it.foodDbId.isNullOrBlank() }
                            .thenByDescending { it.image.isNotBlank() }
                            .thenByDescending { it.comment.isNotBlank() }
                            .thenBy { it.name.contains("(") || it.name.contains(" or ", ignoreCase = true) }
                            .thenBy { it.name.length }
                    )
                    val survivor = sorted.first()
                    val duplicates = sorted.drop(1)

                    // Clean survivor name & merge any missing metadata from duplicates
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

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    val msg = if (mergedCount > 0) {
                        "Merged $mergedCount duplicate ingredient${if (mergedCount == 1) "" else "s"}!"
                    } else {
                        "No duplicate ingredients found."
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e("DeduplicateIngredients", "Error deduplicating ingredients", e)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    Toast.makeText(context, "Deduplication failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                _taskState.value = BackgroundTaskState()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        recipeImportService.close() // close client when ViewModel is destroyed
    }
}