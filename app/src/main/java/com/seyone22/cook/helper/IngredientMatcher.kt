package com.seyone22.cook.helper

/**
 * Pure-Kotlin ingredient name normalization, FoodRepo candidate scoring,
 * query generation, and deduplication key engine.
 */
object IngredientMatcher {

    private val leadingNoisePrefixes = Regex("^(?:of)\\s+", RegexOption.IGNORE_CASE)

    private val prepQualifiers = setOf(
        "chopped", "finely", "roughly", "diced", "sliced", "minced", "grated",
        "shredded", "crushed", "peeled", "cored", "seeded", "halved", "quartered",
        "cubed", "melted", "softened", "chilled", "cold", "warm", "hot", "cooled", "room",
        "temperature", "sifted", "beaten", "whisked", "lightly", "toasted", "roasted",
        "cooked", "uncooked", "fresh", "dried", "frozen", "canned", "drained",
        "rinsed", "packed", "optional", "to", "taste", "for", "garnish", "dusting",
        "greasing", "serving", "blitz", "divided", "plus", "more", "extra",
        "and", "or", "with", "without", "freshly", "thinly", "thickly"
    )

    private val leadingModifiersForOrMerge = setOf(
        "caster", "granulated", "white", "brown", "dark", "light", "raw", "icing",
        "powdered", "confectioners", "unsalted", "salted", "whole", "skim", "heavy",
        "double", "single", "plain", "all-purpose", "self-raising", "self-rising",
        "bread", "cake", "sweetened", "unsweetened", "extra-virgin", "virgin", "pure"
    )

    private val brandPrefixes = setOf(
        "highland", "ambewela", "pelwatte", "kotmale", "anchor", "nel", "farms",
        "keells", "cargills", "arpico", "glomark", "md", "kist", "elephant",
        "house", "motha", "happy", "cow", "lurpak", "kerrygold", "president", "astra"
    )

    private val sizeGrades = setOf(
        "large", "medium", "small", "extra-large", "jumbo", "xl"
    )

    private val singularExceptions = setOf(
        "molasses", "couscous", "hummus", "citrus", "asparagus", "watercress",
        "lemongrass", "anise", "swiss", "allspice", "rice", "oats", "grits"
    )

    /**
     * Cleans an ingredient name for display/saving by stripping parentheticals,
     * leading "of ", trailing prep notes after commas, and collapsing whitespace.
     */
    fun normalizeIngredientName(raw: String): String {
        var s = raw
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\[[^]]*\\]"), " ")
            .replace(leadingNoisePrefixes, "")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Strip trailing prep notes after a comma if the part after the comma is prep/state words
        val commaIdx = s.indexOf(',')
        if (commaIdx > 0) {
            val left = s.substring(0, commaIdx).trim()
            val rightTokens = s.substring(commaIdx + 1).lowercase()
                .split(Regex("[\\s/]+"))
                .filter { it.isNotBlank() }
            if (left.isNotBlank() && rightTokens.isNotEmpty() && rightTokens.all { it in prepQualifiers }) {
                s = left
            }
        }

        return s.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Singularizes common English culinary plural nouns without corrupting
     * invariable food words like "molasses", "hummus", "couscous", etc.
     */
    fun singularizeToken(token: String): String {
        val t = token.lowercase().trim()
        if (t.length <= 3 || t in singularExceptions) return t
        return when {
            t == "cookies" || t == "brownies" || t == "smoothies" || t == "veggies" || t == "calories" -> t.dropLast(1)
            t.endsWith("berries") -> t.dropLast(3) + "y"
            t.endsWith("ies") && t.length > 4 -> t.dropLast(3) + "y"
            t.endsWith("leaves") -> t.dropLast(3) + "f"
            t.endsWith("loaves") -> t.dropLast(3) + "f"
            t.endsWith("tomatoes") || t.endsWith("potatoes") || t.endsWith("mangoes") -> t.dropLast(2)
            t.endsWith("ches") || t.endsWith("shes") || t.endsWith("xes") -> t.dropLast(2)
            t.endsWith("ss") || t.endsWith("us") || t.endsWith("is") -> t
            t.endsWith("s") -> t.dropLast(1)
            else -> t
        }
    }

    fun tokenize(text: String): List<String> =
        normalizeIngredientName(text)
            .lowercase()
            .replace(Regex("[^a-z0-9\\s-]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .map { singularizeToken(it) }

    /**
     * Produces a canonical key for deduplicating local Room Ingredient entries.
     */
    fun canonicalDedupeKey(raw: String): String {
        val cleaned = normalizeIngredientName(raw).lowercase()
        if (cleaned.isBlank()) return ""

        // Handle "A or B" alternatives:
        // 1. "highland or ambewela unsalted butter" -> "unsalted butter" (brand or brand + ingredient)
        // 2. "caster or fine white sugar" -> "caster sugar"
        // 3. "almond meal or plain unsalted almonds" -> "almond meal"
        val orParts = cleaned.split(Regex("\\s+or\\s+"), limit = 2)
        val primary = if (orParts.size == 2) {
            val left = orParts[0].trim()
            val right = orParts[1].trim()
            val leftWords = left.split(Regex("\\s+")).filter { it.isNotBlank() }
            val rightWords = right.split(Regex("\\s+")).filter { it.isNotBlank() }
            when {
                leftWords.all { it in brandPrefixes } && rightWords.size >= 2 -> {
                    rightWords.dropWhile { it in brandPrefixes }.joinToString(" ").ifBlank { right }
                }
                leftWords.size == 1 && leftWords[0] in leadingModifiersForOrMerge && rightWords.isNotEmpty() -> {
                    "${leftWords[0]} ${rightWords.last()}"
                }
                else -> left
            }
        } else {
            cleaned
        }

        val tokens = primary
            .replace(Regex("[^a-z0-9\\s-]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .dropWhile { it in brandPrefixes || it in sizeGrades }
            .ifEmpty { primary.split(Regex("\\s+")).filter { it.isNotBlank() } }

        return tokens.joinToString(" ") { singularizeToken(it) }
    }

    /**
     * Builds an ordered list of search queries from most specific to broader fallback
     * so FoodRepo searches handle alternatives ("A or B"), plurals, and prep qualifiers.
     */
    fun buildSearchQueries(raw: String): List<String> {
        val cleaned = normalizeIngredientName(raw)
        if (cleaned.isBlank()) return emptyList()

        val queries = linkedSetOf<String>()
        val orParts = cleaned.split(Regex("\\s+or\\s+", RegexOption.IGNORE_CASE))

        // If "caster or fine white sugar", prioritize "caster sugar" first!
        if (orParts.size == 2) {
            val leftWords = orParts[0].trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            val rightWords = orParts[1].trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            if (leftWords.size == 1 && leftWords[0].lowercase() in leadingModifiersForOrMerge && rightWords.isNotEmpty()) {
                queries.add("${leftWords[0]} ${singularizeToken(rightWords.last())}")
            }
        }

        for (part in orParts) {
            val p = part.trim()
            if (p.isNotBlank()) {
                queries.add(p)
                val singularPhrase = p.split(Regex("\\s+"))
                    .joinToString(" ") { singularizeToken(it) }
                if (singularPhrase.isNotBlank()) queries.add(singularPhrase)
            }
        }

        // Drop leading prep/process adjectives ("ground nutmeg" -> "nutmeg", "green apples" -> "apple")
        val tokens = tokenize(orParts.firstOrNull().orEmpty())
        if (tokens.size >= 2) {
            queries.add(tokens.drop(1).joinToString(" "))
        }

        return queries.toList()
    }

    /**
     * Scores how well a FoodRepo candidate matches the user's ingredient query (0..100).
     * Candidates scoring below MIN_ACCEPTABLE_SCORE (55) should be rejected so unrelated
     * vector/lexical neighbors (like "green apples" -> "ice apple" or "ground nutmeg" ->
     * "roasted curry powder") are never falsely linked.
     */
    const val MIN_ACCEPTABLE_SCORE = 55

    fun scoreCandidateMatch(
        query: String,
        candidateName: String,
        aliases: List<String> = emptyList()
    ): Int {
        val qTokens = tokenize(query)
        if (qTokens.isEmpty()) return 0

        val qJoined = qTokens.joinToString(" ")
        val allNames = listOf(candidateName) + aliases

        var bestScore = 0
        for ((idx, name) in allNames.withIndex()) {
            val cTokens = tokenize(name)
            if (cTokens.isEmpty()) continue
            val cJoined = cTokens.joinToString(" ")
            val isAlias = idx > 0

            if (cJoined == qJoined) {
                return if (isAlias) 95 else 100
            }

            val qSet = qTokens.toSet()
            val cSet = cTokens.toSet()
            val matched = qSet.intersect(cSet)
            if (matched.isEmpty()) continue

            val extraInCandidate = cSet - qSet
            val missingFromQuery = qSet - cSet

            // Exact containment where every candidate token is in the query
            // (e.g., query="green apples" [green, apple], candidate="apple" [apple])
            var score = when {
                extraInCandidate.isEmpty() && missingFromQuery.isNotEmpty() -> {
                    // Base ingredient match (e.g. "apple" for "green apples")
                    75 - (missingFromQuery.size * 5)
                }
                missingFromQuery.isEmpty() && extraInCandidate.isNotEmpty() -> {
                    // Candidate has extra words (e.g. "almond" vs "almond milkshake"); penalize heavily
                    80 - (extraInCandidate.size * 30)
                }
                else -> {
                    // Both have non-overlapping words (e.g., "green apple" vs "ice apple" or "almond" vs "almond milkshake")
                    val overlapRatio = matched.size.toDouble() / maxOf(qSet.size, cSet.size)
                    (overlapRatio * 70).toInt() - (extraInCandidate.size * 25)
                }
            }

            if (isAlias) score -= 5
            if (score > bestScore) bestScore = score
        }

        return bestScore.coerceIn(0, 100)
    }
}
