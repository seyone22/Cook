package com.seyone22.cook.helper

import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.IngredientProduct
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.ShoppingListItem
import com.seyone22.cook.data.repository.ingredient.IngredientRepository
import com.seyone22.cook.data.repository.ingredientVariant.IngredientVariantRepository
import com.seyone22.cook.data.repository.measure.MeasureRepository
import com.seyone22.cook.data.repository.shoppingList.ShoppingListRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class CookBomFileHandlerTest {

    @Test
    fun importRealCookBomFile_createsLinkedFoodRepoShoppingListAndTotals() = runBlocking {
        val bomFile = File("c:\\Users\\SGSey\\the-pie-guy\\shopping-lists\\26DEC-4xAPPLE-1xSTRAW.cookbom")
        assertTrue("Expected real .cookbom file to exist at ${bomFile.absolutePath}", bomFile.exists())

        val shoppingRepo = FakeShoppingListRepository()
        val ingredientRepo = FakeIngredientRepository()
        val variantRepo = FakeIngredientVariantRepository()
        val measureRepo = FakeMeasureRepository()

        val listId = CookBomFileHandler.importCookBomJson(
            rawJson = bomFile.readText(),
            shoppingListRepository = shoppingRepo,
            ingredientRepository = ingredientRepo,
            ingredientVariantRepository = variantRepo,
            measureRepository = measureRepo
        )

        assertEquals(1L, listId)
        assertEquals(1, shoppingRepo.lists.value.size)
        assertEquals("4x 9\" Apple Frangipane + 1x 11\" Strawberry Tart", shoppingRepo.lists.value.first().name)

        val importedItems = shoppingRepo.items.value
        assertEquals(17, importedItems.size)

        val nonPantry = importedItems.filter { !it.isPantryCheck }
        val pantry = importedItems.filter { it.isPantryCheck }
        assertEquals(11, nonPantry.size)
        assertEquals(6, pantry.size)

        // Every imported item must link to a canonical FoodRepo ingredient + retail IngredientProduct
        assertTrue(ingredientRepo.ingredients.value.all { !it.foodDbId.isNullOrBlank() })
        assertEquals(17, variantRepo.variants.value.size)

        // Verify store grouping and estimated till total (non-pantry items)
        val stores = nonPantry.mapNotNull { it.store }.toSet()
        assertEquals(setOf("Arpico", "Keells", "Cargills / SPAR", "Cargills"), stores)

        val estimatedTillTotal = nonPantry.sumOf { (it.packPrice ?: 0.0) * (it.packsToBuy ?: 1) }
        assertEquals(18683.0, estimatedTillTotal, 0.01)

        // Verify butter specifically: 4 blocks x 1200 = 4800 at Keells
        val butter = nonPantry.first { it.store == "Keells" && it.packsToBuy == 4 }
        assertEquals(1200.0, butter.packPrice ?: 0.0, 0.01)
        assertEquals(770.0, butter.quantity, 0.01)
    }

    @Test
    fun importCookBomV2_preservesSubIngredientBreakdownsWithoutHardcodedStores() = runBlocking {
        val bomFile = File("c:\\Users\\SGSey\\the-pie-guy\\shopping-lists\\APPLE-FRANGIPANE-TART.cookbom")
        assertTrue("Expected v2 .cookbom file to exist at ${bomFile.absolutePath}", bomFile.exists())

        val shoppingRepo = FakeShoppingListRepository()
        val ingredientRepo = FakeIngredientRepository()
        val variantRepo = FakeIngredientVariantRepository()
        val measureRepo = FakeMeasureRepository()

        val listId = CookBomFileHandler.importCookBomJson(
            rawJson = bomFile.readText(),
            shoppingListRepository = shoppingRepo,
            ingredientRepository = ingredientRepo,
            ingredientVariantRepository = variantRepo,
            measureRepository = measureRepo
        )

        assertEquals(1L, listId)
        val items = shoppingRepo.items.value
        assertEquals(13, items.size)

        // No hardcoded stores or prices in v2 (app fetches dynamically from FoodRepo)
        assertTrue(items.all { it.store == null && it.packPrice == null })

        // Verify butter total (170g) and sub-ingredient breakdown (85g Base + 85g Frangipane)
        val butterIng = ingredientRepo.ingredients.value.first { it.name == "Unsalted Butter" }
        val butterItem = items.first { it.ingredientId == butterIng.id }
        assertEquals(170.0, butterItem.quantity, 0.01)
        val butterBreakdowns = CookBomFileHandler.decodeBreakdowns(butterItem.breakdownsJson)
        assertEquals(2, butterBreakdowns.size)
        assertEquals(85.0, butterBreakdowns.first { it.section.contains("Frangipane") }.quantity, 0.01)
        assertEquals(85.0, butterBreakdowns.first { it.section.contains("Base") }.quantity, 0.01)

        // Verify sugar total (130g) across 3 components
        val sugarIng = ingredientRepo.ingredients.value.first { it.name == "Granulated Sugar" }
        val sugarItem = items.first { it.ingredientId == sugarIng.id }
        assertEquals(130.0, sugarItem.quantity, 0.01)
        assertEquals(3, CookBomFileHandler.decodeBreakdowns(sugarItem.breakdownsJson).size)
    }

    @Test
    fun buildCookBomFromRecipe_scalesAndMergesSectionsIntoBreakdowns() = runBlocking {
        val recipeId = UUID.randomUUID()
        val butterId = UUID.randomUUID()
        val recipe = Recipe(
            id = recipeId,
            name = "Apple Frangipane Tart",
            description = "",
            prepTime = 30,
            cookTime = 45,
            servingSize = 8,
            reference = null
        )
        val baseIngredients = listOf(
            Ingredient(id = butterId, name = "Unsalted Butter", foodDbId = "62570b54-16b6-99bc-e0f7-33d7c52fe759", category = "Dairy")
        )
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = recipeId, ingredientId = butterId, foodDbId = "62570b54-16b6-99bc-e0f7-33d7c52fe759", name = "Unsalted Butter", quantity = 85.0, unit = "g", notes = "cold", section = "Crust"),
            RecipeIngredient(recipeId = recipeId, ingredientId = butterId, foodDbId = "62570b54-16b6-99bc-e0f7-33d7c52fe759", name = "Unsalted Butter", quantity = 85.0, unit = "g", notes = "softened", section = "Frangipane")
        )

        val rawJson = CookBomFileHandler.buildCookBomFromRecipeJson(
            recipe = recipe,
            recipeIngredients = recipeIngredients,
            baseIngredients = baseIngredients,
            scaleFactor = 2.0
        )

        val shoppingRepo = FakeShoppingListRepository()
        val ingredientRepo = FakeIngredientRepository()
        val variantRepo = FakeIngredientVariantRepository()
        val measureRepo = FakeMeasureRepository()

        CookBomFileHandler.importCookBomJson(
            rawJson = rawJson,
            shoppingListRepository = shoppingRepo,
            ingredientRepository = ingredientRepo,
            ingredientVariantRepository = variantRepo,
            measureRepository = measureRepo
        )

        assertEquals("Apple Frangipane Tart (2x)", shoppingRepo.lists.value.first().name)
        assertEquals(1, shoppingRepo.items.value.size)
        val butterItem = shoppingRepo.items.value.first()
        assertEquals(340.0, butterItem.quantity, 0.01)
        val breakdowns = CookBomFileHandler.decodeBreakdowns(butterItem.breakdownsJson)
        assertEquals(2, breakdowns.size)
        assertEquals(170.0, breakdowns.first { it.section == "Crust" }.quantity, 0.01)
        assertEquals(170.0, breakdowns.first { it.section == "Frangipane" }.quantity, 0.01)
    }

    private class FakeShoppingListRepository : ShoppingListRepository {
        val lists = MutableStateFlow<List<ShoppingList>>(emptyList())
        val items = MutableStateFlow<List<ShoppingListItem>>(emptyList())
        private var nextListId = 1L
        private var nextItemId = 1L

        override suspend fun insertList(shoppingList: ShoppingList): Long {
            val id = nextListId++
            lists.value = lists.value + shoppingList.copy(id = id)
            return id
        }

        override suspend fun insertItem(shoppingListItem: ShoppingListItem) {
            items.value = items.value + shoppingListItem.copy(id = nextItemId++)
        }

        override suspend fun updateList(shoppingList: ShoppingList) {
            lists.value = lists.value.map { if (it.id == shoppingList.id) shoppingList else it }
        }

        override suspend fun updateItem(shoppingListItem: ShoppingListItem) {
            items.value = items.value.map { if (it.id == shoppingListItem.id) shoppingListItem else it }
        }

        override suspend fun deleteList(shoppingList: ShoppingList) {
            lists.value = lists.value.filterNot { it.id == shoppingList.id }
        }

        override suspend fun deleteItem(shoppingListItem: ShoppingListItem) {
            items.value = items.value.filterNot { it.id == shoppingListItem.id }
        }

        override fun getShoppingListById(id: Long): Flow<ShoppingList?> =
            lists.map { list -> list.find { it.id == id } }

        override fun getItemsForList(listId: Long): Flow<List<ShoppingListItem?>> =
            items.map { list -> list.filter { it.shoppingListId == listId } }

        override fun getAllItems(): Flow<List<ShoppingListItem?>> = items
        override fun getAllShoppingLists(): Flow<List<ShoppingList?>> = lists
    }

    private class FakeIngredientRepository : IngredientRepository {
        val ingredients = MutableStateFlow<List<Ingredient>>(emptyList())
        override suspend fun insertIngredient(ingredient: Ingredient) {
            ingredients.value = ingredients.value + ingredient
        }
        override suspend fun deleteIngredient(ingredient: Ingredient) {
            ingredients.value = ingredients.value.filterNot { it.id == ingredient.id }
        }
        override suspend fun updateIngredient(ingredient: Ingredient) {
            ingredients.value = ingredients.value.map { if (it.id == ingredient.id) ingredient else it }
        }
        override suspend fun getIngredientById(ingredientId: UUID): Flow<Ingredient?> =
            ingredients.map { list -> list.find { it.id == ingredientId } }
        override suspend fun getAllIngredients(): Flow<List<Ingredient?>> = ingredients
        override suspend fun getIngredientByName(nameEn: String): Flow<Ingredient?> =
            ingredients.map { list -> list.find { it.name.equals(nameEn, ignoreCase = true) } }
        override suspend fun getIngredientByFoodDbId(foodDbId: String): Flow<Ingredient?> =
            ingredients.map { list -> list.find { it.foodDbId == foodDbId } }
    }

    private class FakeIngredientVariantRepository : IngredientVariantRepository {
        val variants = MutableStateFlow<List<IngredientProduct>>(emptyList())
        private var nextId = 1L
        override suspend fun insertIngredientVariant(ingredientProduct: IngredientProduct) {
            variants.value = variants.value + ingredientProduct.copy(id = nextId++)
        }
        override suspend fun deleteIngredientVariant(ingredientProduct: IngredientProduct) {
            variants.value = variants.value.filterNot { it.id == ingredientProduct.id }
        }
        override suspend fun deleteVariantsForIngredient(ingredientId: String) {
            variants.value = variants.value.filterNot { it.ingredientId == ingredientId }
        }
        override suspend fun updateIngredientVariant(ingredientProduct: IngredientProduct) {
            variants.value = variants.value.map { if (it.id == ingredientProduct.id) ingredientProduct else it }
        }
        override suspend fun getVariantById(id: Int): Flow<IngredientProduct?> =
            variants.map { list -> list.find { it.id == id.toLong() } }
        override suspend fun getVariantsForIngredient(ingredientId: UUID): Flow<List<IngredientProduct?>> =
            variants.map { list -> list.filter { it.ingredientId == ingredientId.toString() } }
        override suspend fun getAllIngredientVariants(): Flow<List<IngredientProduct?>> = variants
        override suspend fun getCheapestPriceForIngredient(ingredientId: String): Flow<IngredientProduct?> =
            variants.map { list -> list.filter { it.ingredientId == ingredientId }.minByOrNull { it.price ?: Double.MAX_VALUE } }
        override suspend fun getIngredientProductByUniqueId(uniqueId: String): Flow<IngredientProduct?> =
            variants.map { list -> list.find { it.uniqueId == uniqueId } }
    }

    private class FakeMeasureRepository : MeasureRepository {
        private val measures = listOf(
            Measure(id = 1, abbreviation = "g", name = "gram", type = "WEIGHT"),
            Measure(id = 2, abbreviation = "kg", name = "kilogram", type = "WEIGHT"),
            Measure(id = 3, abbreviation = "ml", name = "milliliter", type = "VOLUME"),
            Measure(id = 4, abbreviation = "l", name = "liter", type = "VOLUME"),
            Measure(id = 5, abbreviation = "pcs", name = "piece", type = "COUNT")
        )
        override suspend fun insertMeasure(measure: Measure): Long = measure.id
        override suspend fun deleteMeasure(measure: Measure) {}
        override suspend fun updateMeasure(measure: Measure) {}
        override fun getMeasureById(measureId: Int): Flow<Measure?> =
            flowOf(measures.find { it.id.toInt() == measureId })
        override fun getAllMeasures(): Flow<List<Measure?>> = flowOf(measures)
        override fun getMeasureByName(name: String): Flow<Measure?> =
            flowOf(measures.find { it.name.equals(name, ignoreCase = true) })
    }
}
