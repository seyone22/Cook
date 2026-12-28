package com.seyone22.cook.ui.screen.crud.recipe.composables

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.RecipeIngredientDetails
import java.util.UUID

@Composable
fun RecipeFormIngredientSection(
    recipeIngredients: List<RecipeIngredientDetails>,
    allMeasures: List<Measure?>,
    onAddRecipeIngredient: (RecipeIngredientDetails) -> Unit,
    onUpdateRecipeIngredient: (Int, RecipeIngredientDetails) -> Unit,
    onRemoveRecipeIngredient: (RecipeIngredientDetails) -> Unit,
    onTriggerIngredientSearch: (Int, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Section Header
        Text(
            text = "Ingredients",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        // List of Cards
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            recipeIngredients.forEachIndexed { index, recipeIngredient ->
                IngredientInputCard(
                    ingredient = recipeIngredient,
                    allMeasures = allMeasures,
                    onUpdate = { updated -> onUpdateRecipeIngredient(index, updated) },
                    onRemove = { onRemoveRecipeIngredient(recipeIngredient) },
                    onSearchClick = { onTriggerIngredientSearch(index, recipeIngredient.name) }
                )
            }
        }

        // Add Button
        FilledTonalButton(
            onClick = {
                onAddRecipeIngredient(
                    RecipeIngredientDetails(
                        recipeId = UUID.randomUUID(),
                        ingredientId = UUID.randomUUID(),
                        foodDbId = "", name = "", quantity = "", unit = "", notes = null
                    )
                )
            }, modifier = Modifier.fillMaxWidth(), contentPadding = ButtonDefaults.ContentPadding
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.padding(end = 8.dp)
            )
            Text("Add Ingredient")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IngredientInputCard(
    ingredient: RecipeIngredientDetails,
    allMeasures: List<Measure?>,
    onUpdate: (RecipeIngredientDetails) -> Unit,
    onRemove: () -> Unit,
    onSearchClick: () -> Unit
) {
    var isExpanded by remember { mutableStateOf(ingredient.name.isBlank()) }
    val isLinked = !ingredient.foodDbId.isNullOrBlank()

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isExpanded) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Collapsed view (Header)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val displayQty = ingredient.quantity.trim()
                    val displayUnit = ingredient.unit.trim()
                    val qtyUnitText = if (displayQty.isNotEmpty() || displayUnit.isNotEmpty()) {
                        "($displayQty $displayUnit)"
                    } else ""
                    
                    Text(
                        text = if (ingredient.name.isBlank()) "New Ingredient" else "${ingredient.name} $qtyUnitText",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (ingredient.name.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface
                    )
                    
                    Spacer(modifier = Modifier.height(4.dp))
                    
                    // Link status chip
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isLinked) Icons.Default.Link else Icons.Default.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (isLinked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = if (isLinked) "Linked to Food DB" else "Provisional",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isLinked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                    if (!ingredient.notes.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = ingredient.notes!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Collapsed Action Buttons
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onSearchClick) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search Database",
                            tint = if (isLinked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { isExpanded = !isExpanded }) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.Check else Icons.Default.Edit,
                            contentDescription = if (isExpanded) "Collapse" else "Edit details"
                        )
                    }
                    IconButton(onClick = onRemove) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Remove",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Expanded input fields
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
                    
                    // Name Field
                    OutlinedTextField(
                        value = ingredient.name,
                        onValueChange = { onUpdate(ingredient.copy(name = it)) },
                        label = { Text("Ingredient Name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Quantity
                        OutlinedTextField(
                            value = ingredient.quantity,
                            onValueChange = { onUpdate(ingredient.copy(quantity = it)) },
                            label = { Text("Qty") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Next
                            )
                        )

                        // Unit Autocomplete Dropdown
                        var unitExpanded by remember { mutableStateOf(false) }

                        ExposedDropdownMenuBox(
                            expanded = unitExpanded,
                            onExpandedChange = { unitExpanded = !unitExpanded },
                            modifier = Modifier.weight(1.2f)
                        ) {
                            OutlinedTextField(
                                value = ingredient.unit,
                                onValueChange = {
                                    onUpdate(ingredient.copy(unit = it))
                                    unitExpanded = true
                                },
                                label = { Text("Unit") },
                                modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryEditable, true),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                            )

                            if (unitExpanded) {
                                val filteredUnits = allMeasures.filter {
                                    it?.abbreviation?.contains(ingredient.unit, ignoreCase = true) == true ||
                                    it?.name?.contains(ingredient.unit, ignoreCase = true) == true
                                }

                                if (filteredUnits.isNotEmpty()) {
                                    ExposedDropdownMenu(
                                        expanded = unitExpanded,
                                        onDismissRequest = { unitExpanded = false }
                                    ) {
                                        filteredUnits.forEach { measure ->
                                            measure?.let {
                                                DropdownMenuItem(
                                                    text = { Text(it.abbreviation) },
                                                    onClick = {
                                                        onUpdate(ingredient.copy(unit = it.abbreviation))
                                                        unitExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Notes Field
                    OutlinedTextField(
                        value = ingredient.notes ?: "",
                        onValueChange = { onUpdate(ingredient.copy(notes = it.ifBlank { null })) },
                        label = { Text("Notes (e.g. finely chopped, room temp)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done
                        )
                    )
                    
                    // Done Button
                    Button(
                        onClick = { isExpanded = false },
                        modifier = Modifier.align(Alignment.End),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Done")
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 400)
@Composable
fun RecipeFormIngredientSectionPreview() {
    val mockMeasures = listOf(
        Measure(id = 1, name = "Kilogram", abbreviation = "kg", type = ""),
        Measure(id = 2, name = "Gram", abbreviation = "g", ""),
        Measure(id = 3, name = "Cup", abbreviation = "cup", ""),
        Measure(id = 4, name = "Tablespoon", abbreviation = "tbsp", ""),
        Measure(id = 5, name = "Teaspoon", abbreviation = "tsp", "")
    )

    val mockIngredients = listOf(
        RecipeIngredientDetails(
            recipeId = UUID.randomUUID(),
            ingredientId = UUID.randomUUID(),
            foodDbId = "123",
            name = "Flour",
            quantity = "2",
            unit = "cup",
            notes = "sifted"
        ),
        RecipeIngredientDetails(
            recipeId = UUID.randomUUID(),
            ingredientId = UUID.randomUUID(),
            foodDbId = "",
            name = "Sugar",
            quantity = "100",
            unit = "g",
            notes = null
        )
    )

    Surface {
        RecipeFormIngredientSection(
            recipeIngredients = mockIngredients,
            allMeasures = mockMeasures,
            onAddRecipeIngredient = {},
            onUpdateRecipeIngredient = { _, _ -> },
            onRemoveRecipeIngredient = {},
            onTriggerIngredientSearch = { _, _ -> }
        )
    }
}