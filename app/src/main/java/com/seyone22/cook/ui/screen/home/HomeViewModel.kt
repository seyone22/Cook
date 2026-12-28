package com.seyone22.cook.ui.screen.home

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import com.seyone22.cook.R
import com.seyone22.cook.SharedViewModel
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.RecipeTag
import com.seyone22.cook.data.model.Tag
import com.seyone22.cook.data.model.TagType
import com.seyone22.cook.ui.AppViewModelProvider
import com.seyone22.cook.ui.common.CookTopBar
import com.seyone22.cook.ui.navigation.NavigationDestination
import com.seyone22.cook.ui.screen.crud.recipe.ImportRecipeDestination
import com.seyone22.cook.ui.screen.home.composables.RecipeCard
import com.seyone22.cook.ui.screen.home.detail.RecipeDetailDestination
import com.seyone22.cook.ui.theme.CookTheme
import java.util.UUID

object HomeDestination : NavigationDestination {
    override val route = "Recipes"
    override val titleRes = R.string.app_name
    override val routeId = 0
}

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    // Note: If you migrate to Hilt, change this to: viewModel: HomeViewModel = hiltViewModel()
    viewModel: HomeViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = AppViewModelProvider.Factory),
    sharedViewModel: SharedViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = AppViewModelProvider.Factory),
    context: Context = LocalContext.current,
    navController: NavController,
    navigateToScreen: (String) -> Unit,
    setOverlayStatus: (Boolean) -> Unit = {},
    snackbarHostState: SnackbarHostState,
) {
    // 1. Observe the "Source of Truth" from the ViewModel
    // use collectAsStateWithLifecycle() if you have the dependency, otherwise collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val isImporting by sharedViewModel.isLoading.collectAsState()

    // ----------------------------
    // Clipboard auto-detect (Event based logic)
    // ----------------------------
    val clipboardManager = LocalClipboardManager.current
    var lastCheckedUrl by remember { mutableStateOf<String?>(null) }

//    LaunchedEffect(Unit) {
//        val clipText = clipboardManager.getText()?.text
//        if (!clipText.isNullOrBlank() && clipText.startsWith("http") && clipText != lastCheckedUrl) {
//            lastCheckedUrl = clipText
//            val result = snackbarHostState.showSnackbar(
//                message = "Found a recipe URL in clipboard",
//                actionLabel = "Import",
//                duration = SnackbarDuration.Short
//            )
//            if (result == SnackbarResult.ActionPerformed) {
//                sharedViewModel.setLoading(true)
//                val success = sharedViewModel.importAndSaveRecipe(clipText)
//                sharedViewModel.setLoading(false)
//
//                if (success) {
//                    navigateToScreen(ImportRecipeDestination.route)
//                } else {
//                    Toast.makeText(context, "Failed to fetch recipe", Toast.LENGTH_SHORT).show()
//                }
//            }
//        }
//    }

    HomeScreenContent(
        uiState = uiState,
        isImporting = isImporting,
        onToggleFilter = { viewModel.toggleFilter(it) },
        onRecipeClick = { recipe ->
            navController.navigate("${RecipeDetailDestination.route}/${recipe.id}")
        },
        onImportClick = { navController.navigate("Settings/Data") },
        snackbarHostState = snackbarHostState,
        topBar = {
            CookTopBar(
                navController = navController,
                currentActivity = "search",
                recipeList = uiState.allRecipes, // TopBar likely searches full list
                tagList = uiState.tags,
                recipeTags = uiState.recipeTags,
                setOverlayStatus = setOverlayStatus
            )
        },
        modifier = modifier
    )
}

@Composable
fun HomeScreenContent(
    uiState: HomeUiState,
    isImporting: Boolean = false,
    onToggleFilter: (Tag) -> Unit = {},
    onRecipeClick: (Recipe) -> Unit = {},
    onImportClick: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    topBar: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = topBar,
        snackbarHost = { androidx.compose.material3.SnackbarHost(hostState = snackbarHostState) }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (uiState.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                Column(
                    modifier = modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                ) {
                    // ----------------------------
                    // Tag filter chips
                    // ----------------------------
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = 16.dp, top = 0.dp, end = 16.dp),
                    ) {
                        // Only show tags that are actually attached to at least one recipe
                        val activeTags = uiState.tags.filter { tag ->
                            uiState.recipeTags.any { rt -> rt.tagId == tag.id }
                        }

                        items(activeTags.size) { index ->
                            val tag = activeTags[index]
                            val isSelected = uiState.selectedFilters.contains(tag)

                            FilterChip(
                                selected = isSelected,
                                onClick = { onToggleFilter(tag) },
                                label = { Text(text = tag.name) },
                                trailingIcon = {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove Tag"
                                        )
                                    }
                                }
                            )
                        }
                    }

                    // ----------------------------
                    // Recipes grid
                    // ----------------------------
                    if (uiState.filteredRecipes.isNotEmpty()) {
                        LazyVerticalStaggeredGrid(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 16.dp),
                            verticalItemSpacing = 16.dp,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            columns = StaggeredGridCells.Adaptive(minSize = 180.dp),
                            content = {
                                items(uiState.filteredRecipes.size) { index ->
                                    val recipe = uiState.filteredRecipes[index]
                                    // SAFE CALL: No more !! operator
                                    val image = uiState.images.find { it.recipeId == recipe.id }

                                    RecipeCard(
                                        recipe = recipe,
                                        image = image,
                                        modifier = Modifier.clickable {
                                            onRecipeClick(recipe)
                                        }
                                    )
                                }
                                item { Spacer(modifier = Modifier.padding(bottom = 84.dp)) }
                            }
                        )
                    } else {
                        // Empty State
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            TextButton(onClick = onImportClick) {
                                Text(text = "Import Recipe")
                            }
                        }
                    }
                }
            }

            // Loading Overlay for Import
            if (isImporting) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.3f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun HomeScreenPreview() {
    val pastaId = UUID.randomUUID()
    val curryId = UUID.randomUUID()
    val pieId = UUID.randomUUID()
    val saladId = UUID.randomUUID()

    val sampleRecipes = listOf(
        Recipe(
            id = pastaId,
            name = "Spaghetti Carbonara",
            description = "Classic Roman pasta with guanciale and pecorino.",
            prepTime = 10,
            cookTime = 15,
            servingSize = 4,
            reference = "",
            author = "Seyone",
        ),
        Recipe(
            id = curryId,
            name = "Sri Lankan Black Pork Curry",
            description = "Slow-cooked spiced pork with roasted curry powder.",
            prepTime = 20,
            cookTime = 60,
            servingSize = 6,
            reference = "",
            author = "Amma",
        ),
        Recipe(
            id = pieId,
            name = "Smoked Brisket Pie",
            description = "Flaky shortcrust pastry filled with slow-smoked brisket.",
            prepTime = 30,
            cookTime = 45,
            servingSize = 4,
            reference = "",
            author = "The Pie Guy",
        ),
        Recipe(
            id = saladId,
            name = "Crispy Chickpea Salad",
            description = "Fresh herbs, lemon tahini dressing, and roasted chickpeas.",
            prepTime = 15,
            cookTime = 20,
            servingSize = 2,
            reference = "",
            author = "Seyone",
        ),
    )

    val sampleTags = listOf(
        Tag(id = 1L, name = "Italian", category = TagType.CUISINE),
        Tag(id = 2L, name = "Dinner", category = TagType.MEAL),
        Tag(id = 3L, name = "Quick", category = TagType.TIME),
        Tag(id = 4L, name = "Sri Lankan", category = TagType.CUISINE),
    )

    val sampleRecipeTags = listOf(
        RecipeTag(recipeId = pastaId, tagId = 1L),
        RecipeTag(recipeId = pastaId, tagId = 3L),
        RecipeTag(recipeId = curryId, tagId = 2L),
        RecipeTag(recipeId = curryId, tagId = 4L),
        RecipeTag(recipeId = pieId, tagId = 2L),
        RecipeTag(recipeId = saladId, tagId = 3L),
    )

    val sampleState = HomeUiState(
        filteredRecipes = sampleRecipes,
        allRecipes = sampleRecipes,
        tags = sampleTags,
        recipeTags = sampleRecipeTags,
        images = emptyList(),
        selectedFilters = emptySet(),
        isLoading = false,
    )

    CookTheme(dynamicColor = false) {
        val navController = rememberNavController()
        HomeScreenContent(
            uiState = sampleState,
            topBar = {
                CookTopBar(
                    navController = navController,
                    currentActivity = "search",
                    recipeList = sampleState.allRecipes,
                    tagList = sampleState.tags,
                    recipeTags = sampleState.recipeTags,
                )
            }
        )
    }
}