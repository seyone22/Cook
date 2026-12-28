package com.seyone22.cook.ui.screen.ingredients

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.seyone22.cook.ui.AppViewModelProvider
import com.seyone22.cook.ui.navigation.NavigationDestination
import com.seyone22.cook.ui.screen.ingredients.composables.IngredientListItem
import com.seyone22.cook.ui.screen.ingredients.detail.IngredientDetailDestination

object IngredientsDestination : NavigationDestination {
    override val route = "Ingredients"
    override val titleRes = com.seyone22.cook.R.string.app_name
    override val routeId = 1
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IngredientsScreen(
    modifier: Modifier,
    viewModel: IngredientsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    navController: NavController
) {
    // Call the ViewModel function to fetch ingredients when the screen is first displayed
    viewModel.fetchData()

    // Observe the ingredientList StateFlow to display ingredients
    val ingredientsViewState by viewModel.ingredientsViewState.collectAsState()

    val ingredients = ingredientsViewState.ingredients
    val images = ingredientsViewState.ingredientImages
    val variants = ingredientsViewState.variants

    // Search, Filter, and Sort States
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var sortBy by rememberSaveable { mutableStateOf("A-Z") } // "A-Z", "Z-A", "Category"
    var showSortMenu by remember { mutableStateOf(false) }

    // Derive unique categories dynamically
    val categories = remember(ingredients) {
        ingredients.mapNotNull { it?.category }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    // Filtered & Sorted list
    val processedList = remember(ingredients, searchQuery, selectedCategory, sortBy) {
        val filtered = ingredients.filterNotNull().filter {
            it.name.contains(searchQuery, ignoreCase = true)
        }
        val byCategory = if (selectedCategory != null) {
            filtered.filter { it.category == selectedCategory }
        } else {
            filtered
        }
        when (sortBy) {
            "A-Z" -> byCategory.sortedBy { it.name.lowercase() }
            "Z-A" -> byCategory.sortedByDescending { it.name.lowercase() }
            "Category" -> byCategory.sortedWith(compareBy({ it.category?.lowercase() ?: "" }, { it.name.lowercase() }))
            else -> byCategory.sortedBy { it.name.lowercase() }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                // Search field and Sort options row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search ingredients...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(28.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent
                        )
                    )
                    
                    Spacer(modifier = Modifier.width(8.dp))
                    
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort options")
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Alphabetical (A-Z)") },
                                onClick = {
                                    sortBy = "A-Z"
                                    showSortMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Alphabetical (Z-A)") },
                                onClick = {
                                    sortBy = "Z-A"
                                    showSortMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Group by Category") },
                                onClick = {
                                    sortBy = "Category"
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }

                // Category chips scrollable row
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All") }
                        )
                    }
                    items(categories) { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = if (selectedCategory == category) null else category },
                            label = { Text(category) }
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    ) { paddingValues ->
        if (processedList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No ingredients found",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyVerticalStaggeredGrid(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 8.dp),
                columns = StaggeredGridCells.Adaptive(minSize = 160.dp),
                content = {
                    items(count = processedList.size, itemContent = { idx ->
                        val ingredient = processedList[idx]
                        val manualImage = images.find { img -> img!!.ingredientId == ingredient.id }
                        val fallbackImageUrl = if (manualImage == null && !ingredient.foodDbId.isNullOrBlank()) {
                            variants.firstOrNull { v ->
                                v?.ingredientId == ingredient.foodDbId && !v.image.isNullOrBlank()
                            }?.image
                        } else null

                        IngredientListItem(
                            ingredient = ingredient,
                            image = manualImage,
                            fallbackImageUrl = fallbackImageUrl,
                            modifier = Modifier.clickable {
                                navController.navigate("${IngredientDetailDestination.route}/${ingredient.id}")
                            }
                        )
                    })
                }
            )
        }
    }
}
