package com.seyone22.cook.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "chat_threads")
data class ChatThread(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "New Chat",
    val groundedRecipeId: String? = null,
    val groundedRecipeScale: Double = 1.0,
    val groundedShoppingListId: Long? = null,
    val modelName: String = "gemini-4-hydrogen",
    val createdAt: String = "",
    val updatedAt: String = ""
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatThread::class,
            parentColumns = ["id"],
            childColumns = ["threadId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("threadId")]
)
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val threadId: Long,
    val role: String, // "user" or "model"
    val text: String,
    val imageUri: String? = null,
    val savedMemoriesJson: String? = null,
    val suggestedTimersJson: String? = null,
    val richCardsJson: String? = null,
    val createdAt: String = ""
)

@Entity(tableName = "kitchen_memories")
data class KitchenMemory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String = "PREFERENCE", // EQUIPMENT, PREFERENCE, INGREDIENT, TECHNIQUE, RECIPE_NOTE
    val content: String,
    val recipeId: String? = null,
    val createdAt: String = "",
    val updatedAt: String = ""
)

@Serializable
data class SuggestedTimer(
    val seconds: Int,
    val label: String
)

@Serializable
data class RichCardItem(
    val name: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val section: String? = null,
    val notes: String? = null,
    val store: String? = null,
    val packsToBuy: Int? = null,
    val packPrice: Double? = null,
    val checked: Boolean = false
)

@Serializable
data class DirectoryEntry(
    val id: String,
    val name: String,
    val meta: String? = null,
    val kind: String // "recipe" or "shopping_list"
)

@Serializable
data class ChatRichCard(
    val id: String,
    val type: String, // "recipe", "shopping_list", "checklist", "directory", "delete_confirm"
    val title: String,
    val subtitle: String? = null,
    val recipeId: String? = null,
    val shoppingListId: Long? = null,
    val prepTime: Int? = null,
    val cookTime: Int? = null,
    val servingSize: Int? = null,
    val items: List<RichCardItem> = emptyList(),
    val steps: List<String> = emptyList(),
    val directoryEntries: List<DirectoryEntry> = emptyList(),
    val actionStatus: String? = null
)

object DefaultKitchenMemories {
    val entries: List<Pair<String, String>> = listOf(
        "EQUIPMENT" to "Oven: National NB-7500E electric oven (1000W).",
        "EQUIPMENT" to "Food processor: Braun PurEase FP 3233 SI (used for blitzing pastry dough, almonds, and sugar).",
        "EQUIPMENT" to "Tart tins: 9.5-inch and 11-inch fluted tart tins.",
        "INGREDIENT" to "Butter preference: Always use Highland or Ambewela 200g unsalted butter blocks (never Pelwatte).",
        "INGREDIENT" to "Chocolate & cocoa preference: Anods (Anods Dark Chocolate Sensations 250g, Anods Cocoa Powder 100g).",
        "PREFERENCE" to "No store-bought whipping cream: swap whipped toppings for meringue, and swap heavy cream in fillings for homemade evaporated milk (reduced Maliban Fresh Milk + Highland butter).",
        "PREFERENCE" to "Primary supermarket is Arpico (Negombo); secondary stores are Keells, Cargills, and SPAR for specialty items.",
        "TECHNIQUE" to "Apple pies & tarts use a 50/50 mix of Green (Granny Smith) and Fuji apples.",
        "RECIPE_NOTE" to "For a 9.5-inch Apple Frangipane Tart, ~500g total apples (250g Green + 250g Fuji) is ideal — 700g leaves excess slices.",
        "RECIPE_NOTE" to "Skip flour in stovetop apple pie filling reductions."
    )
}
