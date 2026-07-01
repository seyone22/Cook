package com.seyone22.cook.ui.screen.crud.recipe.composables

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.ui.screen.crud.recipe.RecipeOperationsViewModel
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IngredientSearchBottomSheet(
    initialQuery: String,
    viewModel: RecipeOperationsViewModel,
    onDismissRequest: () -> Unit,
    onIngredientSelected: (Ingredient) -> Unit
) {
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    // Trigger initial search when opened
    LaunchedEffect(initialQuery) {
        if (searchQuery != initialQuery) {
            viewModel.updateSearchQuery(initialQuery)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Link to Food Database",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismissRequest) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Search text field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.updateSearchQuery(it) },
                placeholder = { Text("Search ingredients...") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Search, contentDescription = "Search")
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                }
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Results / Loading / Empty State
            if (isSearching && searchResults.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (searchResults.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "No matching ingredients found",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        // Allow selecting the typed text as a provisional/custom local ingredient
                        Button(
                            onClick = {
                                val provisional = Ingredient(
                                    id = UUID.randomUUID(),
                                    name = searchQuery,
                                    foodDbId = null
                                )
                                coroutineScope.launch {
                                    val saved = viewModel.getOrInsertIngredient(provisional)
                                    onIngredientSelected(saved)
                                }
                            },
                            enabled = searchQuery.trim().isNotBlank()
                        ) {
                            Text("Use \"$searchQuery\" as custom item")
                        }
                    }
                }
            } else {
                Text(
                    text = "Search Results (${searchResults.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 350.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(searchResults) { ingredient ->
                        val isLocal = ingredient.id != UUID(0L, 0L)
                        
                        ListItem(
                            headlineContent = { Text(ingredient.name) },
                            supportingContent = {
                                Text(
                                    text = if (ingredient.category.isNotBlank()) ingredient.category else "Ingredient",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            leadingContent = {
                                Icon(
                                    imageVector = if (isLocal) Icons.Default.LibraryBooks else Icons.Default.Cloud,
                                    contentDescription = if (isLocal) "Local Library" else "Cloud database",
                                    tint = if (isLocal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                                )
                            },
                            trailingContent = {
                                SuggestionChip(
                                    onClick = {},
                                    label = { Text(if (isLocal) "Local" else "Remote") }
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    keyboardController?.hide()
                                    coroutineScope.launch {
                                        // Save/verify the selected ingredient first
                                        val resolved = viewModel.getOrInsertIngredient(ingredient)
                                        onIngredientSelected(resolved)
                                    }
                                }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}
