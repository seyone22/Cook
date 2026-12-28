package com.seyone22.cook.helper

import android.content.Context
import android.net.Uri
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.IngredientProduct
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.ShoppingListItem
import com.seyone22.cook.data.repository.ingredient.IngredientRepository
import com.seyone22.cook.data.repository.ingredientVariant.IngredientVariantRepository
import com.seyone22.cook.data.repository.measure.MeasureRepository
import com.seyone22.cook.data.repository.shoppingList.ShoppingListRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

@Serializable
data class CookBomUsage(
    val section: String,
    val quantity: Double,
    val unit: String = "",
    val note: String? = null
)

@Serializable
data class CookBomDocument(
    val schemaVersion: Int = 2,
    val bomId: String = "",
    val title: String,
    val createdAt: String = "",
    val currency: String = "LKR",
    val preferredStore: String? = null,
    val items: List<CookBomItem> = emptyList()
)

@Serializable
data class CookBomItem(
    val name: String,
    val foodDbId: String? = null,
    val productUniqueId: String? = null,
    val productName: String? = null,
    val store: String? = null,
    val packsToBuy: Int? = null,
    val packQuantity: Double? = null,
    val packUnit: String? = null,
    val packPrice: Double? = null,
    val recipeQuantity: Double? = null,
    val recipeUnit: String = "g",
    val proratedCost: Double? = null,
    val section: String? = null,
    val category: String? = null,
    val pantryCheck: Boolean = false,
    val note: String? = null,
    val breakdowns: List<CookBomUsage> = emptyList()
)

object CookBomFileHandler {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    fun exportCookBomJson(
        shoppingList: ShoppingList,
        items: List<ShoppingListItem>,
        ingredients: List<Ingredient>,
        measures: List<com.seyone22.cook.data.model.Measure>,
        variants: List<IngredientProduct>,
        preferredStore: String? = null
    ): String {
        val bomItems = items.map { item ->
            val ingredient = ingredients.find { it.id == item.ingredientId }
            val measure = measures.find { it.id == item.measureId }
            val variant = item.productUniqueId?.let { uid -> variants.find { it.uniqueId == uid } }
            val breakdowns = decodeBreakdowns(item.breakdownsJson)
            CookBomItem(
                name = ingredient?.name ?: "Unknown Item",
                foodDbId = ingredient?.foodDbId,
                productUniqueId = item.productUniqueId,
                productName = variant?.productName,
                store = item.store,
                packsToBuy = item.packsToBuy,
                packQuantity = variant?.quantity,
                packUnit = variant?.item_unit,
                packPrice = item.packPrice,
                recipeQuantity = item.quantity,
                recipeUnit = measure?.abbreviation?.ifBlank { measure.name } ?: "g",
                category = ingredient?.category?.ifBlank { null },
                pantryCheck = item.isPantryCheck,
                breakdowns = breakdowns
            )
        }
        val doc = CookBomDocument(
            schemaVersion = 2,
            bomId = "COOK-EXPORT-${shoppingList.id}",
            title = shoppingList.name,
            createdAt = LocalDate.now().toString(),
            currency = items.firstOrNull()?.currency?.ifBlank { null } ?: "LKR",
            preferredStore = preferredStore,
            items = bomItems
        )
        return json.encodeToString(doc)
    }

    suspend fun exportCookBomToUri(
        context: Context,
        uri: Uri,
        rawJson: String
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
            writer.write(rawJson)
        } ?: throw IllegalArgumentException("Could not write .cookbom file to URI")
    }

    fun buildCookBomFromRecipeJson(
        recipe: com.seyone22.cook.data.model.Recipe,
        recipeIngredients: List<com.seyone22.cook.data.model.RecipeIngredient>,
        baseIngredients: List<Ingredient>,
        scaleFactor: Double = 1.0,
        currency: String = "LKR"
    ): String {
        val scaleSuffix = if (scaleFactor != 1.0) {
            val formatted = if (scaleFactor % 1.0 == 0.0) scaleFactor.toInt().toString() else "%.2f".format(scaleFactor).trimEnd('0').trimEnd('.')
            " (${formatted}x)"
        } else ""

        val rawItems = recipeIngredients.map { ri ->
            val base = baseIngredients.find { it.id == ri.ingredientId }
            val scaledQty = ri.quantity * scaleFactor
            val sec = ri.section?.takeIf { it.isNotBlank() } ?: recipe.name
            val unit = ri.unit.ifBlank { "pcs" }
            CookBomItem(
                name = base?.name?.takeIf { it.isNotBlank() } ?: ri.name,
                foodDbId = ri.foodDbId?.takeIf { it.isNotBlank() } ?: base?.foodDbId,
                recipeQuantity = scaledQty,
                recipeUnit = unit,
                section = sec,
                category = base?.category?.ifBlank { null },
                note = ri.notes?.takeIf { it.isNotBlank() },
                breakdowns = listOf(
                    CookBomUsage(
                        section = sec,
                        quantity = scaledQty,
                        unit = unit,
                        note = ri.notes?.takeIf { it.isNotBlank() }
                    )
                )
            )
        }

        val consolidated = consolidateItems(rawItems)
        val doc = CookBomDocument(
            schemaVersion = 2,
            bomId = "RECIPE-${recipe.id}",
            title = "${recipe.name}$scaleSuffix",
            createdAt = LocalDate.now().toString(),
            currency = currency,
            items = consolidated
        )
        return json.encodeToString(doc)
    }

    fun decodeBreakdowns(raw: String?): List<CookBomUsage> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<CookBomUsage>>(raw) }.getOrDefault(emptyList())
    }

    fun encodeBreakdowns(breakdowns: List<CookBomUsage>): String? {
        if (breakdowns.isEmpty()) return null
        return json.encodeToString(breakdowns)
    }

    suspend fun importCookBom(
        context: Context,
        uri: Uri,
        shoppingListRepository: ShoppingListRepository,
        ingredientRepository: IngredientRepository,
        ingredientVariantRepository: IngredientVariantRepository,
        measureRepository: MeasureRepository
    ): Long = withContext(Dispatchers.IO) {
        val rawJson = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalArgumentException("Could not read .cookbom file from URI")

        importCookBomJson(
            rawJson = rawJson,
            shoppingListRepository = shoppingListRepository,
            ingredientRepository = ingredientRepository,
            ingredientVariantRepository = ingredientVariantRepository,
            measureRepository = measureRepository
        )
    }

    suspend fun importCookBomJson(
        rawJson: String,
        shoppingListRepository: ShoppingListRepository,
        ingredientRepository: IngredientRepository,
        ingredientVariantRepository: IngredientVariantRepository,
        measureRepository: MeasureRepository
    ): Long = withContext(Dispatchers.IO) {
        val doc = json.decodeFromString<CookBomDocument>(rawJson)
        val dateTimeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSS")
        val nowTimestamp = runCatching {
            if (doc.createdAt.isNotBlank()) {
                LocalDate.parse(doc.createdAt.take(10)).atStartOfDay().format(dateTimeFmt)
            } else {
                LocalDateTime.now().format(dateTimeFmt)
            }
        }.getOrElse { LocalDateTime.now().format(dateTimeFmt) }
        val today = doc.createdAt.ifBlank { LocalDate.now().toString() }

        val listId = shoppingListRepository.insertList(
            ShoppingList(
                name = doc.title.ifBlank { doc.bomId.ifBlank { "Imported BOM" } },
                dateCreated = nowTimestamp,
                dateModified = nowTimestamp,
                completed = false
            )
        )

        val existingIngredients = ingredientRepository.getAllIngredients().first().filterNotNull().toMutableList()
        val allMeasures = measureRepository.getAllMeasures().first().filterNotNull().toMutableList()

        // Consolidate items that represent the same ingredient across multiple sections
        // (while keeping distinct products like Green Apple vs Fuji Apple separate when productName/name differs)
        val consolidatedItems = consolidateItems(doc.items)

        consolidatedItems.forEach { bomItem ->
            val resolvedBreakdowns = resolveBreakdowns(bomItem)
            val totalRecipeQty = bomItem.recipeQuantity
                ?: resolvedBreakdowns.sumOf { it.quantity }.takeIf { it > 0.0 }
                ?: 1.0

            // 1. Resolve or create canonical Ingredient linked by foodDbId
            var ingredient = existingIngredients.find {
                it.name.equals(bomItem.name, ignoreCase = true) &&
                    (bomItem.foodDbId == null || it.foodDbId == bomItem.foodDbId)
            } ?: bomItem.foodDbId?.let { fId ->
                existingIngredients.find { it.foodDbId == fId }
            }

            if (ingredient == null) {
                ingredient = Ingredient(
                    id = UUID.randomUUID(),
                    foodDbId = bomItem.foodDbId,
                    name = bomItem.name,
                    category = bomItem.category ?: bomItem.section ?: "BOM Import",
                    price = bomItem.packPrice ?: 0.0,
                    currency = doc.currency,
                    product_unit = bomItem.packUnit ?: bomItem.recipeUnit,
                    unit_quantity = bomItem.packQuantity ?: totalRecipeQty
                )
                ingredientRepository.insertIngredient(ingredient)
                existingIngredients.add(ingredient)
            } else if (bomItem.foodDbId != null && ingredient.foodDbId.isNullOrBlank()) {
                val updated = ingredient.copy(foodDbId = bomItem.foodDbId)
                ingredientRepository.updateIngredient(updated)
                ingredient = updated
            }

            // 2. Upsert optional preset retail IngredientProduct (using foodDbId key so it matches FoodRepoService)
            val variantOwnerId = ingredient.foodDbId?.takeIf { it.isNotBlank() } ?: ingredient.id.toString()
            val resolvedStore = bomItem.store?.takeIf { it.isNotBlank() }
                ?: doc.preferredStore?.takeIf { it.isNotBlank() }

            val resolvedProductId = if (!bomItem.productName.isNullOrBlank()) {
                val uniqueId = bomItem.productUniqueId?.takeIf { it.isNotBlank() }
                    ?: "cookbom:${(resolvedStore ?: "preset").lowercase()}:${bomItem.productName.lowercase()}"
                val existingProduct = ingredientVariantRepository.getIngredientProductByUniqueId(uniqueId).first()
                if (existingProduct == null) {
                    ingredientVariantRepository.insertIngredientVariant(
                        IngredientProduct(
                            ingredientId = variantOwnerId,
                            uniqueId = uniqueId,
                            productName = bomItem.productName,
                            source = resolvedStore,
                            item_unit = bomItem.packUnit ?: bomItem.recipeUnit,
                            price = bomItem.packPrice,
                            quantity = bomItem.packQuantity ?: 1.0,
                            currency = doc.currency,
                            last_fetched = today,
                            image = ""
                        )
                    )
                } else if (bomItem.packPrice != null && existingProduct.price != bomItem.packPrice) {
                    ingredientVariantRepository.updateIngredientVariant(
                        existingProduct.copy(
                            price = bomItem.packPrice,
                            source = resolvedStore ?: existingProduct.source,
                            last_fetched = today
                        )
                    )
                }
                uniqueId
            } else {
                null
            }

            // 3. Resolve Measure (auto-create missing units like "pcs" so they don't fall back to "g")
            val unitKey = bomItem.recipeUnit.trim()
            val measure = allMeasures.find {
                it.abbreviation.equals(unitKey, ignoreCase = true) ||
                    it.name.equals(unitKey, ignoreCase = true)
            }
            val measureId = if (measure != null) {
                measure.id
            } else if (unitKey.isNotBlank()) {
                val created = Measure(
                    name = unitKey,
                    abbreviation = unitKey,
                    type = "COUNT"
                )
                val insertedId = measureRepository.insertMeasure(created)
                val resolvedId = if (insertedId > 0L) insertedId else 1L
                allMeasures.add(created.copy(id = resolvedId))
                resolvedId
            } else {
                1L
            }

            // 4. Insert ShoppingListItem with optional preset store/price + sub-ingredient breakdowns
            shoppingListRepository.insertItem(
                ShoppingListItem(
                    shoppingListId = listId,
                    ingredientId = ingredient.id,
                    quantity = totalRecipeQty,
                    measureId = measureId,
                    checked = false,
                    productUniqueId = resolvedProductId,
                    store = resolvedStore,
                    packsToBuy = bomItem.packsToBuy,
                    packPrice = bomItem.packPrice,
                    currency = doc.currency,
                    isPantryCheck = bomItem.pantryCheck,
                    breakdownsJson = encodeBreakdowns(resolvedBreakdowns)
                )
            )
        }

        listId
    }

    private fun resolveBreakdowns(item: CookBomItem): List<CookBomUsage> {
        if (item.breakdowns.isNotEmpty()) {
            return item.breakdowns.map { usage ->
                if (usage.unit.isBlank()) usage.copy(unit = item.recipeUnit) else usage
            }
        }
        val sec = item.section?.takeIf { it.isNotBlank() } ?: return emptyList()
        val qty = item.recipeQuantity ?: return emptyList()
        return listOf(CookBomUsage(section = sec, quantity = qty, unit = item.recipeUnit, note = item.note))
    }

    /**
     * If a .cookbom lists the same ingredient multiple times under different sections
     * (e.g., Unsalted Butter in "Pâte Sucrée Base" and Unsalted Butter in "Almond Frangipane"),
     * merge them into a single ShoppingListItem with summed recipeQuantity and combined breakdowns.
     */
    private fun consolidateItems(items: List<CookBomItem>): List<CookBomItem> {
        val grouped = LinkedHashMap<String, MutableList<CookBomItem>>()
        for (item in items) {
            val key = listOf(
                item.name.trim().lowercase(),
                item.recipeUnit.trim().lowercase(),
                item.pantryCheck.toString()
            ).joinToString("|")
            grouped.getOrPut(key) { mutableListOf() }.add(item)
        }

        return grouped.values.map { group ->
            if (group.size == 1) {
                group.first()
            } else {
                val first = group.first()
                val mergedBreakdowns = group.flatMap { resolveBreakdowns(it) }
                val totalQty = group.sumOf { it.recipeQuantity ?: it.breakdowns.sumOf { b -> b.quantity } }
                first.copy(
                    foodDbId = group.firstNotNullOfOrNull { it.foodDbId },
                    productUniqueId = group.firstNotNullOfOrNull { it.productUniqueId },
                    productName = group.firstNotNullOfOrNull { it.productName },
                    store = group.firstNotNullOfOrNull { it.store },
                    packQuantity = group.firstNotNullOfOrNull { it.packQuantity },
                    packUnit = group.firstNotNullOfOrNull { it.packUnit },
                    packPrice = group.firstNotNullOfOrNull { it.packPrice },
                    packsToBuy = group.firstNotNullOfOrNull { it.packsToBuy },
                    recipeQuantity = totalQty,
                    breakdowns = mergedBreakdowns
                )
            }
        }
    }
}
