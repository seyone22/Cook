package com.seyone22.cook.ui.screen.home.composables

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.IngredientProduct
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.helper.MeasurementConverter
import com.seyone22.cook.helper.UnitSystem
import com.seyone22.cook.ui.screen.ingredients.detail.IngredientDetailDestination

@Composable
fun IngredientsList(
    navController: NavController,
    list: List<RecipeIngredient>,
    measures: List<Measure>,
    conversions: List<com.seyone22.cook.data.model.MeasureConversion>,
    ingredients: List<Ingredient>,
    variants: List<IngredientProduct?>,
    scaleFactor: Double,
    serves: Int,
    modifier: Modifier = Modifier,
    ingredientPrices: Map<String, Double>,
    toMetric: Boolean = false
) {
    var qtySelected by remember { mutableStateOf(true) }
    var unitSystem by remember {
        mutableStateOf(if (toMetric) UnitSystem.METRIC else UnitSystem.ORIGINAL)
    }

    Column(modifier = modifier.padding(bottom = 16.dp)) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = {
                    val entries = UnitSystem.entries
                    unitSystem = entries[(unitSystem.ordinal + 1) % entries.size]
                },
                label = { Text("Units: ${unitSystem.label}") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = "Switch unit system",
                        modifier = Modifier.size(18.dp)
                    )
                }
            )

            IconButton(onClick = { qtySelected = !qtySelected }) {
                Icon(
                    imageVector = Icons.Default.AttachMoney,
                    contentDescription = "Toggle price / quantity",
                    modifier = Modifier.size(20.dp),
                    tint = if (!qtySelected) MaterialTheme.colorScheme.primary else Color.Gray
                )
            }
        }

        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            elevation = CardDefaults.elevatedCardElevation(4.dp)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                list.forEach { recipeIngredient ->

                    val checked = remember(recipeIngredient.id) {
                        mutableStateOf(false)
                    }

                    val rawQuantity = recipeIngredient.quantity
                    val formattedQtyStr = MeasurementConverter.formatScaledQuantityOnly(
                        ingredientName = recipeIngredient.name,
                        quantity = rawQuantity,
                        unit = recipeIngredient.unit,
                        scale = scaleFactor,
                        unitSystem = unitSystem,
                        measures = measures,
                        conversions = conversions
                    )

                    val basePrice = ingredientPrices[recipeIngredient.id.toString()]
                        ?: ingredientPrices[recipeIngredient.foodDbId]
                        ?: 0.0
                    val price = basePrice * scaleFactor

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            modifier = Modifier
                                .size(32.dp)
                                .padding(end = 8.dp),
                            enabled = true,
                            checked = checked.value,
                            onCheckedChange = { checked.value = !checked.value }
                        )

                        Row(
                            modifier = Modifier
                                .weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .clickable {
                                        navController.navigate("${IngredientDetailDestination.route}/${recipeIngredient.ingredientId}")
                                    },
                                text = recipeIngredient.name,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    textDecoration = if (checked.value) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                color = if (checked.value) MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = 0.5f
                                )
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            val color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)

                            Spacer(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(1.dp)
                                    .drawBehind {
                                        val strokeWidth = 2f
                                        val dash = 2f
                                        val gap = 8f
                                        val y = 0f
                                        drawLine(
                                            color = color,
                                            start = androidx.compose.ui.geometry.Offset(0f, y),
                                            end = androidx.compose.ui.geometry.Offset(size.width, y),
                                            strokeWidth = strokeWidth,
                                            cap = StrokeCap.Round,
                                            pathEffect = PathEffect.dashPathEffect(
                                                floatArrayOf(dash, gap), 0f
                                            )
                                        )
                                    }
                            )
                        }

                        // Quantity / Price
                        Text(
                            modifier = Modifier
                                .padding(start = 8.dp, end = 4.dp)
                                .wrapContentWidth()
                                .align(Alignment.CenterVertically),
                            text = if (qtySelected) {
                                formattedQtyStr
                            } else {
                                if (price > 0.0) "Rs. ${String.format("%.2f", price)}" else "—"
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
