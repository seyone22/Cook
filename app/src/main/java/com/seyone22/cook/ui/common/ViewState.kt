package com.seyone22.cook.ui.common

import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.IngredientImage
import com.seyone22.cook.data.model.IngredientProduct
import com.seyone22.cook.data.model.Instruction
import com.seyone22.cook.data.model.InstructionSection
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.MeasureConversion
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.RecipeImage
import com.seyone22.cook.data.model.RecipeIngredient
import com.seyone22.cook.data.model.RecipeTag
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.ShoppingListItem
import com.seyone22.cook.data.model.Tag

data class ViewState(
    val recipes: List<Recipe?> = emptyList(),
    val images: List<RecipeImage?> = emptyList(),
    val ingredientImages: List<IngredientImage?> = emptyList(),
    val instructions: List<Instruction?> = emptyList(),
    val instructionSections: List<InstructionSection?> = emptyList(),
    val recipeIngredients: List<RecipeIngredient?> = emptyList(),
    val measures: List<Measure?> = emptyList(),
    val conversions: List<MeasureConversion?> = emptyList(),
    val ingredients: List<Ingredient?> = emptyList(),
    val variants: List<IngredientProduct?> = emptyList(),
    val shoppingLists: List<ShoppingList?> = emptyList(),
    val shoppingListItems: List<ShoppingListItem?> = emptyList(),
    val tags: List<Tag?> = emptyList(),
    val recipeTags: List<RecipeTag?> = emptyList(),
)