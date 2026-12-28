package com.seyone22.cook.ui.screen.chat

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.seyone22.cook.BuildConfig
import com.seyone22.cook.R
import com.seyone22.cook.data.model.KitchenMemory
import com.seyone22.cook.ui.AppViewModelProvider
import com.seyone22.cook.ui.navigation.NavigationDestination

object KitchenMemoryDestination : NavigationDestination {
    override val route = "Kitchen Memory"
    override val titleRes = R.string.app_name
    override val routeId = 26
}

val MEMORY_CATEGORIES = listOf("EQUIPMENT", "INGREDIENT", "PREFERENCE", "TECHNIQUE", "RECIPE_NOTE")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KitchenMemoryScreen(
    navController: NavController,
    viewModel: CookChatViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    val prefs = remember {
        context.getSharedPreferences(CookChatViewModel.PREFS_NAME, Context.MODE_PRIVATE)
    }
    var apiKeyInput by remember {
        mutableStateOf(
            prefs.getString(CookChatViewModel.KEY_COOK_CHAT_API_KEY, "") ?: ""
        )
    }

    var editingMemory by remember { mutableStateOf<KitchenMemory?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog) {
        MemoryEditDialog(
            title = "Add Kitchen Memory",
            initialCategory = "PREFERENCE",
            initialContent = "",
            onDismiss = { showAddDialog = false },
            onSave = { cat, content ->
                viewModel.addMemory(cat, content)
                showAddDialog = false
            }
        )
    }

    editingMemory?.let { target ->
        MemoryEditDialog(
            title = "Edit Kitchen Memory",
            initialCategory = target.category,
            initialContent = target.content,
            onDismiss = { editingMemory = null },
            onSave = { cat, content ->
                viewModel.updateMemory(target, cat, content)
                editingMemory = null
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kitchen Memory & AI") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        viewModel.resetDefaultMemories()
                        Toast.makeText(context, "Restored default kitchen profile", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Default.RestartAlt, contentDescription = "Reset defaults")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add Memory")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 88.dp)
        ) {
            // API Key Card (only prompt if no built-in key, or user expands override)
            item {
                val hasBuiltInKey = BuildConfig.COOK_CHAT_API_KEY.isNotBlank()
                var showOverride by remember { mutableStateOf(!hasBuiltInKey) }

                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text(
                                        text = "Cook Chat API (food.seyone.dev)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (hasBuiltInKey && !showOverride) {
                                        Text(
                                            text = if (apiKeyInput.isNotBlank()) "Custom override active" else "Built-in key active",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (hasBuiltInKey) {
                                TextButton(onClick = { showOverride = !showOverride }) {
                                    Text(if (showOverride) "Hide" else "Override")
                                }
                            }
                        }

                        if (showOverride) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (hasBuiltInKey) {
                                    "Leave blank to use the built-in key, or paste an override below."
                                } else {
                                    "Matches COOK_CHAT_API_KEY on Railway. Sent via X-Cook-App-Key header."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = apiKeyInput,
                                onValueChange = { apiKeyInput = it },
                                label = { Text("X-Cook-App-Key") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Button(onClick = {
                                    prefs.edit()
                                        .putString(CookChatViewModel.KEY_COOK_CHAT_API_KEY, apiKeyInput.trim())
                                        .apply()
                                    Toast.makeText(context, "Saved Cook Chat API Key", Toast.LENGTH_SHORT).show()
                                    if (hasBuiltInKey) showOverride = false
                                }) {
                                    Text("Save Key")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Persistent Kitchen Memories (${uiState.memories.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "Injected into every Cook AI thread. Tap any item to edit, or delete what you don't need.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
                Spacer(Modifier.height(6.dp))
            }

            items(uiState.memories, key = { it.id }) { memory ->
                ListItem(
                    modifier = Modifier.clickable { editingMemory = memory },
                    overlineContent = {
                        Text(
                            text = memory.category.replace("_", " "),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    headlineContent = { Text(memory.content) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { editingMemory = memory }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit")
                            }
                            IconButton(onClick = { viewModel.deleteMemory(memory) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun MemoryEditDialog(
    title: String,
    initialCategory: String,
    initialContent: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var category by remember { mutableStateOf(initialCategory) }
    var content by remember { mutableStateOf(initialContent) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MEMORY_CATEGORIES) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.replace("_", " ")) }
                        )
                    }
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("What should Cook AI remember?") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(category, content) },
                enabled = content.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
