package com.seyone22.cook.ui.screen.shoppingList

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.seyone22.cook.R
import com.seyone22.cook.ui.AppViewModelProvider
import com.seyone22.cook.ui.navigation.NavigationDestination
import com.seyone22.cook.ui.screen.shoppingList.composables.NewShoppingListDialog
import com.seyone22.cook.ui.screen.shoppingList.composables.ShoppingListCard
import com.seyone22.cook.ui.screen.shoppingList.detail.ShoppingListDetailDestination

object ShoppingListDestination : NavigationDestination {
    override val route = "Shopping List"
    override val titleRes = R.string.app_name
    override val routeId = 7
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingListScreen(
    modifier: Modifier,
    viewModel: ShoppingListViewModel = viewModel(factory = AppViewModelProvider.Factory),
    navController: NavController
) {
    // Fetch shopping lists when the screen is displayed
    LaunchedEffect(Unit) {
        viewModel.fetchData()
    }
    // Observe the ingredientList StateFlow to display ingredients
    val shoppingListViewState by viewModel.shoppingListViewState.collectAsState()

    var filterCompleted by remember { mutableStateOf(true) }

    var shoppingData =
        shoppingListViewState.shoppingLists.filter { i -> i?.completed == !filterCompleted }


    val context = LocalContext.current
    val bomFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCookBom(
                context = context,
                uri = uri,
                onImported = { listId ->
                    Toast.makeText(context, "Imported .cookbom list!", Toast.LENGTH_SHORT).show()
                    navController.navigate("${ShoppingListDetailDestination.route}/$listId")
                },
                onError = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    var showNewDialog by remember { mutableStateOf(false) }

    if (showNewDialog) {
        NewShoppingListDialog(onConfirm = {
            viewModel.addShoppingList(it)
            viewModel.fetchData()
            showNewDialog = false
        }, onDismiss = { showNewDialog = false })
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(text = "Shopping List") }, navigationIcon = {
                IconButton(onClick = { navController.navigateUp() }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null
                    )
                }
            }, actions = {
                IconButton(onClick = { bomFileLauncher.launch(arrayOf("*/*")) }) {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = "Import .cookbom"
                    )
                }
                IconButton(onClick = { showNewDialog = true }) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null)
                }
            })
        },
    ) { paddingValues ->
        LazyColumn(modifier = Modifier.padding(paddingValues)) {
            item {
                Row(
                    modifier = Modifier.padding(start = 16.dp)
                ) {
                    FilterChip(selected = !filterCompleted, leadingIcon = {
                        if (!filterCompleted) Icon(
                            imageVector = Icons.Default.Check, contentDescription = null
                        )
                    }, onClick = {
                        filterCompleted = !filterCompleted
                        shoppingData = if (filterCompleted) {
                            shoppingListViewState.shoppingLists.filter { i -> i?.completed == true }
                        } else {
                            shoppingListViewState.shoppingLists
                        }
                    }, label = { Text("Completed") })
                }
            }
            if (shoppingData.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp, 100.dp, 16.dp, 0.dp)
                    ) {
                        Text(
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            text = "༼;´༎ຶ \u06DD ༎ຶ༽",
                            fontSize = 32.sp,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Unfortunately for you, however, you are Shopping List-less. Without a plan or list, you are fated, it seems, to shop around aimlessly. Tap the + button to create a list.",
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                shoppingListViewState.shoppingLists.forEach { item ->
                    item {
                        if (item != null) {
                            ShoppingListCard(item) { id ->
                                navController.navigate("${ShoppingListDetailDestination.route}/$id")
                            }
                        }
                    }
                }
            }
        }
    }
}