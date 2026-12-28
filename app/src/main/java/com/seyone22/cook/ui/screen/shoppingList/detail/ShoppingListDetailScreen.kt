package com.seyone22.cook.ui.screen.shoppingList.detail

import EditItemDialog
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.seyone22.cook.R
import com.seyone22.cook.data.model.IngredientProduct
import com.seyone22.cook.ui.AppViewModelProvider
import com.seyone22.cook.ui.common.CookTopBar
import com.seyone22.cook.ui.navigation.NavigationDestination
import com.seyone22.cook.ui.screen.shoppingList.ShoppingListViewModel
import com.seyone22.cook.ui.screen.shoppingList.ShoppingListViewModel.GroupingMode
import com.seyone22.cook.ui.screen.shoppingList.composables.DeleteConfirmationDialog
import com.seyone22.cook.ui.screen.shoppingList.composables.RenameDialog

object ShoppingListDetailDestination : NavigationDestination {
    override val route = "Shopping List Details"
    override val titleRes = R.string.app_name
    override val routeId = 8
}

private fun formatQty(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else "%.2f".format(value).trimEnd('0').trimEnd('.')

@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun ShoppingListDetailScreen(
    viewModel: ShoppingListViewModel = viewModel(factory = AppViewModelProvider.Factory),
    backStackEntry: String,
    navController: NavController
) {
    val listId = backStackEntry.toLongOrNull() ?: return

    LaunchedEffect(listId) { viewModel.loadShoppingListDetails(listId) }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var inputText by remember { mutableStateOf("") }
    val context = LocalContext.current

    val exportBomLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCookBom(
                context = context,
                uri = uri,
                listId = listId,
                onExported = {
                    Toast.makeText(context, "Exported .cookbom file!", Toast.LENGTH_SHORT).show()
                },
                onError = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    var itemToEdit by remember { mutableStateOf<ShoppingListViewModel.ShoppingItemDisplay?>(null) }
    var itemToDelete by remember { mutableStateOf<ShoppingListViewModel.ShoppingItemDisplay?>(null) }
    var itemForProductPicker by remember { mutableStateOf<ShoppingListViewModel.ShoppingItemDisplay?>(null) }

    if (itemToEdit != null) {
        EditItemDialog(
            item = itemToEdit!!,
            onDismiss = { itemToEdit = null },
            onConfirm = { newQty, _ ->
                viewModel.updateShoppingListItem(
                    itemToEdit!!.item.copy(quantity = newQty)
                )
                itemToEdit = null
            }
        )
    }

    if (itemToDelete != null) {
        DeleteConfirmationDialog(
            onDismiss = { itemToDelete = null },
            onConfirm = {
                viewModel.removeFromShoppingList(itemToDelete!!.item)
                itemToDelete = null
            }
        )
    }

    if (itemForProductPicker != null) {
        val target = itemForProductPicker!!
        ProductPickerDialog(
            item = target,
            onDismiss = { itemForProductPicker = null },
            onSelect = { product ->
                viewModel.selectProductForItem(target.item, product, target.measureName)
                itemForProductPicker = null
            },
            onRefresh = {
                viewModel.refreshPricesFromFoodRepo(listId)
            }
        )
    }

    if (showRenameDialog && uiState.shoppingList != null) {
        RenameDialog(
            shoppingList = uiState.shoppingList!!,
            onDismiss = { showRenameDialog = false },
            onConfirm = {
                viewModel.renameShoppingList(it)
                showRenameDialog = false
            }
        )
    }

    if (showDeleteDialog && uiState.shoppingList != null) {
        DeleteConfirmationDialog(
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                viewModel.deleteShoppingList(uiState.shoppingList!!)
                showDeleteDialog = false
                navController.popBackStack()
            }
        )
    }

    Scaffold(topBar = {
        CookTopBar(
            title = if (uiState.shoppingList?.completed == true) {
                "${uiState.listName} (Completed)"
            } else {
                uiState.listName
            },
            navController = navController,
            currentActivity = ShoppingListDetailDestination.route,
            activityType = { action ->
                when (action) {
                    "refresh_prices" -> {
                        Toast.makeText(context, "Fetching live FoodRepo prices...", Toast.LENGTH_SHORT).show()
                        viewModel.refreshPricesFromFoodRepo(listId) { count ->
                            Toast.makeText(
                                context,
                                if (count > 0) "Updated $count live store prices" else "No live prices found on FoodRepo",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    "export_bom" -> {
                        val safeName = uiState.listName
                            .ifBlank { "shopping-list-$listId" }
                            .replace(Regex("[^a-zA-Z0-9._-]"), "-")
                            .replace(Regex("-+"), "-")
                            .trim('-')
                        exportBomLauncher.launch("$safeName.cookbom")
                    }
                    "rename" -> showRenameDialog = true
                    "delete" -> showDeleteDialog = true
                    "complete" -> {
                        uiState.shoppingList?.let {
                            viewModel.completeShoppingList(it)
                            navController.popBackStack()
                        }
                    }
                }
            }
        )
    }, floatingActionButtonPosition = FabPosition.Center, floatingActionButton = {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.imePadding()) {
            HorizontalFloatingToolbar(
                expanded = true,
                modifier = Modifier.padding(0.dp),
            ) {
                OutlinedTextField(
                    modifier = Modifier.padding(0.dp),
                    enabled = uiState.shoppingList?.completed == false,
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("e.g. 2 kg Chicken") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        errorBorderColor = Color.Transparent,
                        disabledBorderColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (inputText.isNotBlank()) {
                            viewModel.addSmartItem(listId, inputText)
                            inputText = ""
                        }
                    })
                )
            }
            Spacer(Modifier.width(8.dp))
            FloatingActionButton(
                onClick = {
                    if (inputText.isNotBlank() && uiState.shoppingList?.completed == false) {
                        viewModel.addSmartItem(listId, inputText)
                        inputText = ""
                    }
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, "Add Item")
            }
        }
    }) { padding ->
        if (uiState.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(bottom = 80.dp)
            ) {
                if (uiState.hasStoreData || uiState.hasFoodRepoLinks) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = if (uiState.selectedStore != null) {
                                            "Est. Till Total (${uiState.selectedStore} preferred)"
                                        } else {
                                            "Est. Till Total"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = "${uiState.currency} ${"%,.0f".format(uiState.estimatedTotal)}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    if (uiState.checkedTotal > 0.0) {
                                        Text(
                                            text = "In cart: ${uiState.currency} ${"%,.0f".format(uiState.checkedTotal)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                if (uiState.isRefreshingPrices) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            text = "Syncing...",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Grouping chips OUTSIDE the card: Overall / By Sub-Recipe / By Category
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = uiState.groupingMode == GroupingMode.BY_STORE,
                                onClick = { viewModel.setGroupingMode(GroupingMode.BY_STORE) },
                                label = { Text("Overall") },
                                leadingIcon = {
                                    Icon(Icons.Default.Storefront, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                        item {
                            FilterChip(
                                selected = uiState.groupingMode == GroupingMode.BY_COMPONENT,
                                onClick = { viewModel.setGroupingMode(GroupingMode.BY_COMPONENT) },
                                label = { Text("By Sub-Recipe") },
                                leadingIcon = {
                                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                        item {
                            FilterChip(
                                selected = uiState.groupingMode == GroupingMode.BY_CATEGORY,
                                onClick = { viewModel.setGroupingMode(GroupingMode.BY_CATEGORY) },
                                label = { Text("By Category") },
                                leadingIcon = {
                                    Icon(Icons.Default.Category, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }

                // Dynamically discovered store chips OUTSIDE the card
                if (uiState.availableStores.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(bottom = 6.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = uiState.selectedStore == null,
                                    onClick = { viewModel.selectStore(null) },
                                    label = { Text("Auto / Best") }
                                )
                            }
                            items(uiState.availableStores) { storeName ->
                                FilterChip(
                                    selected = uiState.selectedStore == storeName,
                                    onClick = {
                                        viewModel.selectStore(
                                            if (uiState.selectedStore == storeName) null else storeName
                                        )
                                    },
                                    label = { Text(storeName) }
                                )
                            }
                        }
                    }
                }

                uiState.categories.forEach { (category, items) ->
                    stickyHeader {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = category.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (category == "Completed") MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .background(
                                        if (category == "Completed") MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer.copy(
                                            alpha = 0.3f
                                        ), RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    items(items) { displayItem ->
                        ShoppingListItemRow(
                            item = displayItem,
                            isComponentMode = uiState.groupingMode == GroupingMode.BY_COMPONENT,
                            onToggle = { viewModel.toggleItemCheck(displayItem.item) },
                            onEdit = { itemToEdit = displayItem },
                            onDelete = { itemToDelete = displayItem },
                            onPickProduct = { itemForProductPicker = displayItem }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ShoppingListItemRow(
    item: ShoppingListViewModel.ShoppingItemDisplay,
    isComponentMode: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onPickProduct: () -> Unit
) {
    val isChecked = item.item.checked
    var showMenu by remember { mutableStateOf(false) }

    ListItem(
        modifier = Modifier.clickable { onToggle() },
        headlineContent = {
            Text(
                text = item.ingredientName,
                textDecoration = if (isChecked) TextDecoration.LineThrough else TextDecoration.None,
                color = if (isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
        },
        supportingContent = {
            val totalQtyStr = "${formatQty(item.item.quantity)} ${item.measureName}".trim()

            Column {
                if (isComponentMode && item.sectionQuantity != null) {
                    val secQtyStr = "${formatQty(item.sectionQuantity)} ${item.sectionUnit ?: item.measureName}".trim()
                    Text(
                        text = buildString {
                            append("For this component: $secQtyStr")
                            if (!item.sectionNote.isNullOrBlank()) append(" (${item.sectionNote})")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = buildString {
                            append("Total needed: $totalQtyStr")
                            item.packsToBuy?.takeIf { it > 0 }?.let { append(" • Buy ${it}×") }
                            if (!item.store.isNullOrBlank()) append(" • ${item.store}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val packInfo = item.packsToBuy?.let { packs ->
                        if (packs > 0) "Buy ${packs}× • Need $totalQtyStr" else totalQtyStr
                    } ?: totalQtyStr

                    if (!item.productName.isNullOrBlank()) {
                        Text(
                            text = item.productName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = buildString {
                            append(packInfo)
                            if (!item.store.isNullOrBlank()) append(" • ${item.store}")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (item.breakdowns.size > 1) {
                        val breakdownSummary = item.breakdowns.joinToString(" • ") { b ->
                            val q = "${formatQty(b.quantity)} ${b.unit.ifBlank { item.measureName }}".trim()
                            val noteSuffix = b.note?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                            "${b.section}: $q$noteSuffix"
                        }
                        Text(
                            text = breakdownSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        },
        leadingContent = {
            Checkbox(
                checked = isChecked,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                    uncheckedColor = MaterialTheme.colorScheme.outline
                )
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                item.estimatedLineTotal?.let { total ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.clickable { onPickProduct() }
                    ) {
                        Text(
                            text = "${item.currency} ${"%,.0f".format(total)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Options")
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Switch Store / Product") },
                            leadingIcon = { Icon(Icons.Default.Storefront, null) },
                            onClick = {
                                showMenu = false
                                onPickProduct()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = {
                                showMenu = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = {
                                showMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    )
    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun ProductPickerDialog(
    item: ShoppingListViewModel.ShoppingItemDisplay,
    onDismiss: () -> Unit,
    onSelect: (IngredientProduct) -> Unit,
    onRefresh: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Store & Product") },
        text = {
            if (item.availableProducts.isEmpty()) {
                Column {
                    Text("No FoodRepo products cached for ${item.ingredientName} yet.")
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onRefresh) {
                        Text("Fetch Live Prices from FoodRepo")
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(item.availableProducts) { product ->
                        val packs = ShoppingListViewModel.computePacksToBuy(
                            recipeQty = item.item.quantity,
                            recipeUnit = item.measureName,
                            packQty = product.quantity,
                            packUnit = product.item_unit
                        )
                        val lineTotal = product.price?.let { it * packs }
                        val isCurrent = product.uniqueId == item.item.productUniqueId
                        ListItem(
                            modifier = Modifier.clickable { onSelect(product) },
                            headlineContent = {
                                Text(
                                    text = product.productName,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = buildString {
                                        append(product.source?.ifBlank { "Unknown Store" } ?: "Unknown Store")
                                        if (product.quantity > 0) {
                                            append(" • ${formatQty(product.quantity)} ${product.item_unit ?: ""}".trimEnd())
                                        }
                                        append(" • Buy ${packs}×")
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            trailingContent = {
                                lineTotal?.let {
                                    Text(
                                        text = "${product.currency.ifBlank { "LKR" }} ${"%,.0f".format(it)}",
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        )
                        HorizontalDivider(thickness = 0.5.dp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
