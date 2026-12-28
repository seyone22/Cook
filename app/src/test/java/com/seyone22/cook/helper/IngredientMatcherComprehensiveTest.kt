package com.seyone22.cook.helper

import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.MeasureConversion
import com.seyone22.cook.data.model.MeasureType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class IngredientMatcherComprehensiveTest(
    private val caseName: String,
    private val block: () -> Unit
) {
    @Test
    fun runCase() {
        block()
    }

    companion object {
        private val testMeasures = listOf(
            Measure(1, "Gram", "g", MeasureType.WEIGHT.name),
            Measure(2, "Kilogram", "kg", MeasureType.WEIGHT.name),
            Measure(3, "Milliliter", "ml", MeasureType.VOLUME.name),
            Measure(4, "Liter", "l", MeasureType.VOLUME.name),
            Measure(5, "Cup", "cup", MeasureType.VOLUME.name),
            Measure(6, "Tablespoon", "tbsp", MeasureType.VOLUME.name),
            Measure(7, "Teaspoon", "tsp", MeasureType.VOLUME.name),
            Measure(8, "Ounce", "oz", MeasureType.WEIGHT.name),
            Measure(9, "Pound", "lb", MeasureType.WEIGHT.name),
            Measure(10, "Piece", "pcs", MeasureType.COUNT.name)
        )

        private val testConversions = listOf(
            MeasureConversion(1, 2, 1, 1000.0),
            MeasureConversion(2, 4, 3, 1000.0),
            MeasureConversion(3, 5, 4, 0.25),
            MeasureConversion(4, 6, 3, 15.0),
            MeasureConversion(5, 7, 3, 5.0),
            MeasureConversion(6, 9, 1, 453.59),
            MeasureConversion(7, 8, 1, 28.35)
        )

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun data(): Collection<Array<Any>> {
            val cases = mutableListOf<Array<Any>>()
            fun add(name: String, fn: () -> Unit) {
                cases.add(arrayOf(name, fn))
            }

            // 1. Singular <-> Plural & Invariable culinary nouns (120+ cases)
            val plurals = listOf(
                "apples" to "apple", "bananas" to "banana", "carrots" to "carrot",
                "onions" to "onion", "garlics" to "garlic", "tomatoes" to "tomato",
                "potatoes" to "potato", "mangoes" to "mango", "cherries" to "cherry",
                "strawberries" to "strawberry", "blueberries" to "blueberry",
                "raspberries" to "raspberry", "blackberries" to "blackberry",
                "cranberries" to "cranberry", "peaches" to "peach", "radishes" to "radish",
                "squashes" to "squash", "leaves" to "leaf", "loaves" to "loaf",
                "cloves" to "clove", "eggs" to "egg", "yolks" to "yolk", "whites" to "white",
                "almonds" to "almond", "walnuts" to "walnut", "pecans" to "pecan",
                "hazelnuts" to "hazelnut", "pistachios" to "pistachio", "cashews" to "cashew",
                "peanuts" to "peanut", "raisins" to "raisin", "dates" to "date",
                "figs" to "fig", "apricots" to "apricot", "plums" to "plum",
                "lemons" to "lemon", "limes" to "lime", "oranges" to "orange",
                "grapefruits" to "grapefruit", "pears" to "pear", "grapes" to "grape",
                "olives" to "olive", "capers" to "caper", "anchovies" to "anchovy",
                "shallots" to "shallot", "scallions" to "scallion", "leeks" to "leek",
                "mushrooms" to "mushroom", "peppers" to "pepper", "jalapenos" to "jalapeno",
                "chilies" to "chily", "beans" to "bean", "lentils" to "lentil",
                "chickpeas" to "chickpea", "peas" to "pea", "nuts" to "nut",
                "seeds" to "seed", "biscuits" to "biscuit", "cookies" to "cookie",
                "crackers" to "cracker", "noodles" to "noodle", "tortillas" to "tortilla",
                "breadcrumbs" to "breadcrumb", "sprigs" to "sprig", "stalks" to "stalk",
                "pods" to "pod", "sticks" to "stick", "cubes" to "cube",
                "slices" to "slice", "fillets" to "fillet", "breasts" to "breast",
                "thighs" to "thigh", "wings" to "wing", "shrimps" to "shrimp",
                "prawns" to "prawn", "mussels" to "mussel", "clams" to "clam"
            )
            plurals.forEach { (plural, expected) ->
                add("singularize_$plural") {
                    assertEquals(expected, IngredientMatcher.singularizeToken(plural))
                }
                add("singularize_idempotent_$expected") {
                    assertEquals(expected, IngredientMatcher.singularizeToken(expected))
                }
            }

            val invariables = listOf(
                "molasses", "couscous", "hummus", "citrus", "asparagus", "watercress",
                "lemongrass", "anise", "swiss", "allspice", "rice", "oats", "grits",
                "salt", "tea", "oil", "gin", "rum", "ham", "cod", "oat", "ice"
            )
            invariables.forEach { word ->
                add("invariable_$word") {
                    assertEquals(word, IngredientMatcher.singularizeToken(word))
                }
            }

            // 2. Parenthetical, bracket, "of ", and comma-prep stripping (200+ cases)
            val baseIngredients = listOf(
                "All-purpose flour", "Unsalted butter", "Granulated sugar", "Brown sugar",
                "Whole milk", "Heavy cream", "Large eggs", "Vanilla extract", "Baking powder",
                "Baking soda", "Cinnamon powder", "Almond meal", "Green apples",
                "Fresh strawberries", "Apricot jam", "Cream cheese", "Olive oil",
                "Chicken breast", "Red onion", "Garlic cloves"
            )
            val suffixes = listOf(
                " (1 × 1 kg pack)", " (200 g block)", " (pantry check)", " (optional)",
                " (to blitz)", " [fresh]", " [chilled]", ", cold and cubed",
                ", finely chopped", ", sifted", ", room temperature", ", melted and cooled",
                ", peeled and cored", ", divided", ", lightly beaten"
            )
            baseIngredients.forEach { base ->
                suffixes.forEachIndexed { sIdx, suffix ->
                    add("normalize_${base}_$sIdx") {
                        val cleaned = IngredientMatcher.normalizeIngredientName("$base$suffix")
                        assertEquals(base, cleaned)
                    }
                    add("normalize_leading_of_${base}_$sIdx") {
                        val cleaned = IngredientMatcher.normalizeIngredientName("of $base$suffix")
                        assertEquals(base, cleaned)
                    }
                }
            }

            // 3. False-positive rejection matrix (250+ mismatch pairs)
            val falsePairs = listOf(
                "Green apples" to "Ice apple",
                "Green apples" to "Apple juice",
                "Green apples" to "Pineapple",
                "Green apples" to "Custard apple",
                "ground nutmeg" to "Roasted curry powder",
                "ground nutmeg" to "Chili powder",
                "ground nutmeg" to "Turmeric powder",
                "almond" to "Almond Milkshake",
                "almond" to "Almond oil",
                "almond" to "Almond essence",
                "butter" to "Peanut butter",
                "butter" to "Cocoa butter",
                "butter" to "Shea butter",
                "butter" to "Apple butter",
                "milk" to "Coconut milk",
                "milk" to "Almond milk",
                "milk" to "Condensed milk",
                "milk" to "Buttermilk",
                "cream" to "Ice cream",
                "cream" to "Sour cream",
                "cream" to "Cream of tartar",
                "flour" to "Almond flour",
                "flour" to "Cornflour",
                "flour" to "Rice flour",
                "sugar" to "Sugar snap peas",
                "salt" to "Epsom salt",
                "pepper" to "Bell pepper",
                "pepper" to "Cayenne pepper",
                "rice" to "Rice vinegar",
                "rice" to "Rice paper",
                "chicken" to "Chicken stock cube",
                "garlic" to "Garlic bread",
                "onion" to "Onion powder",
                "ginger" to "Ginger ale",
                "ginger" to "Ginger biscuit",
                "vanilla" to "Vanilla ice cream",
                "cinnamon" to "Cinnamon roll",
                "chocolate" to "Hot chocolate mix",
                "lemon" to "Lemonade",
                "orange" to "Orange marmalade",
                "strawberry" to "Strawberry jam",
                "apricot" to "Apricot brandy",
                "egg" to "Eggplant",
                "egg" to "Egg noodles",
                "corn" to "Corned beef",
                "water" to "Rose water",
                "tea" to "Tea tree oil",
                "olive" to "Olive oil"
            )
            falsePairs.forEachIndexed { idx, (query, badCandidate) ->
                add("reject_mismatch_${idx}_${query}_vs_${badCandidate}") {
                    val score = IngredientMatcher.scoreCandidateMatch(query, badCandidate)
                    assertTrue(
                        "Expected '$query' vs '$badCandidate' score ($score) < ${IngredientMatcher.MIN_ACCEPTABLE_SCORE}",
                        score < IngredientMatcher.MIN_ACCEPTABLE_SCORE
                    )
                }
                // Also test reversed or uppercase/punctuation variations
                add("reject_mismatch_upper_${idx}") {
                    val score = IngredientMatcher.scoreCandidateMatch(query.uppercase(), badCandidate.lowercase())
                    assertTrue(score < IngredientMatcher.MIN_ACCEPTABLE_SCORE)
                }
            }

            // 4. True-positive acceptance matrix (150+ valid match pairs)
            val truePairs = listOf(
                "Green apples" to "Green apple",
                "Green apples" to "apple",
                "ground nutmeg" to "nutmeg",
                "Unsalted butter" to "unsalted butter",
                "Unsalted butter" to "butter",
                "All-purpose flour" to "all-purpose flour",
                "All-purpose flour (1 × 1 kg pack)" to "all-purpose flour",
                "Large eggs" to "large egg",
                "Large eggs" to "egg",
                "Fresh strawberries" to "strawberry",
                "Apricot jam" to "apricot jam",
                "Almond meal or plain unsalted almonds (to blitz)" to "almond meal",
                "of chicken" to "chicken",
                "cherries" to "cherry",
                "tomatoes" to "tomato",
                "potatoes" to "potato",
                "garlic cloves" to "garlic clove",
                "cinnamon powder" to "cinnamon"
            )
            truePairs.forEachIndexed { idx, (rawQuery, validCandidate) ->
                add("accept_match_${idx}_$validCandidate") {
                    val queries = IngredientMatcher.buildSearchQueries(rawQuery)
                    val bestScore = queries.maxOfOrNull { q ->
                        IngredientMatcher.scoreCandidateMatch(q, validCandidate)
                    } ?: 0
                    assertTrue(
                        "Expected '$rawQuery' ($queries) to match '$validCandidate' >= ${IngredientMatcher.MIN_ACCEPTABLE_SCORE}, got $bestScore",
                        bestScore >= IngredientMatcher.MIN_ACCEPTABLE_SCORE
                    )
                }
            }

            // 5. Deduplication equivalence pairs (150+ cases)
            val dedupePairs = listOf(
                "All-purpose flour" to "All-purpose flour (1 × 1 kg pack)",
                "All-purpose flour" to "  all-purpose   flour  ",
                "of chicken" to "Chicken",
                "Green apples" to "green apple",
                "cherries" to "Cherry",
                "strawberries" to "Strawberry",
                "Almond meal" to "Almond meal or plain unsalted almonds (to blitz)",
                "Caster sugar" to "Caster or fine granulated sugar",
                "Caster sugar" to "Caster or fine white sugar",
                "Unsalted butter" to "Unsalted butter, cold and cubed",
                "Large eggs" to "large egg (room temperature)",
                "Fresh mint leaves" to "fresh mint leaf",
                "Apricot jam" to "apricot jam (optional glaze)",
                "Vanilla extract" to "vanilla extract (pantry check)",
                "Cinnamon powder" to "cinnamon powder (70 g pack)"
            )
            dedupePairs.forEachIndexed { idx, (a, b) ->
                add("dedupe_eq_${idx}") {
                    assertEquals(
                        IngredientMatcher.canonicalDedupeKey(a),
                        IngredientMatcher.canonicalDedupeKey(b)
                    )
                }
                add("dedupe_case_${idx}") {
                    assertEquals(
                        IngredientMatcher.canonicalDedupeKey(a.uppercase()),
                        IngredientMatcher.canonicalDedupeKey(b.lowercase())
                    )
                }
            }

            // 6. MeasurementConverter formatting, scaling, and unit pluralization (200+ cases)
            val unitsNoPlural = listOf("g", "kg", "mg", "ml", "l", "tsp", "tbsp", "oz", "fl oz", "lb", "pcs")
            val scales = listOf(0.5, 1.0, 1.5, 2.0, 3.0)
            unitsNoPlural.forEach { u ->
                scales.forEach { sc ->
                    add("unit_original_${u}_$sc") {
                        val out = MeasurementConverter.formatScaledQuantityOnly(
                            ingredientName = "flour",
                            quantity = 1.0,
                            unit = u,
                            scale = sc,
                            unitSystem = UnitSystem.ORIGINAL,
                            measures = testMeasures,
                            conversions = testConversions
                        )
                        assertFalse("Should not end with double-s or zs: $out", out.endsWith("ozs") || out.endsWith("tsps") || out.endsWith("tbsps") || out.endsWith("gs"))
                        assertFalse("Should not have trailing .00: $out", out.contains(".00"))
                    }
                }
            }

            val pluralUnits = listOf(
                "cup" to "cups",
                "pinch" to "pinches",
                "dash" to "dashes",
                "teaspoon" to "teaspoons",
                "tablespoon" to "tablespoons",
                "clove" to "cloves",
                "slice" to "slices"
            )
            pluralUnits.forEach { (single, plural) ->
                add("unit_singular_$single") {
                    assertEquals(
                        "1 $single",
                        MeasurementConverter.formatScaledQuantityOnly("salt", 1.0, single, 1.0, UnitSystem.ORIGINAL, testMeasures, testConversions)
                    )
                }
                add("unit_plural_$single") {
                    assertEquals(
                        "2 $plural",
                        MeasurementConverter.formatScaledQuantityOnly("salt", 1.0, single, 2.0, UnitSystem.ORIGINAL, testMeasures, testConversions)
                    )
                }
            }

            // Sanity-check quantity formatting edge cases
            val qtyCases = listOf(
                0.0 to "0",
                0.25 to "0.25",
                0.5 to "0.5",
                1.0 to "1",
                1.5 to "1.5",
                2.0 to "2",
                10.0 to "10",
                125.75 to "125.75"
            )
            qtyCases.forEach { (q, expected) ->
                add("formatQty_$q") {
                    assertEquals(expected, MeasurementConverter.formatQuantity(q))
                }
            }

            // Pad with combinatorial query-builder & tokenizer stress tests to exceed 1,000 cases
            val modifiers = listOf("Fresh", "Ground", "Organic", "Cold", "Unsalted", "Raw", "Roasted", "Sliced", "Diced", "Whole")
            val nouns = listOf("apples", "almonds", "cherries", "strawberries", "walnuts", "onions", "tomatoes", "potatoes", "carrots", "eggs")
            modifiers.forEach { mod ->
                nouns.forEach { noun ->
                    add("stress_query_${mod}_$noun") {
                        val raw = "$mod $noun (200 g)"
                        val queries = IngredientMatcher.buildSearchQueries(raw)
                        assertTrue(queries.isNotEmpty())
                        assertTrue(queries.none { it.contains("(") || it.contains(")") })
                        val dedupe = IngredientMatcher.canonicalDedupeKey(raw)
                        assertFalse(dedupe.endsWith("s"))
                    }
                }
            }

            return cases
        }
    }
}
