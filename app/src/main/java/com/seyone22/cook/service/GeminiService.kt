package com.seyone22.cook.service

import android.content.Context
import android.util.Log
import com.seyone22.cook.BuildConfig
import com.seyone22.cook.data.model.ChatRichCard
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.data.model.SuggestedTimer
import com.seyone22.cook.provider.KtorClientProvider
import com.seyone22.cook.security.CookDeviceAttestationManager
import io.ktor.client.request.header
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

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    // Endpoint mapping to backend Next.js API
    private val parseIngredientsUrl = "https://food.seyone.dev/api/ingredients/parse"
    private val parseRecipeUrl = "https://food.seyone.dev/api/ingredients/parse-recipe"
    private val cookChatUrl = "https://food.seyone.dev/api/cook-chat"

    suspend fun sendCookChat(
        context: Context,
        request: CookChatRequest,
        appKeyOverride: String? = null
    ): Result<CookChatResponse> {
        return try {
            val effectiveKey = appKeyOverride?.takeIf { it.isNotBlank() } ?: BuildConfig.COOK_CHAT_API_KEY
            val rawBody = jsonParser.encodeToString(request)

            suspend fun executeSignedCall(): io.ktor.client.statement.HttpResponse {
                val signed = CookDeviceAttestationManager.signRequest(
                    context = context,
                    effectiveAppKey = effectiveKey,
                    rawBody = rawBody
                )
                return KtorClientProvider.client.post(cookChatUrl) {
                    contentType(ContentType.Application.Json)
                    if (effectiveKey.isNotBlank()) {
                        header("x-cook-app-key", effectiveKey)
                    }
                    header("x-cook-device-grant", signed.deviceGrant)
                    header("x-cook-ts", signed.timestamp)
                    header("x-cook-nonce", signed.nonce)
                    header("x-cook-sig", signed.signatureBase64)
                    setBody(rawBody)
                }
            }

            var response = executeSignedCall()
            if (response.status.value == 401) {
                // Re-attest once in case the cached device grant expired or was invalidated
                CookDeviceAttestationManager.clearGrant(context)
                response = executeSignedCall()
            }

            val bodyText = response.bodyAsText()
            if (response.status.value in 200..299) {
                Result.success(jsonParser.decodeFromString<CookChatResponse>(bodyText))
            } else {
                Log.e(TAG, "Cook Chat API Error: ${response.status} - $bodyText")
                val errMsg = when (response.status.value) {
                    401 -> "Unauthorized (401): ${bodyText.take(200)}"
                    429 -> "Slow down a bit — rate limit reached. Try again in a minute."
                    else -> "Chat API error (${response.status.value}): ${bodyText.take(200)}"
                }
                Result.failure(Exception(errMsg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Cook Chat Network Error: ${e.message}", e)
            Result.failure(e)
        }
    }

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

@Serializable
data class CookChatApiMessage(
    val role: String,
    val text: String,
    val imageBase64: String? = null,
    val imageMimeType: String? = null
)

@Serializable
data class CookChatApiMemory(
    val category: String,
    val content: String,
    val recipeId: String? = null
)

@Serializable
data class CookChatApiRecipeIngredient(
    val name: String,
    val quantity: Double,
    val unit: String,
    val section: String? = null,
    val notes: String? = null
)

@Serializable
data class CookChatApiRecipe(
    val id: String,
    val name: String,
    val servingSize: Int,
    val scaleFactor: Double,
    val ingredients: List<CookChatApiRecipeIngredient>,
    val instructions: List<String>
)

@Serializable
data class CookChatApiShoppingItem(
    val name: String,
    val quantity: Double,
    val unit: String,
    val store: String? = null,
    val packPrice: Double? = null,
    val packsToBuy: Int? = null,
    val breakdowns: String? = null
)

@Serializable
data class CookChatApiShoppingList(
    val name: String,
    val items: List<CookChatApiShoppingItem>
)

@Serializable
data class CookChatLibraryRecipeSummary(
    val id: String,
    val name: String,
    val servingSize: Int? = null
)

@Serializable
data class CookChatShoppingListSummary(
    val id: Long,
    val name: String,
    val itemCount: Int? = null,
    val completed: Boolean = false
)

@Serializable
data class CookChatGroundingPayload(
    val memories: List<CookChatApiMemory> = emptyList(),
    val recipe: CookChatApiRecipe? = null,
    val shoppingList: CookChatApiShoppingList? = null,
    val libraryIndex: List<String> = emptyList(),
    val libraryRecipes: List<CookChatLibraryRecipeSummary> = emptyList(),
    val shoppingLists: List<CookChatShoppingListSummary> = emptyList()
)

@Serializable
data class CookChatContinuationTurn(
    val modelParts: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    val functionResponseParts: List<kotlinx.serialization.json.JsonObject> = emptyList()
)

@Serializable
data class CookChatPendingToolTurn(
    val priorTurns: List<CookChatContinuationTurn> = emptyList(),
    val modelParts: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    val resolvedServerResponses: List<kotlinx.serialization.json.JsonObject> = emptyList()
)

@Serializable
data class CookChatRequest(
    val model: String = "gemini-4-hydrogen",
    val messages: List<CookChatApiMessage>,
    val grounding: CookChatGroundingPayload = CookChatGroundingPayload(),
    val generateTitle: Boolean = false,
    val agentRound: Int = 0,
    val continuationTurns: List<CookChatContinuationTurn> = emptyList()
)

@Serializable
data class CookChatIngredientFix(
    val ingredientId: String? = null,
    val currentName: String,
    val newName: String? = null,
    val newFoodDbId: String? = null,
    val refreshPrices: Boolean = true
)

@Serializable
data class CookChatClientStep(
    val stepType: String,
    val toolName: String? = null,
    val recipeId: String? = null,
    val recipeName: String? = null,
    val forceRefresh: Boolean = false,
    val filter: String? = null,
    val fixes: List<CookChatIngredientFix> = emptyList()
)

@Serializable
data class CookChatPendingAction(
    val actionType: String,
    val cardId: String,
    val recipeId: String? = null,
    val shoppingListId: Long? = null,
    val mode: String? = null,
    val name: String,
    val description: String? = null,
    val prepTime: Int = 15,
    val cookTime: Int = 30,
    val servingSize: Int = 4,
    val ingredients: List<CookChatApiRecipeIngredient> = emptyList(),
    val instructions: List<String> = emptyList(),
    val shoppingItems: List<CookChatApiShoppingItem> = emptyList()
)

@Serializable
data class CookChatResponse(
    val reply: String,
    val threadTitle: String? = null,
    val newMemories: List<CookChatApiMemory> = emptyList(),
    val suggestedTimers: List<SuggestedTimer> = emptyList(),
    val richCards: List<ChatRichCard> = emptyList(),
    val pendingActions: List<CookChatPendingAction> = emptyList(),
    val continueAgentLoop: Boolean = false,
    val clientSteps: List<CookChatClientStep> = emptyList(),
    val pendingToolTurn: CookChatPendingToolTurn? = null
)
