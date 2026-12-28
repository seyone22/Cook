package com.seyone22.cook.service

import com.seyone22.cook.data.AppContainer
import com.seyone22.cook.data.model.ChatMessage
import com.seyone22.cook.data.model.ChatThread
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.IngredientProduct
import com.seyone22.cook.data.model.Instruction
import com.seyone22.cook.data.model.InstructionSection
import com.seyone22.cook.data.model.KitchenMemory
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.ShoppingListItem
import com.seyone22.cook.data.repository.chat.ChatRepository
import com.seyone22.cook.data.repository.ingredient.IngredientRepository
import com.seyone22.cook.data.repository.ingredientImage.IngredientImageRepository
import com.seyone22.cook.data.repository.ingredientVariant.IngredientVariantRepository
import com.seyone22.cook.data.repository.instruction.InstructionRepository
import com.seyone22.cook.data.repository.instructionsection.InstructionSectionRepository
import com.seyone22.cook.data.repository.mealEntry.MealEntryRepository
import com.seyone22.cook.data.repository.measure.MeasureRepository
import com.seyone22.cook.data.repository.measureConversion.MeasureConversionRepository
import com.seyone22.cook.data.repository.recipe.RecipeRepository
import com.seyone22.cook.data.repository.recipeImage.RecipeImageRepository
import com.seyone22.cook.data.repository.recipeIngredient.RecipeIngredientRepository
import com.seyone22.cook.data.repository.recipeTag.RecipeTagRepository
import com.seyone22.cook.data.repository.shoppingList.ShoppingListRepository
import com.seyone22.cook.data.repository.tag.TagRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.UUID

class CookChatEndToEndTest {

    @Test
    fun endToEnd_auditFixDedupeAndReadRecipe_updatesLibraryAndPricing() = runBlocking {
        val container = InMemoryAppContainer()

        // Seed library with:
        // 1) A messy unmapped ingredient ("crisp red apples")
        // 2) Duplicate flour entries ("All-purpose flour" linked + priced, "all-purpose flour" unlinked)
        // 3) "Eggs" linked & priced as a 10-pack ("10s", qty=1, unit="pack", price=550)
        val messyAppleId = UUID.randomUUID()
        val goodFlourId = UUID.randomUUID()
        val dupFlourId = UUID.randomUUID()
        val eggId = UUID.randomUUID()
        val recipeId = UUID.randomUUID()

        container.ingredientRepository.insertIngredient(Ingredient(id = messyAppleId, name = "crisp red apples"))
        container.ingredientRepository.insertIngredient(Ingredient(id = goodFlourId, name = "All-purpose flour", foodDbId = "food-flour"))
        container.ingredientRepository.insertIngredient(Ingredient(id = dupFlourId, name = "all-purpose flour"))
        container.ingredientRepository.insertIngredient(Ingredient(id = eggId, name = "Eggs", foodDbId = "food-egg"))

        container.ingredientVariantRepository.insertIngredientVariant(
            IngredientProduct(
                ingredientId = "food-flour",
                productName = "Prima Flour 1kg",
                source = "Keells",
                item_unit = "g",
                price = 350.0,
                currency = "LKR",
                quantity = 1000.0,
                last_fetched = "",
                image = "",
                uniqueId = "var-flour"
            )
        )
        container.ingredientVariantRepository.insertIngredientVariant(
            IngredientProduct(
                ingredientId = "food-egg",
                productName = "Happy Hen Eggs 10s",
                source = "Cargills",
                item_unit = "pack",
                price = 550.0,
                currency = "LKR",
                quantity = 1.0,
                last_fetched = "",
                image = "",
                uniqueId = "var-egg"
            )
        )
        container.ingredientVariantRepository.insertIngredientVariant(
            IngredientProduct(
                ingredientId = "food-fuji",
                productName = "Fuji Apples 1kg",
                source = "Arpico",
                item_unit = "g",
                price = 1800.0,
                currency = "LKR",
                quantity = 1000.0,
                last_fetched = "",
                image = "",
                uniqueId = "var-fuji"
            )
        )

        container.recipeRepository.insertRecipe(
            Recipe(id = recipeId, name = "Test Apple Galette", description = null, prepTime = 20, cookTime = 35, servingSize = 6, reference = null)
        )
        container.recipeIngredientRepository.insertRecipeIngredient(
            RecipeIngredient(recipeId = recipeId, ingredientId = messyAppleId, foodDbId = null, name = "crisp red apples", quantity = 500.0, unit = "g", notes = null)
        )
        container.recipeIngredientRepository.insertRecipeIngredient(
            RecipeIngredient(recipeId = recipeId, ingredientId = dupFlourId, foodDbId = null, name = "all-purpose flour", quantity = 200.0, unit = "g", notes = null)
        )
        container.recipeIngredientRepository.insertRecipeIngredient(
            RecipeIngredient(recipeId = recipeId, ingredientId = eggId, foodDbId = "food-egg", name = "Eggs", quantity = 2.0, unit = "large", notes = null)
        )
        container.instructionSectionRepository.insertSection(
            InstructionSection(id = 1, recipeId = recipeId, sectionNumber = 1, name = "Instructions")
        )
        container.instructionRepository.insertInstruction(
            Instruction(recipeId = recipeId, sectionId = 1, stepNumber = 1, description = "Bake at 190C for 35 minutes.")
        )

        // Step 1: Audit issues
        val auditResponses = CookChatActionExecutor.executeClientStepsAsFunctionResponses(
            container = container,
            steps = listOf(CookChatClientStep(stepType = "AUDIT_INGREDIENT_MAPPINGS", toolName = "audit_ingredient_mappings", filter = "issues"))
        )
        val auditReport = auditResponses.single()["functionResponse"]!!.jsonObject["response"]!!.jsonObject["report"]!!.jsonPrimitive.content
        assertTrue(auditReport.contains("crisp red apples"))
        assertTrue(auditReport.contains("UNMAPPED"))

        // Step 2: Fix messy ingredient mapping (rename + link foodDbId)
        val fixResponses = CookChatActionExecutor.executeClientStepsAsFunctionResponses(
            container = container,
            steps = listOf(
                CookChatClientStep(
                    stepType = "FIX_INGREDIENT_MAPPING",
                    toolName = "fix_ingredient_mapping",
                    fixes = listOf(
                        CookChatIngredientFix(
                            currentName = "crisp red apples",
                            newName = "Fuji apple",
                            newFoodDbId = "food-fuji",
                            refreshPrices = false
                        )
                    )
                )
            )
        )
        val fixReport = fixResponses.single()["functionResponse"]!!.jsonObject["response"]!!.jsonObject["report"]!!.jsonPrimitive.content
        assertTrue(fixReport.contains("Fuji apple"))
        assertTrue(fixReport.contains("food-fuji"))
        assertTrue(fixReport.contains("LKR 1800.00"))

        // Step 3: Deduplicate ("All-purpose flour" + "all-purpose flour")
        val dedupeResponses = CookChatActionExecutor.executeClientStepsAsFunctionResponses(
            container = container,
            steps = listOf(CookChatClientStep(stepType = "DEDUPE_INGREDIENTS", toolName = "deduplicate_ingredients"))
        )
        val dedupeReport = dedupeResponses.single()["functionResponse"]!!.jsonObject["response"]!!.jsonObject["report"]!!.jsonPrimitive.content
        assertTrue(dedupeReport.contains("Merged 1 duplicate"))

        // Step 4: Read recipe back and verify clean names + all 3 LKR prices
        val readResponses = CookChatActionExecutor.executeClientStepsAsFunctionResponses(
            container = container,
            steps = listOf(CookChatClientStep(stepType = "READ_RECIPE", toolName = "read_saved_recipe", recipeId = recipeId.toString()))
        )
        val readReport = readResponses.single()["functionResponse"]!!.jsonObject["response"]!!.jsonObject["report"]!!.jsonPrimitive.content
        assertTrue(readReport.contains("Fuji apple: 500.0 g | foodDbId=food-fuji | cost=LKR 900.00"))
        assertTrue(readReport.contains("all-purpose flour: 200.0 g | foodDbId=food-flour | cost=LKR 70.00"))
        assertTrue(readReport.contains("Eggs: 2.0 large | foodDbId=food-egg | cost=LKR 110.00"))
        assertEquals(3, container.ingredientRepository.getAllIngredients().first().filterNotNull().size)
    }

    private class InMemoryAppContainer : AppContainer {
        private inline fun <reified T> stub(): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ ->
                error("Unused in test")
            } as T

        override val geminiService: GeminiService = GeminiService()
        override val ingredientRepository = InMemoryIngredientRepo()
        override val ingredientVariantRepository = InMemoryVariantRepo()
        override val ingredientImageRepository: IngredientImageRepository = stub()
        override val recipeImageRepository: RecipeImageRepository = stub()
        override val measureRepository = InMemoryMeasureRepo()
        override val measureConversionRepository: MeasureConversionRepository = stub()
        override val recipeRepository = InMemoryRecipeRepo()
        override val instructionRepository = InMemoryInstructionRepo()
        override val instructionSectionRepository = InMemoryInstructionSectionRepo()
        override val recipeIngredientRepository = InMemoryRecipeIngredientRepo()
        override val shoppingListRepository = InMemoryShoppingListRepo()
        override val tagRepository: TagRepository = stub()
        override val recipeTagRepository: RecipeTagRepository = stub()
        override val mealEntryRepository: MealEntryRepository = stub()
        override val chatRepository: ChatRepository = stub()
    }

    private class InMemoryIngredientRepo : IngredientRepository {
        private val items = MutableStateFlow<List<Ingredient>>(emptyList())
        override suspend fun insertIngredient(ingredient: Ingredient) { items.value = items.value + ingredient }
        override suspend fun deleteIngredient(ingredient: Ingredient) { items.value = items.value.filterNot { it.id == ingredient.id } }
        override suspend fun updateIngredient(ingredient: Ingredient) { items.value = items.value.map { if (it.id == ingredient.id) ingredient else it } }
        override suspend fun getIngredientById(id: UUID): Flow<Ingredient?> = items.map { list -> list.find { it.id == id } }
        override suspend fun getIngredientByName(name: String): Flow<Ingredient?> = items.map { list -> list.find { it.name.equals(name, true) } }
        override suspend fun getAllIngredients(): Flow<List<Ingredient?>> = items
        override suspend fun getIngredientByFoodDbId(foodDbId: String): Flow<Ingredient?> = items.map { list -> list.find { it.foodDbId == foodDbId } }
    }

    private class InMemoryVariantRepo : IngredientVariantRepository {
        private val items = MutableStateFlow<List<IngredientProduct>>(emptyList())
        private var nextId = 1L
        override suspend fun insertIngredientVariant(ingredientProduct: IngredientProduct) { items.value = items.value + ingredientProduct.copy(id = nextId++) }
        override suspend fun deleteIngredientVariant(ingredientProduct: IngredientProduct) { items.value = items.value.filterNot { it.id == ingredientProduct.id } }
        override suspend fun updateIngredientVariant(ingredientProduct: IngredientProduct) { items.value = items.value.map { if (it.id == ingredientProduct.id) ingredientProduct else it } }
        override suspend fun getVariantById(id: Int): Flow<IngredientProduct?> = items.map { list -> list.find { it.id == id.toLong() } }
        override suspend fun getVariantsForIngredient(ingredientId: UUID): Flow<List<IngredientProduct?>> = items.map { list -> list.filter { it.ingredientId == ingredientId.toString() } }
        override suspend fun getAllIngredientVariants(): Flow<List<IngredientProduct?>> = items
        override suspend fun getCheapestPriceForIngredient(ingredientId: String): Flow<IngredientProduct?> =
            items.map { list -> list.filter { it.ingredientId == ingredientId && (it.price ?: 0.0) > 0.0 }.minByOrNull { it.price ?: Double.MAX_VALUE } }
        override suspend fun getIngredientProductByUniqueId(uniqueId: String): Flow<IngredientProduct?> =
            items.map { list -> list.find { it.uniqueId == uniqueId } }
        override suspend fun deleteVariantsForIngredient(ingredientId: String) {
            items.value = items.value.filterNot { it.ingredientId == ingredientId }
        }
    }

    private class InMemoryRecipeRepo : RecipeRepository {
        private val items = MutableStateFlow<List<Recipe>>(emptyList())
        override suspend fun insertRecipe(recipe: Recipe) { items.value = items.value + recipe }
        override suspend fun deleteRecipe(recipe: Recipe) { items.value = items.value.filterNot { it.id == recipe.id } }
        override suspend fun updateRecipe(recipe: Recipe) { items.value = items.value.map { if (it.id == recipe.id) recipe else it } }
        override fun getRecipeById(id: UUID): Flow<Recipe?> = items.map { list -> list.find { it.id == id } }
        override fun getAllRecipes(): Flow<List<Recipe?>> = items
        override fun incrementTimesMade(recipeId: UUID) {}
    }

    private class InMemoryRecipeIngredientRepo : RecipeIngredientRepository {
        private val items = MutableStateFlow<List<RecipeIngredient>>(emptyList())
        private var nextId = 1L
        override suspend fun insertRecipeIngredient(recipeIngredient: RecipeIngredient) { items.value = items.value + recipeIngredient.copy(id = nextId++) }
        override suspend fun deleteRecipeIngredient(recipeIngredient: RecipeIngredient) { items.value = items.value.filterNot { it.id == recipeIngredient.id } }
        override suspend fun deleteIngredientsForRecipe(recipeId: UUID) { items.value = items.value.filterNot { it.recipeId == recipeId } }
        override suspend fun updateRecipeIngredient(recipeIngredient: RecipeIngredient) { items.value = items.value.map { if (it.id == recipeIngredient.id) recipeIngredient else it } }
        override fun getRecipeIngredientById(id: Int): Flow<RecipeIngredient?> = items.map { list -> list.find { it.id == id.toLong() } }
        override fun getRecipeIngredientsForRecipe(recipeId: UUID): Flow<List<RecipeIngredient?>> = items.map { list -> list.filter { it.recipeId == recipeId } }
        override fun getAllRecipeIngredients(): Flow<List<RecipeIngredient?>> = items
        override fun ingredientIsUsed(ingredientId: UUID): Int = items.value.count { it.ingredientId == ingredientId }
    }

    private class InMemoryInstructionRepo : InstructionRepository {
        private val items = MutableStateFlow<List<Instruction>>(emptyList())
        override suspend fun insertInstruction(instruction: Instruction) { items.value = items.value + instruction }
        override suspend fun deleteInstruction(instruction: Instruction) { items.value = items.value.filterNot { it == instruction } }
        override suspend fun deleteInstructionsForRecipe(id: UUID) { items.value = items.value.filterNot { it.recipeId == id } }
        override suspend fun updateInstruction(instruction: Instruction) {}
        override fun getInstructionById(id: Int): Flow<Instruction?> = MutableStateFlow(null)
        override fun getInstructionsForRecipe(recipeId: UUID): Flow<List<Instruction?>> = items.map { list -> list.filter { it.recipeId == recipeId } }
        override fun getAllInstructions(): Flow<List<Instruction?>> = items
    }

    private class InMemoryInstructionSectionRepo : InstructionSectionRepository {
        private val items = MutableStateFlow<List<InstructionSection>>(emptyList())
        override suspend fun insertSection(section: InstructionSection) { items.value = items.value + section }
        override suspend fun deleteSection(section: InstructionSection) { items.value = items.value.filterNot { it.id == section.id } }
        override suspend fun deleteSectionsForRecipe(id: UUID) { items.value = items.value.filterNot { it.recipeId == id } }
        override suspend fun updateSection(section: InstructionSection) {}
        override suspend fun getSectionById(id: Int): Flow<InstructionSection?> = items.map { list -> list.find { it.id == id.toLong() } }
        override suspend fun getSectionsForRecipe(recipeId: UUID): Flow<List<InstructionSection?>> = items.map { list -> list.filter { it.recipeId == recipeId } }
        override suspend fun getAllSections(): Flow<List<InstructionSection?>> = items
    }

    private class InMemoryShoppingListRepo : ShoppingListRepository {
        override suspend fun insertList(list: ShoppingList): Long = 1L
        override suspend fun updateList(list: ShoppingList) {}
        override suspend fun deleteList(list: ShoppingList) {}
        override fun getAllShoppingLists(): Flow<List<ShoppingList>> = MutableStateFlow(emptyList())
        override fun getShoppingListById(id: Long): Flow<ShoppingList?> = MutableStateFlow(null)
        override suspend fun insertItem(item: ShoppingListItem) {}
        override suspend fun updateItem(item: ShoppingListItem) {}
        override suspend fun deleteItem(item: ShoppingListItem) {}
        override fun getItemsForList(listId: Long): Flow<List<ShoppingListItem?>> = MutableStateFlow(emptyList())
        override fun getAllItems(): Flow<List<ShoppingListItem?>> = MutableStateFlow(emptyList())
    }

    private class InMemoryMeasureRepo : MeasureRepository {
        override suspend fun insertMeasure(measure: Measure): Long = 1L
        override suspend fun deleteMeasure(measure: Measure) {}
        override suspend fun updateMeasure(measure: Measure) {}
        override fun getMeasureById(id: Int): Flow<Measure?> = MutableStateFlow(null)
        override fun getMeasureByName(name: String): Flow<Measure?> = MutableStateFlow(null)
        override fun getAllMeasures(): Flow<List<Measure?>> = MutableStateFlow(emptyList())
    }
}
