package com.seyone22.cook.helper

import java.util.regex.Pattern

data class TimerMatch(
    val range: IntRange,
    val text: String,
    val durationSeconds: Long
)

object TimerParser {
    private val timePattern = Pattern.compile(
        "\\b(?:(\\d+(?:\\.\\d+)?)\\s*(?:-|to)\\s*)?(\\d+(?:\\.\\d+)?)\\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)\\b",
        Pattern.CASE_INSENSITIVE
    )

    private val separatorPattern = Pattern.compile(
        "^\\s*(?:and|&|,)?\\s*$",
        Pattern.CASE_INSENSITIVE
    )

    fun parseTimers(text: String): List<TimerMatch> {
        val matches = mutableListOf<TimerMatch>()
        val matcher = timePattern.matcher(text)

        while (matcher.find()) {
            val fullMatchText = matcher.group()
            val start = matcher.start()
            val end = matcher.end()

            // group(2) contains the upper bound or the single quantity
            val quantityStr = matcher.group(2)
            val unitStr = matcher.group(3)

            if (quantityStr != null && unitStr != null) {
                val seconds = parseToSeconds(quantityStr, unitStr)
                if (seconds > 0) {
                    matches.add(TimerMatch(start until end, fullMatchText, seconds))
                }
            }
        }

        // Merge adjacent compatible matches (e.g. "1 hour and 30 minutes")
        val merged = mutableListOf<TimerMatch>()
        var i = 0
        while (i < matches.size) {
            var current = matches[i]
            while (i + 1 < matches.size) {
                val next = matches[i + 1]
                val gapStart = current.range.last + 1
                val gapEnd = next.range.first
                if (gapStart <= gapEnd) {
                    val gapText = text.substring(gapStart, gapEnd)
                    if (separatorPattern.matcher(gapText).matches()) {
                        val currentUnit = getUnitType(current.text)
                        val nextUnit = getUnitType(next.text)
                        // Only merge if different units (e.g., hours and minutes, or minutes and seconds)
                        if (currentUnit != null && nextUnit != null && currentUnit != nextUnit) {
                            current = TimerMatch(
                                range = current.range.first until next.range.last + 1,
                                text = text.substring(current.range.first, next.range.last + 1),
                                durationSeconds = current.durationSeconds + next.durationSeconds
                            )
                            i++
                            continue
                        }
                    }
                }
                break
            }
            merged.add(current)
            i++
        }

        return merged
    }

    private fun getUnitType(matchText: String): String? {
        val lowercase = matchText.lowercase()
        return when {
            lowercase.contains("hour") || lowercase.contains("hr") || lowercase.endsWith("h") -> "hour"
            lowercase.contains("min") || lowercase.endsWith("m") -> "minute"
            lowercase.contains("sec") || lowercase.endsWith("s") -> "second"
            else -> null
        }
    }

    private fun parseToSeconds(quantityStr: String, unitStr: String): Long {
        val amount = quantityStr.toDoubleOrNull() ?: return 0L
        val multiplier = when (unitStr.lowercase()) {
            "h", "hr", "hrs", "hour", "hours" -> 3600.0
            "m", "min", "mins", "minute", "minutes" -> 60.0
            "s", "sec", "secs", "second", "seconds" -> 1.0
            else -> 0.0
        }
        return (amount * multiplier).toLong()
    }
}
