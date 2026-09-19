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
    private val recipeImportService: RecipeImportService = RecipeImportService() // default instance
) : BaseViewModel() {
    private val _moreViewState = MutableStateFlow(ViewState())
    val moreViewState: StateFlow<ViewState> get() = _moreViewState

    fun fetchTags() {
        viewModelScope.launch {
            val tags = tagRepository.getAllTags().first()
            _moreViewState.value = _moreViewState.value.copy(tags = tags,)
        }
    }

    fun importRecipe(context: Context, it: Uri) {
        viewModelScope.launch {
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
            }
        }
    }

    fun updateIngredients(context: Context) {
        viewModelScope.launch {
            try {
                // 1️⃣ Get all ingredients from Room
                val allIngredients = ingredientRepository.getAllIngredients().first().filterNotNull()
                val ingredientsWithDbId = allIngredients.filter { !it.foodDbId.isNullOrBlank() }

                if (ingredientsWithDbId.isEmpty()) {
                    Toast.makeText(context, "No ingredients linked to database found.", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                var updatedCount = 0
                ingredientsWithDbId.forEach { ingredient ->
                    try {
                        val result = com.seyone22.cook.service.updateIngredient(
                            ingredient.foodDbId!!,
                            ingredientRepository,
                            ingredientProductRepository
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
                //_moreViewState.value = _moreViewState.value.copy(isLoading = false)
            }
        }
    }




    override fun onCleared() {
        super.onCleared()
        recipeImportService.close() // close client when ViewModel is destroyed
    }
}