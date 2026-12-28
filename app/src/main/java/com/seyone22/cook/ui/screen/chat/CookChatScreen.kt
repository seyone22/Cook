package com.seyone22.cook.ui.screen.chat

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingBasket
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.seyone22.cook.R
import com.seyone22.cook.data.model.ChatMessage
import com.seyone22.cook.data.model.ChatRichCard
import com.seyone22.cook.data.model.ChatThread
import com.seyone22.cook.data.model.Recipe
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.SuggestedTimer
import com.seyone22.cook.service.TimerService
import com.seyone22.cook.ui.AppViewModelProvider
import com.seyone22.cook.ui.navigation.NavigationDestination
import com.seyone22.cook.ui.screen.home.HomeDestination
import com.seyone22.cook.ui.screen.home.detail.RecipeDetailDestination
import com.seyone22.cook.ui.screen.ingredients.IngredientsDestination
import com.seyone22.cook.ui.screen.shoppingList.detail.ShoppingListDetailDestination
import kotlinx.coroutines.launch
import java.io.File

object CookChatDestination : NavigationDestination {
    override val route = "Cook AI Chat"
    override val titleRes = R.string.app_name
    override val routeId = 25
}

private fun stripMarkdownForTts(raw: String): String {
    return raw
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("`([^`]*)`"), "$1")
        .replace(Regex("!\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("(^|\\n)\\s{0,3}#{1,6}\\s+"), "$1")
        .replace(Regex("(^|\\n)\\s{0,3}[-*•+]\\s+"), "$1")
        .replace(Regex("(\\*\\*|__|\\*|_|~~)"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookChatScreen(
    navController: NavController,
    initialRecipeId: String? = null,
    initialShoppingListId: Long? = null,
    initialScale: Double = 1.0,
    viewModel: CookChatViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var pendingImageUri by remember { mutableStateOf<Uri?>(null) }
    var cameraTempUri by remember { mutableStateOf<Uri?>(null) }

    var showModelMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showRecipePicker by remember { mutableStateOf(false) }
    var showShoppingListPicker by remember { mutableStateOf(false) }
    var threadToDelete by remember { mutableStateOf<ChatThread?>(null) }
    var editingUserMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var speakingMessageId by remember { mutableStateOf<Long?>(null) }

    val tts = remember(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = java.util.Locale.getDefault()
            }
        }
        instance
    }

    DisposableEffect(tts) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.observeChatWorker(context)
    }

    LaunchedEffect(initialRecipeId, initialShoppingListId, initialScale) {
        if (!initialRecipeId.isNullOrBlank() || (initialShoppingListId != null && initialShoppingListId > 0L)) {
            viewModel.initializeFromArgs(initialRecipeId, initialShoppingListId, initialScale)
        }
    }

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) pendingImageUri = uri
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && cameraTempUri != null) {
            pendingImageUri = cameraTempUri
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                inputText = if (inputText.isBlank()) spoken else "$inputText $spoken"
            }
        }
    }

    if (showRecipePicker) {
        RecipePickerDialog(
            recipes = uiState.allRecipes,
            onDismiss = { showRecipePicker = false },
            onSelect = { recipe ->
                viewModel.attachRecipe(recipe.id.toString(), 1.0)
                showRecipePicker = false
            }
        )
    }

    if (showShoppingListPicker) {
        ShoppingListPickerDialog(
            lists = uiState.allShoppingLists,
            onDismiss = { showShoppingListPicker = false },
            onSelect = { list ->
                viewModel.attachShoppingList(list.id)
                showShoppingListPicker = false
            }
        )
    }

    threadToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { threadToDelete = null },
            title = { Text("Delete chat?") },
            text = { Text("Delete \"${target.title}\"? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteThread(target)
                        threadToDelete = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { threadToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            var drawerSearchVisible by remember { mutableStateOf(false) }
            var drawerSearchQuery by remember { mutableStateOf("") }
            var drawerFilter by remember { mutableStateOf("All") } // All, Recipes, Lists

            val filteredThreads = remember(uiState.threads, drawerSearchQuery, drawerFilter) {
                uiState.threads.filter { t ->
                    val matchesQuery = drawerSearchQuery.isBlank() ||
                        t.title.contains(drawerSearchQuery, ignoreCase = true)
                    val matchesFilter = when (drawerFilter) {
                        "Recipes" -> t.groundedRecipeId != null
                        "Lists" -> t.groundedShoppingListId != null
                        else -> true
                    }
                    matchesQuery && matchesFilter
                }
            }

            ModalDrawerSheet(
                modifier = Modifier.widthIn(max = 316.dp),
                drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header: Cook AI + Search + Close
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Cook AI",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                drawerSearchVisible = !drawerSearchVisible
                                if (!drawerSearchVisible) drawerSearchQuery = ""
                            }) {
                                Icon(Icons.Default.Search, contentDescription = "Search chats")
                            }
                            IconButton(onClick = {
                                coroutineScope.launch { drawerState.close() }
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Close sidebar")
                            }
                        }
                    }

                    if (drawerSearchVisible) {
                        OutlinedTextField(
                            value = drawerSearchQuery,
                            onValueChange = { drawerSearchQuery = it },
                            placeholder = { Text("Search chats...") },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            trailingIcon = {
                                if (drawerSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { drawerSearchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }

                    // Quick App Shortcuts (Gemini-style Library / Tools list)
                    NavigationDrawerItem(
                        label = { Text("Recipes") },
                        selected = false,
                        icon = { Icon(Icons.Default.RestaurantMenu, contentDescription = null) },
                        shape = RoundedCornerShape(28.dp),
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            navController.navigate(HomeDestination.route)
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        label = { Text("Ingredients") },
                        selected = false,
                        icon = { Icon(Icons.Default.ShoppingBasket, contentDescription = null) },
                        shape = RoundedCornerShape(28.dp),
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            navController.navigate(IngredientsDestination.route)
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        label = { Text("Shopping Lists") },
                        selected = false,
                        icon = { Icon(Icons.Default.ShoppingBag, contentDescription = null) },
                        shape = RoundedCornerShape(28.dp),
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            navController.navigate("Shopping List")
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        label = { Text("Kitchen Memory (${uiState.memories.size})") },
                        selected = false,
                        icon = { Icon(Icons.Default.Psychology, contentDescription = null) },
                        shape = RoundedCornerShape(28.dp),
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            navController.navigate(KitchenMemoryDestination.route)
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

                    // Recent Chats header + Filter toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (drawerFilter == "All") "All" else "Filtered: $drawerFilter",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(onClick = {
                            drawerFilter = when (drawerFilter) {
                                "All" -> "Recipes"
                                "Recipes" -> "Lists"
                                else -> "All"
                            }
                        }) {
                            Icon(
                                Icons.Default.FilterList,
                                contentDescription = "Filter chats",
                                tint = if (drawerFilter != "All") MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        if (filteredThreads.isEmpty()) {
                            item {
                                Text(
                                    text = if (drawerSearchQuery.isNotBlank() || drawerFilter != "All") {
                                        "No matching conversations."
                                    } else {
                                        "No conversations yet. Start a chat to ask about recipes, bakes, or prices!"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        } else {
                            items(filteredThreads, key = { it.id }) { thread ->
                                val isSelected = thread.id == uiState.activeThread?.id
                                NavigationDrawerItem(
                                    label = {
                                        Text(
                                            text = thread.title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    selected = isSelected,
                                    shape = RoundedCornerShape(28.dp),
                                    onClick = {
                                        viewModel.selectThread(thread.id)
                                        coroutineScope.launch { drawerState.close() }
                                    },
                                    badge = {
                                        IconButton(
                                            onClick = { threadToDelete = thread },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Delete thread",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Bottom bar: Settings button + primary Chat pill button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FilledIconButton(
                            onClick = {
                                coroutineScope.launch { drawerState.close() }
                                navController.navigate("Settings/General")
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings")
                        }

                        Button(
                            onClick = {
                                viewModel.startNewChat()
                                coroutineScope.launch { drawerState.close() }
                            },
                            shape = RoundedCornerShape(28.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Chat")
                        }
                    }
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Transparent,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                        )
                    )
                )
        ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    ),
                    navigationIcon = {
                        IconButton(onClick = {
                            keyboardController?.hide()
                            coroutineScope.launch { drawerState.open() }
                        }) {
                            Icon(Icons.Default.Menu, contentDescription = "Threads")
                        }
                    },
                    title = {
                        Box {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showModelMenu = true }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "Cook AI",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Hydrogen",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Switch model",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showModelMenu,
                                onDismissRequest = { showModelMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Gemini 4 Hydrogen") },
                                    onClick = {
                                        viewModel.setModel("gemini-4-hydrogen")
                                        showModelMenu = false
                                    }
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.startNewChat() }) {
                            Icon(Icons.Default.Edit, contentDescription = "New Chat")
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Ground a Recipe") },
                                    leadingIcon = { Icon(Icons.Default.RestaurantMenu, null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showRecipePicker = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Ground a Shopping List") },
                                    leadingIcon = { Icon(Icons.Default.ShoppingBag, null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showShoppingListPicker = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Kitchen Memory & API Key") },
                                    leadingIcon = { Icon(Icons.Default.Psychology, null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        navController.navigate(KitchenMemoryDestination.route)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Back to More") },
                                    onClick = {
                                        showOverflowMenu = false
                                        navController.popBackStack()
                                    }
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    editingUserMessage?.let { editing ->
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = "Editing message",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingUserMessage = null
                                        inputText = ""
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Cancel edit", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    // Pending photo thumbnail
                    pendingImageUri?.let { uri ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 6.dp, start = 4.dp)
                        ) {
                            Box {
                                AsyncImage(
                                    model = uri,
                                    contentDescription = "Attached photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                IconButton(
                                    onClick = { pendingImageUri = null },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(22.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove photo",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Floating Gemini-style pill composer
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Box {
                                IconButton(onClick = { showAttachMenu = true }) {
                                    Icon(Icons.Default.Add, contentDescription = "Attach")
                                }
                                DropdownMenu(
                                    expanded = showAttachMenu,
                                    onDismissRequest = { showAttachMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Take Photo") },
                                        leadingIcon = { Icon(Icons.Default.CameraAlt, null) },
                                        onClick = {
                                            showAttachMenu = false
                                            val file = File(context.cacheDir, "chat_cam_${System.currentTimeMillis()}.jpg")
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.provider",
                                                file
                                            )
                                            cameraTempUri = uri
                                            cameraLauncher.launch(uri)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Photo from Gallery") },
                                        leadingIcon = { Icon(Icons.Default.PhotoLibrary, null) },
                                        onClick = {
                                            showAttachMenu = false
                                            galleryLauncher.launch("image/*")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Attach Recipe") },
                                        leadingIcon = { Icon(Icons.Default.RestaurantMenu, null) },
                                        onClick = {
                                            showAttachMenu = false
                                            showRecipePicker = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Attach Shopping List") },
                                        leadingIcon = { Icon(Icons.Default.ShoppingBag, null) },
                                        onClick = {
                                            showAttachMenu = false
                                            showShoppingListPicker = true
                                        }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it.take(8000) },
                                placeholder = { Text("Ask Cook AI...") },
                                maxLines = 4,
                                supportingText = if (inputText.length > 6000) {
                                    { Text("${inputText.length}/8000") }
                                } else null,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent,
                                    disabledBorderColor = Color.Transparent
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = {
                                    if (inputText.isNotBlank() || pendingImageUri != null) {
                                        val editing = editingUserMessage
                                        if (editing != null) {
                                            viewModel.editAndResend(context, editing, inputText)
                                            editingUserMessage = null
                                        } else {
                                            viewModel.sendMessage(context, inputText, pendingImageUri)
                                        }
                                        inputText = ""
                                        pendingImageUri = null
                                    }
                                }),
                                modifier = Modifier.weight(1f)
                            )

                            if (inputText.isBlank() && pendingImageUri == null) {
                                IconButton(onClick = {
                                    runCatching {
                                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                            putExtra(
                                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                            )
                                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask Cook AI...")
                                        }
                                        speechLauncher.launch(intent)
                                    }.onFailure {
                                        Toast.makeText(context, "Speech input unavailable", Toast.LENGTH_SHORT).show()
                                    }
                                }) {
                                    Icon(Icons.Default.Mic, contentDescription = "Voice input")
                                }
                            } else {
                                FilledIconButton(
                                    enabled = !uiState.isSending,
                                    onClick = {
                                        val editing = editingUserMessage
                                        if (editing != null) {
                                            viewModel.editAndResend(context, editing, inputText)
                                            editingUserMessage = null
                                        } else {
                                            viewModel.sendMessage(context, inputText, pendingImageUri)
                                        }
                                        inputText = ""
                                        pendingImageUri = null
                                    },
                                    shape = CircleShape,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    if (uiState.isSending) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.ArrowUpward,
                                            contentDescription = "Send",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                // Always-on Grounding Bar (Recipe / Shopping List chips)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.groundedRecipe?.let { recipe ->
                        item {
                            InputChip(
                                selected = true,
                                onClick = { showRecipePicker = true },
                                label = {
                                    Text(
                                        text = recipe.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.RestaurantMenu, null, modifier = Modifier.size(16.dp))
                                },
                                trailingIcon = {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Detach recipe",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { viewModel.attachRecipe(null) }
                                    )
                                }
                            )
                        }
                    } ?: item {
                        AssistChip(
                            onClick = { showRecipePicker = true },
                            label = { Text("+ Ground Recipe") },
                            leadingIcon = {
                                Icon(Icons.Default.RestaurantMenu, null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }

                    uiState.groundedShoppingList?.let { list ->
                        item {
                            InputChip(
                                selected = true,
                                onClick = { showShoppingListPicker = true },
                                label = {
                                    Text(
                                        text = list.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.ShoppingBag, null, modifier = Modifier.size(16.dp))
                                },
                                trailingIcon = {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Detach shopping list",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { viewModel.attachShoppingList(null) }
                                    )
                                }
                            )
                        }
                    } ?: item {
                        AssistChip(
                            onClick = { showShoppingListPicker = true },
                            label = { Text("+ Ground List") },
                            leadingIcon = {
                                Icon(Icons.Default.ShoppingBag, null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }

                // Error banner if API fails
                uiState.errorMessage?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { viewModel.retryLastMessage(context) },
                                enabled = !uiState.isSending,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "Retry",
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            IconButton(onClick = { viewModel.clearError() }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Message stream or empty welcome screen
                if (uiState.messages.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.Start
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "What are we baking today?",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Grounded in ${uiState.memories.size} kitchen memories${
                                uiState.groundedRecipe?.let { " • ${it.name}" } ?: ""
                            }. Snap a photo mid-bake or ask for sub-recipe math.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        val starters = listOf(
                            "Only frangipane x2 — how much butter?",
                            "Check Highland butter price at Keells",
                            "What oven temp for blind baking in my National oven?"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            starters.forEach { prompt ->
                                Surface(
                                    onClick = { viewModel.sendMessage(context, prompt, null) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(uiState.messages, key = { it.id }) { msg ->
                            ChatMessageBubble(
                                message = msg,
                                savedMemories = viewModel.decodeSavedMemories(msg.savedMemoriesJson),
                                suggestedTimers = viewModel.decodeSuggestedTimers(msg.suggestedTimersJson),
                                richCards = viewModel.decodeRichCards(msg.richCardsJson),
                                isSpeaking = speakingMessageId == msg.id,
                                onCopy = { text ->
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Cook AI", text))
                                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                },
                                onShare = { text ->
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share via"))
                                },
                                onEditUserMessage = {
                                    editingUserMessage = msg
                                    inputText = msg.text
                                },
                                onRegenerate = {
                                    viewModel.regenerateResponse(context, msg)
                                },
                                onToggleSpeak = { text ->
                                    if (speakingMessageId == msg.id) {
                                        tts.stop()
                                        speakingMessageId = null
                                    } else {
                                        tts.stop()
                                        tts.speak(stripMarkdownForTts(text), TextToSpeech.QUEUE_FLUSH, null, "msg_${msg.id}")
                                        speakingMessageId = msg.id
                                    }
                                },
                                onStartTimer = { timer ->
                                    TimerService.addTimer(context, timer.seconds.toLong(), timer.label)
                                    Toast.makeText(context, "Started timer: ${timer.label}", Toast.LENGTH_SHORT).show()
                                },
                                onToggleRichCardItem = { cardIdx, itemIdx ->
                                    viewModel.toggleRichCardItem(msg, cardIdx, itemIdx)
                                },
                                onOpenRecipe = { rid ->
                                    navController.navigate("${RecipeDetailDestination.route}/$rid")
                                },
                                onOpenShoppingList = { lid ->
                                    navController.navigate("${ShoppingListDetailDestination.route}/$lid")
                                },
                                onGroundRecipe = { rid ->
                                    viewModel.attachRecipe(rid, 1.0)
                                },
                                onGroundShoppingList = { lid ->
                                    viewModel.attachShoppingList(lid)
                                },
                                onConfirmDelete = { cardIdx ->
                                    viewModel.confirmDeleteAction(msg, cardIdx)
                                },
                                onCancelDelete = { cardIdx ->
                                    viewModel.cancelDeleteAction(msg, cardIdx)
                                }
                            )
                        }
                        if (uiState.isSending) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    border = androidx.compose.foundation.BorderStroke(
                                        0.5.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Text(
                                                text = uiState.progressStatus ?: "Thinking...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val recentSteps = uiState.progressSteps.takeLast(3)
                                        if (recentSteps.isNotEmpty()) {
                                            recentSteps.forEach { stepLine ->
                                                Text(
                                                    text = stepLine,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(start = 22.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (uiState.messages.lastOrNull()?.role == "user") {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    AssistChip(
                                        onClick = { viewModel.retryLastMessage(context) },
                                        label = { Text("Retry") },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (listState.canScrollForward) {
                        Surface(
                            onClick = {
                                coroutineScope.launch {
                                    if (uiState.messages.isNotEmpty()) {
                                        listState.animateScrollToItem(uiState.messages.lastIndex)
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            tonalElevation = 6.dp,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp)
                                .size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Scroll to bottom",
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    savedMemories: List<String>,
    suggestedTimers: List<SuggestedTimer>,
    richCards: List<ChatRichCard>,
    isSpeaking: Boolean,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onEditUserMessage: () -> Unit,
    onRegenerate: () -> Unit,
    onToggleSpeak: (String) -> Unit,
    onStartTimer: (SuggestedTimer) -> Unit,
    onToggleRichCardItem: (Int, Int) -> Unit,
    onOpenRecipe: (String) -> Unit,
    onOpenShoppingList: (Long) -> Unit,
    onGroundRecipe: (String) -> Unit,
    onGroundShoppingList: (Long) -> Unit,
    onConfirmDelete: (Int) -> Unit,
    onCancelDelete: (Int) -> Unit
) {
    val isUser = message.role == "user"
    if (isUser) {
        var showUserMenu by remember { mutableStateOf(false) }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End
        ) {
            if (!message.imageUri.isNullOrBlank()) {
                AsyncImage(
                    model = Uri.parse(message.imageUri),
                    contentDescription = "User photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(160.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .padding(bottom = 6.dp)
                )
            }
            if (message.text.isNotBlank()) {
                Box {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .widthIn(max = 300.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { showUserMenu = true }
                            )
                    ) {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showUserMenu,
                        onDismissRequest = { showUserMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Copy") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                            onClick = {
                                showUserMenu = false
                                onCopy(message.text)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = {
                                showUserMenu = false
                                onEditUserMessage()
                            }
                        )
                    }
                }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Memory saved pills
            if (savedMemories.isNotEmpty()) {
                savedMemories.forEach { mem ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                Icons.Default.Psychology,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Remembered: $mem",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            // Formatted assistant text (selectable for partial copy)
            SelectionContainer {
                FormattedAssistantText(message.text)
            }

            // Rich interactive cards (Recipes, Shopping Lists, Checklists, Directory, Delete Confirm)
            if (richCards.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                richCards.forEachIndexed { cardIdx, card ->
                    CookChatRichCardView(
                        card = card,
                        onToggleItem = { itemIdx -> onToggleRichCardItem(cardIdx, itemIdx) },
                        onOpenRecipe = onOpenRecipe,
                        onOpenShoppingList = onOpenShoppingList,
                        onGroundRecipe = onGroundRecipe,
                        onGroundShoppingList = onGroundShoppingList,
                        onConfirmDelete = { onConfirmDelete(cardIdx) },
                        onCancelDelete = { onCancelDelete(cardIdx) }
                    )
                }
            }

            // Suggested Timer Chips
            if (suggestedTimers.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(suggestedTimers) { timer ->
                        val mins = timer.seconds / 60
                        val label = if (mins > 0) "${timer.label} (${mins}m)" else "${timer.label} (${timer.seconds}s)"
                        AssistChip(
                            onClick = { onStartTimer(timer) },
                            label = { Text(label) },
                            leadingIcon = {
                                Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }

            // Action row (Share, Copy, Regenerate, Read Aloud)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                IconButton(
                    onClick = { onShare(message.text) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.Default.Share,
                        contentDescription = "Share",
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { onCopy(message.text) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = "Copy",
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRegenerate,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Regenerate",
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = { onToggleSpeak(message.text) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Default.Stop else Icons.Default.VolumeUp,
                        contentDescription = if (isSpeaking) "Stop reading" else "Read aloud",
                        modifier = Modifier.size(18.dp),
                        tint = if (isSpeaking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FormattedAssistantText(raw: String) {
    val codeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val codeFg = MaterialTheme.colorScheme.onSurface
    val annotated = remember(raw, codeBg, codeFg) {
        buildAnnotatedString {
            val lines = raw.lines()
            lines.forEachIndexed { lineIdx, line ->
                val cleanLine = when {
                    line.startsWith("### ") -> line.removePrefix("### ")
                    line.startsWith("## ") -> line.removePrefix("## ")
                    line.startsWith("* ") -> "• " + line.removePrefix("* ")
                    line.startsWith("- ") -> "• " + line.removePrefix("- ")
                    else -> line
                }
                val isHeading = line.startsWith("## ") || line.startsWith("### ")
                if (isHeading) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        appendInlineFormatted(cleanLine, codeBg, codeFg)
                    }
                } else {
                    appendInlineFormatted(cleanLine, codeBg, codeFg)
                }
                if (lineIdx < lines.lastIndex) append("\n")
            }
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyLarge
    )
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.appendInlineFormatted(
    text: String,
    codeBg: Color,
    codeFg: Color
) {
    val boldParts = text.split("**")
    boldParts.forEachIndexed { boldIdx, boldSegment ->
        val isBold = boldIdx % 2 == 1
        val codeParts = boldSegment.split("`")
        codeParts.forEachIndexed { codeIdx, segment ->
            if (segment.isEmpty()) return@forEachIndexed
            val isCode = codeIdx % 2 == 1 && codeParts.size > 2
            val style = when {
                isCode -> SpanStyle(
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium,
                    background = codeBg,
                    color = codeFg
                )
                isBold -> SpanStyle(fontWeight = FontWeight.Bold)
                else -> null
            }
            if (style != null) {
                withStyle(style) { append(segment) }
            } else {
                append(segment)
            }
        }
    }
}

@Composable
private fun RecipePickerDialog(
    recipes: List<Recipe>,
    onDismiss: () -> Unit,
    onSelect: (Recipe) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ground a Recipe") },
        text = {
            if (recipes.isEmpty()) {
                Text("No recipes saved yet.")
            } else {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(recipes) { recipe ->
                        ListItem(
                            modifier = Modifier.clickable { onSelect(recipe) },
                            headlineContent = { Text(recipe.name) },
                            leadingContent = { Icon(Icons.Default.RestaurantMenu, null) }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun ShoppingListPickerDialog(
    lists: List<ShoppingList>,
    onDismiss: () -> Unit,
    onSelect: (ShoppingList) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ground a Shopping List") },
        text = {
            if (lists.isEmpty()) {
                Text("No shopping lists saved yet.")
            } else {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(lists) { list ->
                        ListItem(
                            modifier = Modifier.clickable { onSelect(list) },
                            headlineContent = { Text(list.name) },
                            leadingContent = { Icon(Icons.Default.ShoppingBag, null) }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
