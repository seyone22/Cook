package com.seyone22.cook.ui.screen.crud.recipe

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.Instruction
import com.seyone22.cook.data.model.InstructionSection
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.RecipeImage
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.data.model.RecipeTag
import com.seyone22.cook.data.model.Tag
import com.seyone22.cook.data.model.toParsedIngredient
import com.seyone22.cook.data.repository.ingredient.IngredientRepository
import com.seyone22.cook.data.repository.ingredientVariant.IngredientVariantRepository
import com.seyone22.cook.data.repository.instruction.InstructionRepository
import com.seyone22.cook.data.repository.instructionsection.InstructionSectionRepository
import com.seyone22.cook.data.repository.measure.MeasureRepository
import com.seyone22.cook.data.repository.recipe.RecipeRepository
import com.seyone22.cook.data.repository.recipeImage.RecipeImageRepository
import com.seyone22.cook.data.repository.recipeIngredient.RecipeIngredientRepository
import com.seyone22.cook.data.repository.recipeTag.RecipeTagRepository
import com.seyone22.cook.data.repository.tag.TagRepository
import com.seyone22.cook.helper.ImageStorageHelper
import com.seyone22.cook.provider.KtorClientProvider.client
import com.seyone22.cook.service.resolveAndSaveIngredient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.accept
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class RecipeOperationsViewModel(
    private val recipeRepository: RecipeRepository,
    private val recipeImageRepository: RecipeImageRepository,
    private val measureRepository: MeasureRepository,
    private val instructionRepository: InstructionRepository,
    private val instructionSectionRepository: InstructionSectionRepository,
    private val ingredientRepository: IngredientRepository,
    private val ingredientProductRepository: IngredientVariantRepository,
    private val recipeIngredientRepository: RecipeIngredientRepository,
    private val tagRepository: TagRepository,
    private val recipeTagRepository: RecipeTagRepository
) : ViewModel() {
    private val _addRecipeViewState = MutableStateFlow(AddRecipeViewState())
    val addRecipeViewState: StateFlow<AddRecipeViewState> get() = _addRecipeViewState

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _searchResults = MutableStateFlow<List<Ingredient>>(emptyList())
    val searchResults: StateFlow<List<Ingredient>> = _searchResults

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        performIngredientSearch(query)
    }

    private var searchJob: kotlinx.coroutines.Job? = null

    private fun performIngredientSearch(query: String) {
        searchJob?.cancel()
        if (query.trim().isBlank()) {
            _searchResults.value = emptyList()
            return
        }

        searchJob = viewModelScope.launch(Dispatchers.IO) {
            _isSearching.value = true
            try {
                // 1. Search local DB
                val localList = ingredientRepository.getAllIngredients().firstOrNull()?.filterNotNull() ?: emptyList()
                val localMatches = localList.filter {
                    it.name.contains(query, ignoreCase = true)
                }

                // 2. Search remote DB via API (text search)
                val remoteResponse = try {
                    val response = client.get("https://food.seyone.dev/api/ingredients") {
                        parameter("query", query)
                        parameter("limit", 20)
                        accept(io.ktor.http.ContentType.Application.Json)
                    }
                    if (response.status.value == 200) {
                        val root = Json.parseToJsonElement(response.bodyAsText()).jsonObject
                        root["results"]?.jsonArray?.map { it.jsonObject } ?: emptyList()
                    } else {
                        emptyList()
                    }
                } catch (e: Exception) {
                    Log.e("RecipeOperationsVM", "Remote search failed: ${e.localizedMessage}")
                    emptyList()
                }

                // Map remote results, ensuring we don't duplicate local matches
                val mappedRemotes = remoteResponse.mapNotNull { obj ->
                    val remoteId = obj["id"]?.jsonPrimitive?.contentOrNull ?: obj["_id"]?.jsonPrimitive?.contentOrNull
                    if (remoteId.isNullOrBlank()) return@mapNotNull null
                    
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: ""
                    val category = obj["category"]?.jsonPrimitive?.contentOrNull ?: ""
                    val imageUrl = obj["image"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull ?: ""

                    val locallyCached = localList.find { it.foodDbId == remoteId }
                    if (locallyCached != null) {
                        locallyCached
                    } else {
                        Ingredient(
                            id = UUID(0L, 0L),
                            foodDbId = remoteId,
                            name = name,
                            category = category,
                            image = imageUrl
                        )
                    }
                }

                val combined = (localMatches + mappedRemotes).distinctBy { it.foodDbId ?: it.id.toString() }
                _searchResults.value = combined
            } catch (e: Exception) {
                Log.e("RecipeOperationsVM", "Search error: ${e.localizedMessage}")
            } finally {
                _isSearching.value = false
            }
        }
    }

    suspend fun getOrInsertIngredient(ingredient: Ingredient): Ingredient {
        return withContext(Dispatchers.IO) {
            val existing = if (!ingredient.foodDbId.isNullOrBlank()) {
                ingredientRepository.getIngredientByFoodDbId(ingredient.foodDbId).firstOrNull()
            } else {
                ingredientRepository.getIngredientByName(ingredient.name).firstOrNull()
            }

            if (existing != null) {
                existing
            } else {
                val toInsert = if (ingredient.id == UUID(0L, 0L)) {
                    ingredient.copy(id = UUID.randomUUID())
                } else {
                    ingredient
                }
                ingredientRepository.insertIngredient(toInsert)
                toInsert
            }
        }
    }

    fun fetchData(id: UUID = UUID.randomUUID()) {
        viewModelScope.launch {
            val measures = measureRepository.getAllMeasures().first()
            val ingredients = ingredientRepository.getAllIngredients().first()
            val recipe = recipeRepository.getRecipeById(id).first()
            val images = recipeImageRepository.getImagesForRecipe(id).first()
            val instructions = instructionRepository.getInstructionsForRecipe(id).first()
            val recipeIngredients =
                recipeIngredientRepository.getRecipeIngredientsForRecipe(id).first()
            val tags = tagRepository.getAllTags().first()
            val recipeTags = recipeTagRepository.getRecipeTagByRecipeId(id).first()
            _addRecipeViewState.value = AddRecipeViewState(
                measures,
                ingredients,
                recipe,
                images,
                instructions,
                recipeIngredients,
                tags,
                recipeTags
            )
        }
    }

    suspend fun saveRecipe(
        recipe: Recipe,
        images: List<Uri>?,
        instructions: List<Instruction>,
        recipeIngredients: List<RecipeIngredient>,
        recipeTags: List<Tag>,
        context: Context,
        instructionSections: SnapshotStateList<InstructionSection>
    ) {
        try {
            recipeRepository.insertRecipe(recipe)

            instructions.filterNotNull().forEach {
                instructionRepository.insertInstruction(it.copy(recipeId = recipe.id))
            }

            for (section in instructionSections.filterNotNull()) {
                instructionSectionRepository.insertSection(section.copy(recipeId = recipe.id))
            }

            recipeIngredients.filterNotNull().forEach {
                val resolvedIngredient = if (it.foodDbId.isNullOrBlank() || it.foodDbId == "-1") {
                    val resolved = resolveAndSaveIngredient(
                        it.toParsedIngredient(), client, ingredientRepository, ingredientProductRepository
                    )
                    resolved.copy(recipeId = recipe.id)
                } else {
                    it.copy(recipeId = recipe.id)
                }

                recipeIngredientRepository.insertRecipeIngredient(resolvedIngredient)
            }

            // ✅ Handle tags properly
            for (tag in recipeTags) {
                val finalTag = if (tag.id == 0L || tag.id == null) {
                    // Try to find existing tag by name
                    val existingTag = tagRepository.getTagByName(tag.name).firstOrNull()
                    if (existingTag != null) {
                        existingTag
                    } else {
                        // Insert new tag
                        val newId = tagRepository.insertTag(tag)
                        tag.copy(id = newId)
                    }
                } else {
                    tag
                }

                recipeTagRepository.insertRecipeTag(
                    RecipeTag(recipeId = recipe.id, tagId = finalTag.id)
                )
            }

            val imageHelper = ImageStorageHelper(context)
            images?.forEach { imageUri ->
                val bitmap = imageHelper.loadBitmap(imageUri)
                bitmap?.let {
                    val savedPath = imageHelper.saveImageToInternalStorage(
                        it,
                        "recipe_${recipe.id}_${System.currentTimeMillis()}.jpg"
                    )
                    recipeImageRepository.insertRecipeImage(
                        RecipeImage(recipeId = recipe.id, imagePath = savedPath ?: "NULL")
                    )
                }
            }
        } catch (e: Exception) {
            Log.e("TAG", "saveRecipe error: $e")
        }
    }


    suspend fun updateRecipe(
        recipe: Recipe,
        images: List<RecipeImage?>,
        instructions: List<Instruction?>,
        recipeIngredients: List<RecipeIngredient?>,
        recipeTags: List<Tag>,
        context: Context
    ): Boolean {
        try {
            withContext(Dispatchers.IO) {
                val imageHelper = ImageStorageHelper(context)

                // Update Recipe main details
                recipeRepository.updateRecipe(recipe)

                // Fetch current data for modification
                val currentInstructions =
                    instructionRepository.getInstructionsForRecipe(recipe.id).first()
                val currentRecipeIngredients =
                    recipeIngredientRepository.getRecipeIngredientsForRecipe(recipe.id).first()
                val currentImages = recipeImageRepository.getImagesForRecipe(recipe.id).first()
                val currentTags = recipeTagRepository.getRecipeTagByRecipeId(recipe.id).first()

                // Instructions operations (Add/Update/Delete)
                val instructionsToAdd =
                    instructions.filter { it != null && currentInstructions.filterNotNull().none { i -> i.id == it.id } }
                val instructionsToUpdate =
                    instructions.filter { it != null && currentInstructions.filterNotNull().any { i -> i.id == it.id } }
                val instructionsToDelete =
                    currentInstructions.filterNotNull().filter { current -> instructions.none { it != null && it.id == current.id } }

                instructionsToAdd.forEach { instruction ->
                    instructionRepository.insertInstruction(instruction!!)
                }
                instructionsToUpdate.forEach { instruction ->
                    instructionRepository.updateInstruction(instruction!!)
                }
                instructionsToDelete.forEach { instruction ->
                    instructionRepository.deleteInstruction(instruction)
                }

                // Recipe Ingredients operations (Add/Update/Delete)
                val recipeIngredientsToAdd =
                    recipeIngredients.filter { it != null && currentRecipeIngredients.filterNotNull().none { i -> i.id == it.id } }
                val recipeIngredientsToUpdate =
                    recipeIngredients.filter { it != null && currentRecipeIngredients.filterNotNull().any { i -> i.id == it.id } }
                val recipeIngredientsToDelete =
                    currentRecipeIngredients.filterNotNull().filter { current -> recipeIngredients.none { it != null && it.id == current.id } }

                 recipeIngredientsToAdd.forEach { recipeIngredient ->
                     val resolved = if (recipeIngredient!!.foodDbId.isNullOrBlank() || recipeIngredient.foodDbId == "-1") {
                         resolveAndSaveIngredient(
                             recipeIngredient.toParsedIngredient(), client, ingredientRepository, ingredientProductRepository
                         ).copy(recipeId = recipe.id)
                     } else {
                         recipeIngredient.copy(recipeId = recipe.id)
                     }
                     recipeIngredientRepository.insertRecipeIngredient(resolved)
                 }
                 recipeIngredientsToUpdate.forEach { recipeIngredient ->
                     val resolved = if (recipeIngredient!!.foodDbId.isNullOrBlank() || recipeIngredient.foodDbId == "-1") {
                         resolveAndSaveIngredient(
                             recipeIngredient.toParsedIngredient(), client, ingredientRepository, ingredientProductRepository
                         ).copy(recipeId = recipe.id, id = recipeIngredient.id)
                     } else {
                         recipeIngredient
                     }
                     recipeIngredientRepository.updateRecipeIngredient(resolved)
                 }
                 recipeIngredientsToDelete.forEach { recipeIngredient ->
                     recipeIngredientRepository.deleteRecipeIngredient(recipeIngredient)
                 }

                // Images operations (Add/Delete) - Match by imagePath to avoid ID mismatch bugs
                val imagesToDelete = currentImages.filterNotNull().filter { current ->
                    images.none { newImg -> newImg?.imagePath == current.imagePath }
                }
                val imagesToAdd = images.filter { newImg ->
                    newImg != null && currentImages.filterNotNull().none { current -> current.imagePath == newImg.imagePath }
                }

                imagesToDelete.forEach { image ->
                    recipeImageRepository.deleteRecipeImage(image)
                    imageHelper.deleteImageFromInternalStorage(Uri.parse(image.imagePath))
                }

                imagesToAdd.forEach { image ->
                    image?.let { newImg ->
                        val imageBitmap = imageHelper.loadBitmap(Uri.parse(newImg.imagePath))
                        if (imageBitmap != null) {
                            val savedPath = imageHelper.saveImageToInternalStorage(
                                imageBitmap,
                                "recipe_${recipe.id}_${System.currentTimeMillis()}.jpg"
                            )
                            savedPath?.let { path ->
                                recipeImageRepository.insertRecipeImage(
                                    RecipeImage(recipeId = recipe.id, imagePath = path)
                                )
                                Log.d("RecipeOperationsVM", "Successfully saved new image: $path")
                            }
                        } else {
                            Log.e("RecipeOperationsVM", "Failed to load image bitmap from uri: ${newImg.imagePath}")
                        }
                    }
                }

                // Resolve any newly created/modified tags first
                val finalRecipeTags = recipeTags.map { tag ->
                    if (tag.id == 0L || tag.id == null) {
                        val existingTag = tagRepository.getTagByName(tag.name).firstOrNull()
                        if (existingTag != null) {
                            existingTag
                        } else {
                            val newId = tagRepository.insertTag(tag)
                            tag.copy(id = newId)
                        }
                    } else {
                        tag
                    }
                }

                // Tag operations (Add/Delete) using final resolved tag IDs
                val tagsToAdd = finalRecipeTags.map { RecipeTag(recipeId = recipe.id, tagId = it.id) }
                    .filter { newTag -> currentTags.filterNotNull().none { current -> current.recipeId == newTag.recipeId && current.tagId == newTag.tagId } }
                val tagsToDelete =
                    currentTags.filterNotNull().filter { current -> finalRecipeTags.none { newTag -> newTag.id == current.tagId && recipe.id == current.recipeId } }

                tagsToAdd.forEach { tag ->
                    recipeTagRepository.insertRecipeTag(tag)
                }
                tagsToDelete.forEach { tag ->
                    recipeTagRepository.deleteRecipeTag(tag)
                }
            }
            return true
        } catch (e: Exception) {
            Log.e("RecipeOperationsVM", "updateRecipe failed", e)
            throw e
        }
    }


}

// Define a data class to hold the list of measures
data class AddRecipeViewState(
    val measures: List<Measure?> = emptyList(),
    val ingredients: List<Ingredient?> = emptyList(),
    val recipe: Recipe? = null,
    val images: List<RecipeImage?> = emptyList(),
    val instructions: List<Instruction?> = emptyList(),
    val recipeIngredients: List<RecipeIngredient?> = emptyList(),
    val tags: List<Tag?> = emptyList(),
    val recipeTags: List<RecipeTag?> = emptyList()
)