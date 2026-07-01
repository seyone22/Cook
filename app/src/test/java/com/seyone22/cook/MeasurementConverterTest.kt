package com.seyone22.cook

import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.MeasureConversion
import com.seyone22.cook.data.model.MeasureType
import com.seyone22.cook.helper.MeasurementConverter
import org.junit.Assert.assertEquals
import org.junit.Test

class MeasurementConverterTest {

    private val testMeasures = listOf(
        Measure(id = 1, abbreviation = "g", name = "gram", type = MeasureType.WEIGHT.name),
        Measure(id = 2, abbreviation = "kg", name = "kilogram", type = MeasureType.WEIGHT.name),
        Measure(id = 3, abbreviation = "ml", name = "milliliter", type = MeasureType.VOLUME.name),
        Measure(id = 4, abbreviation = "l", name = "liter", type = MeasureType.VOLUME.name),
        Measure(id = 5, abbreviation = "tsp", name = "teaspoon", type = MeasureType.VOLUME.name),
        Measure(id = 6, abbreviation = "tbsp", name = "tablespoon", type = MeasureType.VOLUME.name),
        Measure(id = 7, abbreviation = "cup", name = "cup", type = MeasureType.VOLUME.name),
    )

    private val testConversions = listOf(
        MeasureConversion(fromUnitId = 2, toUnitId = 1, conversionFactor = 1000.0), // kg -> g
        MeasureConversion(fromUnitId = 1, toUnitId = 2, conversionFactor = 0.001),  // g -> kg
        MeasureConversion(fromUnitId = 4, toUnitId = 3, conversionFactor = 1000.0), // l -> ml
        MeasureConversion(fromUnitId = 3, toUnitId = 4, conversionFactor = 0.001),  // ml -> l
        MeasureConversion(fromUnitId = 5, toUnitId = 4, conversionFactor = 0.00492892), // tsp -> l
        MeasureConversion(fromUnitId = 6, toUnitId = 4, conversionFactor = 0.0147868),  // tbsp -> l
        MeasureConversion(fromUnitId = 7, toUnitId = 4, conversionFactor = 0.25),        // cup -> l
        MeasureConversion(fromUnitId = 4, toUnitId = 7, conversionFactor = 4.0),         // l -> cup
        MeasureConversion(fromUnitId = 4, toUnitId = 6, conversionFactor = 67.628),      // l -> tbsp
        MeasureConversion(fromUnitId = 4, toUnitId = 5, conversionFactor = 202.884),     // l -> tsp
    )

    @Test
    fun testWeightToWeightConversion() {
        // 1.5 kg -> 1500 g
        val output = MeasurementConverter.formatScaledIngredient(
            ingredientName = "flour",
            quantity = 1.5,
            unit = "kg",
            scale = 1.0,
            toMetric = true, // already metric, but verifies kg/g scaling
            measures = testMeasures,
            conversions = testConversions
        )
        assertEquals("1.50 kg flour", output)
    }

    @Test
    fun testVolumeToVolumeConversion() {
        // 1 cup -> 250 ml (using seeded cup -> l -> ml path: 1 cup = 0.25l = 250ml)
        val output = MeasurementConverter.formatScaledIngredient(
            ingredientName = "water",
            quantity = 1.0,
            unit = "cup",
            scale = 1.0,
            toMetric = true, // Water is liquid -> ML
            measures = testMeasures,
            conversions = testConversions
        )
        assertEquals("250 ml water", output)
    }

    @Test
    fun testVolumeToWeightSolidConversion() {
        // 1 cup flour -> Flour density is 0.5 g/ml -> 1 cup = 250ml -> 250 * 0.5 = 125g
        val output = MeasurementConverter.formatScaledIngredient(
            ingredientName = "flour",
            quantity = 1.0,
            unit = "cup",
            scale = 1.0,
            toMetric = true, // flour is dry/solid -> grams
            measures = testMeasures,
            conversions = testConversions
        )
        assertEquals("125 g flour", output)
    }

    @Test
    fun testVolumeToWeightSugarConversion() {
        // 1 cup sugar -> Sugar density is 0.85 g/ml -> 1 cup = 250ml -> 250 * 0.85 = 212.5g
        val output = MeasurementConverter.formatScaledIngredient(
            ingredientName = "sugar",
            quantity = 1.0,
            unit = "cup",
            scale = 1.0,
            toMetric = true, // sugar is dry/solid -> grams
            measures = testMeasures,
            conversions = testConversions
        )
        assertEquals("212.50 g sugar", output)
    }

    @Test
    fun testMetricToImperialVolumeConversion() {
        // 500 ml water -> 2 cups
        val output = MeasurementConverter.formatScaledIngredient(
            ingredientName = "water",
            quantity = 500.0,
            unit = "ml",
            scale = 1.0,
            toMetric = false, // convert to imperial
            measures = testMeasures,
            conversions = testConversions
        )
        assertEquals("2 cups water", output)
    }

    @Test
    fun testMetricToImperialWeightConversion() {
        // 250g flour -> converted back to cups since it's solid: 250g / 0.5 = 500ml -> 2 cups
        val output = MeasurementConverter.formatScaledIngredient(
            ingredientName = "flour",
            quantity = 250.0,
            unit = "g",
            scale = 1.0,
            toMetric = false,
            measures = testMeasures,
            conversions = testConversions
        )
        assertEquals("2 cups flour", output)
    }

    @Test
    fun testAutoScaleImperialVolume() {
        // 3 tsp -> 1 tbsp
        val output = MeasurementConverter.formatScaledIngredient(
            ingredientName = "honey",
            quantity = 3.0,
            unit = "tsp",
            scale = 1.0,
            toMetric = false,
            measures = testMeasures,
            conversions = testConversions
        )
        assertEquals("1 tbsp honey", output)
    }
}
