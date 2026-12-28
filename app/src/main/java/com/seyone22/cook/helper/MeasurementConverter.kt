package com.seyone22.cook.helper

import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.MeasureConversion
import com.seyone22.cook.data.model.MeasureType

enum class UnitSystem(val label: String) {
    ORIGINAL("Original"),
    METRIC("Metric"),
    IMPERIAL("Imperial")
}

object MeasurementConverter {

    fun formatQuantity(value: Double): String {
        if (value % 1.0 == 0.0) return value.toInt().toString()
        val formatted = String.format(java.util.Locale.US, "%.2f", value)
        return formatted.trimEnd('0').trimEnd('.')
    }

    fun formatScaledQuantityOnly(
        ingredientName: String,
        quantity: Double,
        unit: String,
        scale: Double,
        unitSystem: UnitSystem,
        measures: List<Measure>,
        conversions: List<MeasureConversion>
    ): String {
        val scaledQuantity = quantity * scale
        if (scaledQuantity <= 0.0) {
            val formattedQty = formatQuantity(scaledQuantity)
            return "$formattedQty ${pluralize(unit, scaledQuantity)}".trim()
        }

        if (unitSystem == UnitSystem.ORIGINAL) {
            val displayQty = formatQuantity(scaledQuantity)
            return "$displayQty ${pluralize(unit, scaledQuantity)}".trim()
        }

        val toMetric = unitSystem == UnitSystem.METRIC
        val converted = convert(scaledQuantity, unit, toMetric, ingredientName, measures, conversions)
        val displayQty = formatQuantity(converted.first)
        return "$displayQty ${pluralize(converted.second, converted.first)}".trim()
    }

    fun formatScaledQuantityOnly(
        ingredientName: String,
        quantity: Double,
        unit: String,
        scale: Double,
        toMetric: Boolean,
        measures: List<Measure>,
        conversions: List<MeasureConversion>
    ): String {
        return formatScaledQuantityOnly(
            ingredientName = ingredientName,
            quantity = quantity,
            unit = unit,
            scale = scale,
            unitSystem = if (toMetric) UnitSystem.METRIC else UnitSystem.IMPERIAL,
            measures = measures,
            conversions = conversions
        )
    }

    fun formatScaledIngredient(
        ingredientName: String,
        quantity: Double,
        unit: String,
        scale: Double,
        toMetric: Boolean,
        measures: List<Measure>,
        conversions: List<MeasureConversion>
    ): String {
        val qtyOnly = formatScaledQuantityOnly(ingredientName, quantity, unit, scale, toMetric, measures, conversions)
        return "$qtyOnly $ingredientName".trim()
    }

    private fun pluralize(unit: String, value: Double): String {
        val trimmed = unit.trim()
        if (trimmed.isBlank() || value <= 1.0) return trimmed
        val clean = trimmed.lowercase()
        return when (clean) {
            "cup" -> "cups"
            "teaspoon" -> "teaspoons"
            "tablespoon" -> "tablespoons"
            "ounce" -> "ounces"
            "pound" -> "pounds"
            "pc" -> "pcs"
            "pinch" -> "pinches"
            "dash" -> "dashes"
            "inch" -> "inches"
            "box" -> "boxes"
            "tbsp", "tsp", "g", "kg", "mg", "ml", "l", "oz", "fl oz", "fl. oz", "pcs", "lb" -> trimmed
            else -> if (clean.endsWith("s")) trimmed else "${trimmed}s"
        }
    }

    private fun convert(
        value: Double,
        fromUnit: String,
        toMetric: Boolean,
        ingredientName: String,
        measures: List<Measure>,
        conversions: List<MeasureConversion>
    ): Pair<Double, String> {
        val fromMeasure = findMeasure(fromUnit, measures) ?: return Pair(value, fromUnit)
        val isFromMetric = isMetricUnit(fromMeasure.abbreviation)

        // If the unit is already in the preferred system, no system change is needed.
        // We only perform auto-scaling of units (e.g. 1000g -> 1kg or 3 tsp -> 1 tbsp) if applicable.
        if (toMetric == isFromMetric) {
            val autoScaled = autoScale(value, fromMeasure, measures, conversions)
            return Pair(autoScaled.first, autoScaled.second.abbreviation)
        }

        // Cross-system conversion
        val density = getDensityFor(ingredientName) // g/ml
        val isSolid = isSolidIngredient(ingredientName)

        if (toMetric) {
            // Imperial -> Metric
            if (fromMeasure.type == MeasureType.WEIGHT.name) {
                // Weight (Imperial e.g. oz/lb) -> Weight (Metric e.g. g)
                val inGrams = convertToUnit(value, fromMeasure, "g", measures, conversions)
                if (inGrams >= 0.0) {
                    val targetMeasure = findMeasure("g", measures) ?: return Pair(inGrams, "g")
                    val autoScaled = autoScale(inGrams, targetMeasure, measures, conversions)
                    return Pair(autoScaled.first, autoScaled.second.abbreviation)
                }
            } else {
                // Volume (Imperial e.g. cup/tsp/tbsp) -> Metric (g or ml)
                // 1. Convert to base volume unit (liter, then milliliters)
                val inLiters = convertToUnit(value, fromMeasure, "l", measures, conversions)
                if (inLiters >= 0.0) {
                    val inMl = inLiters * 1000.0
                    return if (isSolid) {
                        // Volume (ml) -> Weight (g): mass = volume * density
                        val inGrams = inMl * density
                        val targetMeasure = findMeasure("g", measures) ?: return Pair(inGrams, "g")
                        val autoScaled = autoScale(inGrams, targetMeasure, measures, conversions)
                        Pair(autoScaled.first, autoScaled.second.abbreviation)
                    } else {
                        // Volume (ml) -> Volume (ml)
                        val targetMeasure = findMeasure("ml", measures) ?: return Pair(inMl, "ml")
                        val autoScaled = autoScale(inMl, targetMeasure, measures, conversions)
                        Pair(autoScaled.first, autoScaled.second.abbreviation)
                    }
                }
            }
        } else {
            // Metric -> Imperial
            if (fromMeasure.type == MeasureType.WEIGHT.name) {
                // Weight (Metric e.g. g/kg) -> Imperial (Weight or Volume?)
                // Usually grams -> ounces/pounds (weight), but for solids, volume is common in imperial (grams -> cups).
                // Let's support converting grams to cups if it's solid, else to ounces/pounds.
                val inGrams = if (fromMeasure.abbreviation == "kg") value * 1000.0 else value
                if (isSolid) {
                    // Weight (g) -> Volume (ml): volume = mass / density
                    val inMl = inGrams / density
                    // Convert ml (base l * 0.001) to imperial volume (cups, tbsp, tsp)
                    val inLiters = inMl * 0.001
                    val litMeasure = findMeasure("l", measures)
                    if (litMeasure != null) {
                        val inCups = convertToUnit(inLiters, litMeasure, "cup", measures, conversions)
                        if (inCups >= 0.0) {
                            val targetMeasure = findMeasure("cup", measures) ?: return Pair(inCups, "cup")
                            val autoScaled = autoScale(inCups, targetMeasure, measures, conversions)
                            return Pair(autoScaled.first, autoScaled.second.abbreviation)
                        }
                    }
                }
                // Fallback/Liquid: Weight -> Imperial Weight (oz)
                // g -> oz conversion using standard factor
                val inOz = inGrams / 28.35
                return Pair(inOz, "oz")
            } else {
                // Volume (Metric e.g. ml/l) -> Imperial Volume (cup/tbsp/tsp)
                val inLiters = if (fromMeasure.abbreviation == "ml") value * 0.001 else value
                val litMeasure = findMeasure("l", measures)
                if (litMeasure != null) {
                    val inCups = convertToUnit(inLiters, litMeasure, "cup", measures, conversions)
                    if (inCups >= 0.0) {
                        val targetMeasure = findMeasure("cup", measures) ?: return Pair(inCups, "cup")
                        val autoScaled = autoScale(inCups, targetMeasure, measures, conversions)
                        return Pair(autoScaled.first, autoScaled.second.abbreviation)
                    }
                }
            }
        }

        return Pair(value, fromUnit)
    }

    private fun autoScale(
        value: Double,
        measure: Measure,
        measures: List<Measure>,
        conversions: List<MeasureConversion>
    ): Pair<Double, Measure> {
        val cleanUnit = measure.abbreviation.lowercase()
        return when {
            cleanUnit == "g" && value >= 1000.0 -> {
                val target = findMeasure("kg", measures) ?: measure
                Pair(value / 1000.0, target)
            }
            cleanUnit == "kg" && value < 1.0 -> {
                val target = findMeasure("g", measures) ?: measure
                Pair(value * 1000.0, target)
            }
            cleanUnit == "ml" && value >= 1000.0 -> {
                val target = findMeasure("l", measures) ?: measure
                Pair(value / 1000.0, target)
            }
            cleanUnit == "l" && value < 0.1 -> {
                val target = findMeasure("ml", measures) ?: measure
                Pair(value * 1000.0, target)
            }
            // Imperial Volume auto-scaling (tsp -> tbsp -> cup)
            cleanUnit == "tsp" && value >= 3.0 -> {
                val target = findMeasure("tbsp", measures) ?: measure
                val inTbsp = value / 3.0
                if (inTbsp >= 4.0) {
                    val cupTarget = findMeasure("cup", measures) ?: target
                    Pair(inTbsp / 16.0, cupTarget) // 1 cup = 16 tbsp
                } else {
                    Pair(inTbsp, target)
                }
            }
            cleanUnit == "tbsp" && value >= 16.0 -> {
                val target = findMeasure("cup", measures) ?: measure
                Pair(value / 16.0, target)
            }
            cleanUnit == "tbsp" && value < 1.0 -> {
                val target = findMeasure("tsp", measures) ?: measure
                Pair(value * 3.0, target)
            }
            cleanUnit == "cup" && value < 0.0625 -> { // less than 1 tbsp (1/16 cup)
                val target = findMeasure("tsp", measures) ?: measure
                Pair(value * 48.0, target) // 1 cup = 48 tsp
            }
            cleanUnit == "cup" && value < 0.25 -> { // less than 1/4 cup
                val target = findMeasure("tbsp", measures) ?: measure
                Pair(value * 16.0, target) // 1 cup = 16 tbsp
            }
            else -> Pair(value, measure)
        }
    }

    private fun convertToUnit(
        value: Double,
        fromMeasure: Measure,
        toUnitAbbr: String,
        measures: List<Measure>,
        conversions: List<MeasureConversion>
    ): Double {
        val toMeasure = findMeasure(toUnitAbbr, measures) ?: return -1.0
        if (fromMeasure.id == toMeasure.id) return value

        // Direct conversion
        val direct = conversions.find { it.fromUnitId == fromMeasure.id && it.toUnitId == toMeasure.id }
        if (direct != null) return value * direct.conversionFactor

        // Inverse conversion
        val inverse = conversions.find { it.fromUnitId == toMeasure.id && it.toUnitId == fromMeasure.id }
        if (inverse != null && inverse.conversionFactor != 0.0) {
            return value / inverse.conversionFactor
        }

        // Two-step path (e.g. cup -> l -> ml)
        for (conv1 in conversions.filter { it.fromUnitId == fromMeasure.id }) {
            val conv2 = conversions.find { it.fromUnitId == conv1.toUnitId && it.toUnitId == toMeasure.id }
            if (conv2 != null) {
                return value * conv1.conversionFactor * conv2.conversionFactor
            }
            val conv2Inv = conversions.find { it.fromUnitId == toMeasure.id && it.toUnitId == conv1.toUnitId }
            if (conv2Inv != null && conv2Inv.conversionFactor != 0.0) {
                return value * conv1.conversionFactor * (1.0 / conv2Inv.conversionFactor)
            }
        }

        // Fallback hardcoded conversions for safety if database entries are missing
        return when {
            fromMeasure.abbreviation == "cup" && toUnitAbbr == "l" -> value * 0.24
            fromMeasure.abbreviation == "cup" && toUnitAbbr == "ml" -> value * 240.0
            fromMeasure.abbreviation == "tsp" && toUnitAbbr == "ml" -> value * 5.0
            fromMeasure.abbreviation == "tbsp" && toUnitAbbr == "ml" -> value * 15.0
            fromMeasure.abbreviation == "lb" && toUnitAbbr == "g" -> value * 453.59
            fromMeasure.abbreviation == "oz" && toUnitAbbr == "g" -> value * 28.35
            fromMeasure.abbreviation == "l" && toUnitAbbr == "cup" -> value * 4.16
            fromMeasure.abbreviation == "ml" && toUnitAbbr == "cup" -> value / 240.0
            fromMeasure.abbreviation == "g" && toUnitAbbr == "oz" -> value / 28.35
            fromMeasure.abbreviation == "g" && toUnitAbbr == "lb" -> value / 453.59
            else -> -1.0
        }
    }

    private fun findMeasure(unitStr: String, measures: List<Measure>): Measure? {
        val raw = unitStr.trim().lowercase()
        val clean = when (raw) {
            "grams", "gram" -> "g"
            "kilograms", "kilogram" -> "kg"
            "milliliters", "milliliter", "millilitres", "millilitre" -> "ml"
            "liters", "liter", "litres", "litre" -> "l"
            "tablespoons", "tablespoon" -> "tbsp"
            "teaspoons", "teaspoon" -> "tsp"
            "ounces", "ounce" -> "oz"
            "pounds", "pound", "lbs" -> "lb"
            else -> raw
        }
        return measures.find {
            it.name.lowercase() == clean ||
            it.abbreviation.lowercase() == clean ||
            it.name.lowercase() + "s" == clean ||
            it.abbreviation.lowercase() + "s" == clean ||
            it.name.lowercase() == raw ||
            it.abbreviation.lowercase() == raw
        }
    }

    private fun isMetricUnit(abbr: String): Boolean {
        val clean = abbr.lowercase()
        return clean == "g" || clean == "kg" || clean == "ml" || clean == "l" || clean == "gram" || clean == "grams" || clean == "milliliter" || clean == "milliliters" || clean == "liter" || clean == "liters"
    }

    private fun isSolidIngredient(name: String): Boolean {
        val clean = name.lowercase()
        // Dry/solid ingredients that are usually weighed in metric recipes
        return clean.contains("flour") || clean.contains("sugar") || clean.contains("salt") ||
                clean.contains("powder") || clean.contains("soda") || clean.contains("butter") ||
                clean.contains("chocolate") || clean.contains("chip") || clean.contains("raisin") ||
                clean.contains("nut") || clean.contains("yeast") || clean.contains("starch") ||
                clean.contains("oat") || clean.contains("rice") || clean.contains("spice")
    }

    private fun getDensityFor(ingredientName: String): Double {
        val clean = ingredientName.lowercase()
        return when {
            clean.contains("flour") || clean.contains("cocoa") || clean.contains("starch") || clean.contains("powder") -> 0.5
            clean.contains("sugar") || clean.contains("salt") || clean.contains("rice") -> 0.85
            clean.contains("butter") || clean.contains("oil") || clean.contains("margarine") || clean.contains("shortening") -> 0.92
            clean.contains("honey") || clean.contains("syrup") || clean.contains("molasses") -> 1.4
            else -> 1.0
        }
    }
}