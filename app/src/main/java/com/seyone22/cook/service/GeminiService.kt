package com.seyone22.cook.service

import android.util.Log
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.provider.KtorClientProvider
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

// --- Data Models ---

@Serializable
data class ParsedIngredient(
    val ingredient: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val notes: String? = null
)

fun ParsedIngredient.toRecipeIngredient(
    recipeId: UUID = UUID.randomUUID(),
    foodDbId: String = "",
    name: String = this.ingredient
): RecipeIngredient {
    return RecipeIngredient(
        recipeId = recipeId,
        ingredientId = UUID.randomUUID(),
        foodDbId = foodDbId,
        name = name,
        quantity = this.quantity ?: 0.0,
        unit = this.unit ?: "pcs",
        notes = this.notes
    )
}

class GeminiService() {

    private val TAG = "GeminiService"

    // JSON Parser with lenient settings
    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    // Endpoint mapping to backend Next.js API
    private val parseIngredientsUrl = "https://food.seyone.dev/api/ingredients/parse"
    private val parseRecipeUrl = "https://food.seyone.dev/api/ingredients/parse-recipe"

    suspend fun generateStructuredRecipe(rawText: String): String? {
        return try {
            val response = KtorClientProvider.client.post(parseRecipeUrl) {
                contentType(ContentType.Application.Json)
                setBody(mapOf("rawText" to rawText))
            }
            if (response.status.value in 200..299) {
                response.bodyAsText()
            } else {
                Log.e(TAG, "Backend Parse Recipe API Error: ${response.status} - ${response.bodyAsText()}")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Backend Parse Recipe Network Error: ${e.message}", e)
            null
        }
    }

    suspend fun parseIngredients(ingredientList: List<String>): List<ParsedIngredient> {
        if (ingredientList.isEmpty()) return emptyList()

        return try {
            val response = KtorClientProvider.client.post(parseIngredientsUrl) {
                contentType(ContentType.Application.Json)
                setBody(mapOf("ingredients" to ingredientList))
            }
            if (response.status.value in 200..299) {
                jsonParser.decodeFromString<List<ParsedIngredient>>(response.bodyAsText())
            } else {
                Log.e(TAG, "Backend Parse Ingredients API Error: ${response.status} - ${response.bodyAsText()}")
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Backend Parse Ingredients Network Error: ${e.message}", e)
            emptyList()
        }
    }
}