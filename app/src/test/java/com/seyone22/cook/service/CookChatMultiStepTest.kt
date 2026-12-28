package com.seyone22.cook.service

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookChatMultiStepTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun cookChatRequest_roundTripsAgentRound() {
        val req = CookChatRequest(
            model = "gemini-4-hydrogen",
            messages = listOf(CookChatApiMessage(role = "user", text = "[DEVICE_TOOL_RESULTS]\nOK")),
            generateTitle = false,
            agentRound = 2
        )
        val encoded = json.encodeToString(req)
        val decoded = json.decodeFromString<CookChatRequest>(encoded)
        assertEquals(2, decoded.agentRound)
        assertFalse(decoded.generateTitle)
    }

    @Test
    fun cookChatResponse_decodesClientStepsAndContinueFlag() {
        val raw = """
            {
              "reply": "Running device steps…",
              "continueAgentLoop": true,
              "clientSteps": [
                { "stepType": "READ_RECIPE", "recipeId": "1234", "recipeName": "Apple Pie" },
                { "stepType": "ENRICH_AND_VERIFY_PRICING", "recipeName": "Apple Pie Copy" },
                { "stepType": "DEDUPE_INGREDIENTS" }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<CookChatResponse>(raw)
        assertTrue(parsed.continueAgentLoop)
        assertEquals(3, parsed.clientSteps.size)
        assertEquals("READ_RECIPE", parsed.clientSteps[0].stepType)
        assertEquals("1234", parsed.clientSteps[0].recipeId)
        assertEquals("ENRICH_AND_VERIFY_PRICING", parsed.clientSteps[1].stepType)
        assertEquals("Apple Pie Copy", parsed.clientSteps[1].recipeName)
        assertEquals("DEDUPE_INGREDIENTS", parsed.clientSteps[2].stepType)
    }

    @Test
    fun cookChatResponse_defaultsContinueFlagFalseWhenOmitted() {
        val raw = """
            {
              "reply": "Here is your answer."
            }
        """.trimIndent()

        val parsed = json.decodeFromString<CookChatResponse>(raw)
        assertFalse(parsed.continueAgentLoop)
        assertTrue(parsed.clientSteps.isEmpty())
    }

    @Test
    fun computeProportionalCost_handlesMassVolumeAndCount() {
        // 125g butter from 200g pack @ LKR 1200 -> LKR 750
        val butterCost = CookChatActionExecutor.computeProportionalCost(
            ingredientName = "unsalted butter",
            reqQty = 125.0,
            reqUnit = "g",
            prodPrice = 1200.0,
            prodQty = 200.0,
            prodUnit = "g"
        )
        assertEquals(750.0, butterCost, 0.01)

        // 2 eggs (2 * 55g = 110g) from 550g pack @ LKR 550 -> LKR 110
        val eggCost = CookChatActionExecutor.computeProportionalCost(
            ingredientName = "egg",
            reqQty = 2.0,
            reqUnit = "pcs",
            prodPrice = 550.0,
            prodQty = 550.0,
            prodUnit = "g"
        )
        assertEquals(110.0, eggCost, 0.01)

        // Zero / invalid quantity returns 0.0
        val invalidCost = CookChatActionExecutor.computeProportionalCost(
            ingredientName = "flour",
            reqQty = 0.0,
            reqUnit = "g",
            prodPrice = 400.0,
            prodQty = 1000.0,
            prodUnit = "g"
        )
        assertEquals(0.0, invalidCost, 0.0001)
    }

    @Test
    fun isTransientError_distinguishesNetworkVsPermanentFailures() {
        assertTrue(CookChatWorker.isTransientError(java.io.IOException("Socket closed")))
        assertTrue(CookChatWorker.isTransientError(IllegalStateException("Gemini API error (503)")))
        assertTrue(CookChatWorker.isTransientError(IllegalStateException("Request timeout after 30s")))
        assertFalse(CookChatWorker.isTransientError(IllegalStateException("Device attestation failed (401)")))
        assertFalse(CookChatWorker.isTransientError(IllegalArgumentException("Invalid JSON payload (400)")))
    }

    @Test
    fun formatClientStepLabels_produceClearProgressText() {
        val readStep = CookChatClientStep(stepType = "READ_RECIPE", recipeName = "Apple Pie")
        val verifyStep = CookChatClientStep(stepType = "ENRICH_AND_VERIFY_PRICING")
        val dedupeStep = CookChatClientStep(stepType = "DEDUPE_INGREDIENTS")

        assertEquals("Reading Apple Pie...", CookChatWorker.formatClientStepLabel(readStep))
        assertEquals("Read Apple Pie", CookChatWorker.formatClientStepDoneLabel(readStep))
        assertTrue(CookChatWorker.formatClientStepLabel(verifyStep).contains("FoodRepo"))
        assertTrue(CookChatWorker.formatClientStepDoneLabel(dedupeStep).contains("Deduplicated"))
    }

    @Test
    fun cookChatResponse_decodesPendingToolTurnAndRoundTripsContinuationTurns() {
        val raw = """
            {
              "reply": "Running device steps…",
              "continueAgentLoop": true,
              "clientSteps": [
                { "stepType": "READ_RECIPE", "toolName": "read_saved_recipe", "recipeId": "abc" }
              ],
              "pendingToolTurn": {
                "priorTurns": [],
                "modelParts": [
                  { "functionCall": { "name": "read_saved_recipe", "args": { "recipeId": "abc" } } }
                ],
                "resolvedServerResponses": []
              }
            }
        """.trimIndent()

        val parsed = json.decodeFromString<CookChatResponse>(raw)
        assertEquals("read_saved_recipe", parsed.clientSteps.first().toolName)
        assertEquals(1, parsed.pendingToolTurn?.modelParts?.size)

        val nextReq = CookChatRequest(
            messages = listOf(CookChatApiMessage(role = "user", text = "Copy my pie recipe")),
            agentRound = 1,
            continuationTurns = listOf(
                CookChatContinuationTurn(
                    modelParts = parsed.pendingToolTurn!!.modelParts,
                    functionResponseParts = emptyList()
                )
            )
        )
        val encoded = json.encodeToString(nextReq)
        val decodedReq = json.decodeFromString<CookChatRequest>(encoded)
        assertEquals(1, decodedReq.continuationTurns.size)
        assertEquals(1, decodedReq.continuationTurns[0].modelParts.size)
    }

    @Test
    fun computeProportionalCost_handlesEggPackUnitsAndAliases() {
        // "2 large" eggs against "10s" pack stored as qty=1, unit="pack" @ LKR 550 -> LKR 110
        val packCost = CookChatActionExecutor.computeProportionalCost(
            ingredientName = "Eggs",
            reqQty = 2.0,
            reqUnit = "large",
            prodPrice = 550.0,
            prodQty = 1.0,
            prodUnit = "pack",
            productName = "Happy Hen Eggs 10s"
        )
        assertEquals(110.0, packCost, 0.01)

        // "2 large" eggs against "1 dozen" @ LKR 600 -> LKR 100
        val dozenCost = CookChatActionExecutor.computeProportionalCost(
            ingredientName = "Eggs",
            reqQty = 2.0,
            reqUnit = "large",
            prodPrice = 600.0,
            prodQty = 1.0,
            prodUnit = "dozen"
        )
        assertEquals(100.0, dozenCost, 0.01)

        // "2 large" eggs against single egg "1 ea" @ LKR 55 -> LKR 110
        val eachCost = CookChatActionExecutor.computeProportionalCost(
            ingredientName = "Eggs",
            reqQty = 2.0,
            reqUnit = "large",
            prodPrice = 55.0,
            prodQty = 1.0,
            prodUnit = "ea"
        )
        assertEquals(110.0, eachCost, 0.01)
    }

    @Test
    fun cookChatResponse_decodesAuditAndFixIngredientMappingSteps() {
        val raw = """
            {
              "reply": "Auditing and fixing mappings…",
              "continueAgentLoop": true,
              "clientSteps": [
                { "stepType": "AUDIT_INGREDIENT_MAPPINGS", "toolName": "audit_ingredient_mappings", "filter": "issues" },
                {
                  "stepType": "FIX_INGREDIENT_MAPPING",
                  "toolName": "fix_ingredient_mapping",
                  "fixes": [
                    { "currentName": "crisp red apples", "newName": "Fuji apple", "newFoodDbId": "food-123", "refreshPrices": true }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<CookChatResponse>(raw)
        assertEquals(2, parsed.clientSteps.size)
        assertEquals("issues", parsed.clientSteps[0].filter)
        assertEquals("crisp red apples", parsed.clientSteps[1].fixes.first().currentName)
        assertEquals("Fuji apple", parsed.clientSteps[1].fixes.first().newName)
        assertEquals("food-123", parsed.clientSteps[1].fixes.first().newFoodDbId)
    }
}
