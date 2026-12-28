package com.seyone22.cook.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IngredientMatcherTest {

    @Test
    fun `green apples must reject ice apple and prefer green apple or apple`() {
        val iceAppleScore = IngredientMatcher.scoreCandidateMatch("Green apples", "Ice apple")
        val greenAppleScore = IngredientMatcher.scoreCandidateMatch("Green apples", "green apple")
        val appleScore = IngredientMatcher.scoreCandidateMatch("Green apples", "apple")

        assertTrue("Expected Ice apple score ($iceAppleScore) < threshold", iceAppleScore < IngredientMatcher.MIN_ACCEPTABLE_SCORE)
        assertEquals(100, greenAppleScore)
        assertTrue("Expected apple score ($appleScore) >= threshold", appleScore >= IngredientMatcher.MIN_ACCEPTABLE_SCORE)
    }

    @Test
    fun `ground nutmeg must reject roasted curry powder`() {
        val curryScore = IngredientMatcher.scoreCandidateMatch("ground nutmeg", "Roasted curry powder")
        val nutmegScore = IngredientMatcher.scoreCandidateMatch("ground nutmeg", "nutmeg")

        assertEquals(0, curryScore)
        assertTrue(nutmegScore >= IngredientMatcher.MIN_ACCEPTABLE_SCORE)
    }

    @Test
    fun `almond must reject almond milkshake`() {
        val shakeScore = IngredientMatcher.scoreCandidateMatch("almond", "Almond Milkshake")
        val almondScore = IngredientMatcher.scoreCandidateMatch("almond", "almonds")

        assertTrue("Expected Almond Milkshake ($shakeScore) < threshold", shakeScore < IngredientMatcher.MIN_ACCEPTABLE_SCORE)
        assertEquals(100, almondScore)
    }

    @Test
    fun `normalize strips parentheticals, leading of, and prep notes`() {
        assertEquals("All-purpose flour", IngredientMatcher.normalizeIngredientName("All-purpose flour (1 × 1 kg pack)"))
        assertEquals("chicken", IngredientMatcher.normalizeIngredientName("of chicken"))
        assertEquals("Unsalted butter", IngredientMatcher.normalizeIngredientName("Unsalted butter, cold and cubed"))
        assertEquals("Almond meal or plain unsalted almonds", IngredientMatcher.normalizeIngredientName("Almond meal or plain unsalted almonds (to blitz)"))
    }

    @Test
    fun `canonicalDedupeKey merges variants, plurals, and or-sugar alternatives`() {
        assertEquals(
            IngredientMatcher.canonicalDedupeKey("All-purpose flour"),
            IngredientMatcher.canonicalDedupeKey("All-purpose flour (1 × 1 kg pack)")
        )
        assertEquals(
            IngredientMatcher.canonicalDedupeKey("chicken"),
            IngredientMatcher.canonicalDedupeKey("of chicken")
        )
        assertEquals(
            IngredientMatcher.canonicalDedupeKey("Green apple"),
            IngredientMatcher.canonicalDedupeKey("Green apples")
        )
        assertEquals(
            IngredientMatcher.canonicalDedupeKey("cherry"),
            IngredientMatcher.canonicalDedupeKey("cherries")
        )
        assertEquals(
            IngredientMatcher.canonicalDedupeKey("Almond meal"),
            IngredientMatcher.canonicalDedupeKey("Almond meal or plain unsalted almonds (to blitz)")
        )
        assertEquals("caster sugar", IngredientMatcher.canonicalDedupeKey("Caster or fine granulated sugar"))
        assertEquals("caster sugar", IngredientMatcher.canonicalDedupeKey("Caster or fine white sugar"))
        assertEquals(
            "unsalted butter",
            IngredientMatcher.canonicalDedupeKey("Highland or Ambewela unsalted butter (1 × 200 g block)")
        )
        assertEquals("egg", IngredientMatcher.canonicalDedupeKey("large eggs"))
        assertEquals("egg", IngredientMatcher.canonicalDedupeKey("eggs"))
    }

    @Test
    fun `singularize preserves invariable food words`() {
        assertEquals("molasses", IngredientMatcher.singularizeToken("molasses"))
        assertEquals("hummus", IngredientMatcher.singularizeToken("hummus"))
        assertEquals("couscous", IngredientMatcher.singularizeToken("couscous"))
        assertEquals("strawberry", IngredientMatcher.singularizeToken("strawberries"))
        assertEquals("tomato", IngredientMatcher.singularizeToken("tomatoes"))
    }

    @Test
    fun `buildSearchQueries expands alternatives and singular forms`() {
        val almondQueries = IngredientMatcher.buildSearchQueries("Almond meal or plain unsalted almonds (to blitz)")
        assertTrue(almondQueries.contains("Almond meal"))
        assertTrue(almondQueries.contains("almond meal"))

        val appleQueries = IngredientMatcher.buildSearchQueries("Green apples")
        assertTrue(appleQueries.contains("green apple"))
        assertTrue(appleQueries.contains("apple"))

        val nutmegQueries = IngredientMatcher.buildSearchQueries("ground nutmeg")
        assertTrue(nutmegQueries.contains("ground nutmeg"))
        assertTrue(nutmegQueries.contains("nutmeg"))
    }
}
