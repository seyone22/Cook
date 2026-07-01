package com.seyone22.cook

import com.seyone22.cook.helper.TimerParser
import org.junit.Assert.assertEquals
import org.junit.Test

class TimerParserTest {

    @Test
    fun testSingleDurations() {
        val text = "Bake the cake for 20 minutes and let it cool."
        val matches = TimerParser.parseTimers(text)
        assertEquals(1, matches.size)
        assertEquals("20 minutes", matches[0].text)
        assertEquals(1200L, matches[0].durationSeconds)
    }

    @Test
    fun testDecimalDurations() {
        val text = "Roast the chicken for 1.5 hours."
        val matches = TimerParser.parseTimers(text)
        assertEquals(1, matches.size)
        assertEquals("1.5 hours", matches[0].text)
        assertEquals(5400L, matches[0].durationSeconds)
    }

    @Test
    fun testRanges() {
        val text = "Simmer for 10-15 minutes until thickened."
        val matches = TimerParser.parseTimers(text)
        assertEquals(1, matches.size)
        assertEquals("10-15 minutes", matches[0].text)
        assertEquals(900L, matches[0].durationSeconds) // Upper bound 15 mins -> 900s
    }

    @Test
    fun testSeconds() {
        val text = "Whisk vigorously for 45 seconds."
        val matches = TimerParser.parseTimers(text)
        assertEquals(1, matches.size)
        assertEquals("45 seconds", matches[0].text)
        assertEquals(45L, matches[0].durationSeconds)
    }

    @Test
    fun testCompoundDurations() {
        val text = "Slow cook the stew for 1 hour and 30 minutes."
        val matches = TimerParser.parseTimers(text)
        assertEquals(1, matches.size)
        assertEquals("1 hour and 30 minutes", matches[0].text)
        assertEquals(5400L, matches[0].durationSeconds) // 1h (3600) + 30m (1800) = 5400s
    }

    @Test
    fun testCompoundDurationsWithComma() {
        val text = "Micro-cook for 2 minutes, 15 seconds."
        val matches = TimerParser.parseTimers(text)
        assertEquals(1, matches.size)
        assertEquals("2 minutes, 15 seconds", matches[0].text)
        assertEquals(135L, matches[0].durationSeconds) // 2m (120) + 15s = 135s
    }

    @Test
    fun testNoMatches() {
        val text = "Add 100 grams of flour and 2 teaspoons of sugar."
        val matches = TimerParser.parseTimers(text)
        assertEquals(0, matches.size)
    }
}
