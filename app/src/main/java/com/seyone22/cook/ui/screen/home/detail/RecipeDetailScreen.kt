package com.seyone22.cook.ui.screen.home.detail

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.seyone22.cook.R
import com.seyone22.cook.data.DialogAction
import com.seyone22.cook.helper.RecipeFileHandler
import com.seyone22.cook.ui.AppViewModelProvider

import com.seyone22.cook.ui.common.dialog.GenericDialog
import com.seyone22.cook.ui.common.dialog.action.AddAllToShoppingListDialogAction
import com.seyone22.cook.ui.common.dialog.action.DeleteDialogAction
import com.seyone22.cook.ui.common.dialog.action.ScaleRecipeDialogAction
import com.seyone22.cook.ui.navigation.NavigationDestination
import com.seyone22.cook.ui.screen.crud.recipe.EditRecipeDestination
import com.seyone22.cook.ui.screen.home.HomeViewModel
import com.seyone22.cook.ui.screen.home.composables.ExpandableDescription
import com.seyone22.cook.ui.screen.home.composables.HeaderImage
import com.seyone22.cook.ui.screen.home.composables.IngredientsList
import com.seyone22.cook.ui.screen.chat.CookChatDestination
import com.seyone22.cook.ui.screen.home.composables.InstructionList
import com.seyone22.cook.ui.screen.home.composables.RecipeStats
import com.seyone22.cook.ui.screen.shoppingList.detail.ShoppingListDetailDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object RecipeDetailDestination : NavigationDestination {
    override val route = "Recipe Details"
    override val titleRes = R.string.app_name
    override val routeId = 21
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    // Manual DI Injection
    viewModel: RecipeDetailViewModel = viewModel(factory = AppViewModelProvider.Factory),
    navController: NavController,
    context: Context = LocalContext.current
) {
    val uiState by viewModel.uiState.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    val exportBomLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportRecipeAsCookBom(
                context = context,
                uri = uri,
                onExported = {
                    Toast.makeText(context, "Exported .cookbom file!", Toast.LENGTH_SHORT).show()
                },
                onError = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    // Dialog State
    var activeDialogAction by remember { mutableStateOf<DialogAction?>(null) }
    var showTimerDialog by remember { mutableStateOf(false) }
    var selectedTimerDuration by remember { mutableLongStateOf(0L) }

    activeDialogAction?.let { action ->
        GenericDialog(dialogAction = action, onDismiss = { activeDialogAction = null })
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val tabs = listOf("Ingredients", "Instructions")

    Scaffold(
        modifier = Modifier
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        floatingActionButton = {
            if (uiState.recipe != null) {
                ExtendedFloatingActionButton(
                    onClick = {
                        navController.navigate("Cooking/${uiState.recipe!!.id}?scale=${uiState.scaleFactor}")
                    },
                    icon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                    text = { Text("Start Cooking") }
                )
            }
        },
        topBar = {
            MediumTopAppBar(
                title = { Text(text = uiState.recipe?.name ?: "") },
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    Icon(
                        modifier = Modifier
                            .padding(start = 16.dp, end = 24.dp)
                            .clickable { navController.popBackStack() },
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                    )
                },
                actions = {
                    // Share Button
                    IconButton(onClick = {
                        coroutineScope.launch(Dispatchers.IO) {
                            val recipe = uiState.recipe ?: return@launch

                            val zipFile = RecipeFileHandler.exportRecipe(
                                context = context,
                                recipe = recipe,
                                instructions = uiState.instructions,
                                recipeIngredients = uiState.ingredients,
                                ingredients = uiState.baseIngredients,
                                images = uiState.images
                            )

                            val uri = FileProvider.getUriForFile(
                                context, "${context.packageName}.provider", zipFile
                            )

                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                type = "application/zip"
                            }

                            launch(Dispatchers.Main) {
                                context.startActivity(Intent.createChooser(sendIntent, "Share Recipe"))
                            }
                        }
                    }) {
                        Icon(imageVector = Icons.Default.Share, contentDescription = "Share")
                    }

                    // Overflow Menu
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { expanded = true }) {
                            Icon(Icons.Default.MoreVert, "More options")
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Generate Shopping List") },
                                onClick = {
                                    expanded = false
                                    viewModel.generateShoppingList(
                                        onCreated = { listId ->
                                            Toast.makeText(context, "Shopping list created!", Toast.LENGTH_SHORT).show()
                                            navController.navigate("${ShoppingListDetailDestination.route}/$listId")
                                        },
                                        onError = { msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Export .cookbom") },
                                onClick = {
                                    expanded = false
                                    val safeName = (uiState.recipe?.name ?: "recipe")
                                        .replace(Regex("[^a-zA-Z0-9._-]"), "-")
                                        .replace(Regex("-+"), "-")
                                        .trim('-')
                                    exportBomLauncher.launch("$safeName.cookbom")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Edit") },
                                onClick = {
                                    expanded = false
                                    uiState.recipe?.let { r ->
                                        navController.navigate("${EditRecipeDestination.route}/${r.id}")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete") },
                                onClick = {
                                    expanded = false
                                    activeDialogAction = DeleteDialogAction(
                                        itemName = uiState.recipe?.name ?: "",
                                        onDelete = {
                                            viewModel.deleteRecipe()
                                            navController.popBackStack()
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (uiState.recipe != null) {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                item {
                    HeaderImage(
                        images = uiState.images,
                        title = uiState.recipe!!.name,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                item {
                    ExpandableDescription(
                        text = uiState.recipe!!.description,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                item {
                    RecipeStats(
                        recipe = uiState.recipe!!,
                        cost = uiState.totalCost,
                        scaleFactor = uiState.scaleFactor,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                item {
                    val recipe = uiState.recipe!!
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Made It
                        AssistChip(
                            onClick = {
                                viewModel.incrementMakeCounter()
                                Toast.makeText(context, "You made it another time!", Toast.LENGTH_SHORT).show()
                            },
                            label = { Text("Made It (${recipe.timesMade})") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.ThumbUp,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )

                        // 2. Scale
                        AssistChip(
                            onClick = {
                                activeDialogAction = ScaleRecipeDialogAction(
                                    initialEntry = uiState.scaleFactor,
                                    itemName = "Scale Factor",
                                    onAdd = { newFactor -> viewModel.updateScaleFactor(newFactor) }
                                )
                            },
                            label = { Text("Scale (${uiState.scaleFactor}x)") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Scale,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )

                        // 2.5 Ask Cook AI (grounded to this recipe + scale)
                        AssistChip(
                            onClick = {
                                navController.navigate(
                                    "${CookChatDestination.route}?recipeId=${recipe.id}&scale=${uiState.scaleFactor}"
                                )
                            },
                            label = { Text("Ask AI") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )

                        // 3. Generate Shopping List (new BOM list)
                        AssistChip(
                            onClick = {
                                viewModel.generateShoppingList(
                                    onCreated = { listId ->
                                        Toast.makeText(context, "Shopping list created!", Toast.LENGTH_SHORT).show()
                                        navController.navigate("${ShoppingListDetailDestination.route}/$listId")
                                    },
                                    onError = { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                )
                            },
                            label = { Text("Generate List") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.ReceiptLong,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )

                        // 4. Add to existing Shopping List
                        AssistChip(
                            onClick = {
                                activeDialogAction = AddAllToShoppingListDialogAction(
                                    shoppingLists = uiState.shoppingLists,
                                    itemName = "Shopping List",
                                    onAdd = { listId -> viewModel.addAllToShoppingList(listId.toLong()) }
                                )
                            },
                            label = { Text("Add to List") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.AddShoppingCart,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )

                        // 4. Source Link (only if it's a valid http/https URL)
                        val sourceUrl = recipe.reference?.trim()
                        if (!sourceUrl.isNullOrBlank() &&
                            (sourceUrl.startsWith("http://", ignoreCase = true) ||
                                sourceUrl.startsWith("https://", ignoreCase = true))
                        ) {
                            AssistChip(
                                onClick = {
                                    runCatching {
                                        val urlIntent = Intent(Intent.ACTION_VIEW, Uri.parse(sourceUrl))
                                        context.startActivity(urlIntent)
                                    }.onFailure {
                                        Toast.makeText(context, "Unable to open source link", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                label = { Text("Source") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Link,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                        }
                    }
                }

                item {
                    val pagerState = rememberPagerState(pageCount = { 2 })
                    var selectedTabIndex by remember { mutableIntStateOf(0) }

                    // Sync tab state with pager
                    androidx.compose.runtime.LaunchedEffect(pagerState.currentPage) {
                        selectedTabIndex = pagerState.currentPage
                    }

                    SecondaryTabRow(
                        selectedTabIndex = selectedTabIndex,
                        containerColor = TabRowDefaults.primaryContainerColor,
                        contentColor = TabRowDefaults.primaryContentColor,
                    ) {
                        tabs.forEachIndexed { index, title ->
                            Tab(
                                text = { Text(title) },
                                selected = selectedTabIndex == index,
                                onClick = {
                                    selectedTabIndex = index
                                    coroutineScope.launch { pagerState.animateScrollToPage(index) }
                                }
                            )
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(top = 16.dp)
                    ) { page ->
                        when (page) {
                            0 -> IngredientsList(
                                list = uiState.ingredients,
                                measures = uiState.measures,
                                conversions = uiState.conversions,
                                ingredients = uiState.baseIngredients,
                                scaleFactor = uiState.scaleFactor,
                                serves = uiState.recipe!!.servingSize,
                                variants = emptyList(),
                                navController = navController,
                                modifier = Modifier.padding(horizontal = 16.dp),
                                ingredientPrices = uiState.ingredientPrices
                            )
                             1 -> InstructionList(
                                 list = uiState.instructions,
                                 sections = uiState.instructionSections,
                                 modifier = Modifier.padding(horizontal = 16.dp),
                                 onTimerClick = { seconds ->
                                     selectedTimerDuration = seconds
                                     showTimerDialog = true
                                 }
                             )
                        }
                    }
                }
            }
        }
    }

    if (showTimerDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showTimerDialog = false },
            confirmButton = {
                androidx.compose.material3.Button(onClick = {
                    com.seyone22.cook.service.TimerService.addTimer(context, selectedTimerDuration, "Timer")
                    showTimerDialog = false
                }) { androidx.compose.material3.Text("Start") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { showTimerDialog = false }) { androidx.compose.material3.Text("Cancel") } },
            title = { androidx.compose.material3.Text("Start Timer?") },
            text = {
                val hours = selectedTimerDuration / 3600
                val minutes = (selectedTimerDuration % 3600) / 60
                val seconds = selectedTimerDuration % 60
                val timeString = buildString {
                    if (hours > 0) append("$hours hr${if (hours > 1) "s" else ""} ")
                    if (minutes > 0) append("$minutes min${if (minutes > 1) "s" else ""} ")
                    if (seconds > 0) append("$seconds sec${if (seconds > 1) "s" else ""}")
                }.trim()
                androidx.compose.material3.Text("$timeString will be added to your timers.")
            }
        )
    }
}