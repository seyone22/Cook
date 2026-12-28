package com.seyone22.cook.ui.screen.ingredients.detail

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Link
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.seyone22.cook.R
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.IngredientImage
import com.seyone22.cook.data.model.IngredientProduct
import com.seyone22.cook.data.model.IngredientProductDetails
import com.seyone22.cook.data.model.Measure
import com.seyone22.cook.data.model.ShoppingList
import com.seyone22.cook.data.model.ShoppingListItem
import com.seyone22.cook.service.FoodRepoCategorizedProduct
import com.seyone22.cook.service.FoodRepoNutrition
import com.seyone22.cook.service.FoodRepoProductCategory
import com.seyone22.cook.service.FoodRepoRichDetail
import com.seyone22.cook.ui.AppViewModelProvider
import com.seyone22.cook.ui.common.dialog.action.DeleteDialogAction
import com.seyone22.cook.ui.navigation.NavigationDestination
import com.seyone22.cook.ui.screen.ingredients.IngredientsViewModel
import com.seyone22.cook.ui.common.dialog.GenericDialog
import kotlinx.coroutines.CoroutineScope
import java.util.Locale
import java.util.UUID

object IngredientDetailDestination : NavigationDestination {
    override val route = "Ingredient Details"
    override val titleRes = R.string.app_name
    override val routeId = 20
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IngredientDetailScreen(
    viewModel: IngredientsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    backStackEntry: String,
    coroutineScope: CoroutineScope = rememberCoroutineScope(),
    context: Context = LocalContext.current,
    navController: NavController
) {
    LaunchedEffect(Unit) {
        viewModel.fetchData()
    }

    val currentDialog by viewModel.currentDialog
    currentDialog?.let {
        GenericDialog(dialogAction = it, onDismiss = { viewModel.dismissDialog() })
    }

    val ingredientsViewState by viewModel.ingredientsViewState.collectAsState()
    val richDetail by viewModel.richDetail.collectAsState()
    val isEnriching by viewModel.isEnriching.collectAsState()

    val ingredient = ingredientsViewState.ingredients.find { i ->
        i != null && (i.id.toString() == backStackEntry || i.foodDbId == backStackEntry)
    }

    LaunchedEffect(ingredient?.id) {
        ingredient?.let { viewModel.loadFoodRepoDetail(it) }
    }

    val images = if (ingredient != null) {
        ingredientsViewState.ingredientImages.filter { i ->
            i != null && (i.ingredientId == ingredient.id || i.ingredientId.toString() == ingredient.foodDbId)
        }
    } else emptyList()
    val variants = if (ingredient != null) {
        ingredientsViewState.variants.filter { v ->
            v != null && (v.ingredientId == ingredient.id.toString() || v.ingredientId == ingredient.foodDbId)
        }
    } else emptyList()
    val measures = ingredientsViewState.measures

    Scaffold(topBar = {
        TopAppBar(
            modifier = Modifier.padding(0.dp),
            title = { Text(text = ingredient?.name ?: "") },
            navigationIcon = {
                Icon(
                    modifier = Modifier
                        .padding(16.dp, 0.dp, 24.dp, 0.dp)
                        .clickable { navController.popBackStack() },
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                )
            },
            actions = @Composable {
                var expanded by remember { mutableStateOf(false) }

                IconButton(
                    onClick = {
                        ingredient?.let { viewModel.loadFoodRepoDetail(it, forceRefresh = true) }
                    }
                ) {
                    Icon(imageVector = Icons.Default.Sync, contentDescription = "Sync FoodRepo")
                }

                IconButton(onClick = { expanded = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert, contentDescription = "More options"
                    )
                }

                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("Edit") }, onClick = {
                        expanded = false
                        if (ingredient != null) {
                            navController.navigate("Edit Ingredient/${ingredient.id}")
                        }
                    })
                    DropdownMenuItem(text = { Text("Sync FoodRepo") }, onClick = {
                        expanded = false
                        if (ingredient != null) {
                            viewModel.loadFoodRepoDetail(ingredient, forceRefresh = true)
                        } else {
                            Toast.makeText(context, "Ingredient not found", Toast.LENGTH_SHORT).show()
                        }
                    })
                }
            },
            scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        )
    }) { innerPadding ->
        LazyColumn(
            modifier = Modifier.padding(innerPadding),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            if (isEnriching) {
                item {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            if (ingredient != null) {
                val activeRich = richDetail?.takeIf {
                    it.foodDbId == ingredient.foodDbId || it.name.equals(ingredient.name, ignoreCase = true)
                }
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        val displayVariants = if (variants.isNotEmpty()) variants else activeRich?.products.orEmpty()
                        val fallbackImageUrl = ingredient.image.takeIf { it.isNotBlank() }
                            ?: activeRich?.imageUrl
                            ?: displayVariants.firstOrNull { !it?.image.isNullOrBlank() }?.image

                        HeaderImage(
                            images = images,
                            fallbackImageUrl = fallbackImageUrl,
                            ingredientName = ingredient.name,
                            subtitle = activeRich?.aliases?.take(3)?.joinToString(" • ")
                                ?.takeIf { it.isNotBlank() }
                                ?: activeRich?.pronunciation
                        )
                        Spacer(Modifier.height(10.dp))
                        IngredientOptionRow(
                            viewModel,
                            ingredientsViewState.shoppingLists,
                            ingredient,
                            ingredientsViewState.measures
                        )
                        Spacer(Modifier.height(12.dp))
                        IngredientDetails(ingredient, activeRich)
                    }
                }
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        val displayVariants = if (variants.isNotEmpty()) variants else activeRich?.products.orEmpty()
                        VariantsList(
                            list = displayVariants,
                            measures = measures,
                            categorizedProducts = activeRich?.categorizedProducts.orEmpty(),
                            categories = activeRich?.productCategories.orEmpty(),
                            resolvedFromLabel = activeRich?.resolvedFromLabel,
                            preferredProductUniqueId = ingredient.preferredProductUniqueId,
                            onTogglePreferred = { uniqueId ->
                                viewModel.togglePreferredProduct(ingredient, uniqueId)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteDialogAction(itemName: String, onDelete: () -> Unit) {
    TODO("Not yet implemented")
}

@Composable
fun IngredientOptionRow(
    viewModel: IngredientsViewModel,
    shoppingLists: List<ShoppingList?>,
    ingredient: Ingredient,
    measures: List<Measure?>
) {
    var x: Boolean by remember { mutableStateOf(true) }

    var showSubstituteDialog by remember { mutableStateOf(false) }
    var showVariantDialog by remember { mutableStateOf(false) }
    var showAddShoppingListDialog by remember { mutableStateOf(false) }

    if (showVariantDialog && ingredient.foodDbId != null) {
        NewVariantDialog(measures = measures, onConfirm = {
            viewModel.addVariant(ingredient.foodDbId, variant = it)
            showVariantDialog = false
            viewModel.fetchData()
        }, onDismiss = { showVariantDialog = false })
    }
    if (showSubstituteDialog) {
        NewSubstituteDialog(
            onConfirm = { showSubstituteDialog = false },
            onDismiss = { showSubstituteDialog = false })
    }
    if (showAddShoppingListDialog) {
        AddToShoppingListDialog(
            ingredientId = ingredient.id,
            shoppingLists = shoppingLists,
            measures = measures,
            onConfirm = {
                viewModel.addToShoppingList(it)
                showAddShoppingListDialog = false
            },
            onDismiss = { showAddShoppingListDialog = false })
    }

    LazyRow {
        item {
            AssistChip(modifier = Modifier.padding(0.dp, 0.dp, 8.dp, 0.dp), onClick = {
                showAddShoppingListDialog = true
            }, label = { Text("Add to Shopping list") }, leadingIcon = {
                Icon(
                    imageVector = Icons.Default.AddShoppingCart, contentDescription = null
                )
            })
        }
        item {
            AssistChip(
                modifier = Modifier.padding(0.dp, 0.dp, 8.dp, 0.dp),
                onClick = { showSubstituteDialog = true },
                label = { Text("Add Substitute") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.AlternateEmail, contentDescription = null
                    )
                })
        }
        item {
            AssistChip(modifier = Modifier.padding(0.dp, 0.dp, 8.dp, 0.dp), onClick = {
                showVariantDialog = true
            }, label = { Text("Add Variant") }, leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Tag, contentDescription = null
                )
            })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IngredientDetails(ingredient: Ingredient, rich: FoodRepoRichDetail? = null) {
    val context = LocalContext.current
    val dietaryFlags = rich?.dietaryFlags?.takeIf { it.isNotEmpty() } ?: ingredient.dietary_flags
    val flavorProfile = rich?.flavorProfile?.takeIf { it.isNotEmpty() } ?: ingredient.flavor_profile
    val cuisines = rich?.cuisine?.takeIf { it.isNotEmpty() } ?: ingredient.cuisine
    val countries = rich?.country?.takeIf { it.isNotEmpty() } ?: ingredient.country
    val regions = rich?.region?.takeIf { it.isNotEmpty() } ?: ingredient.region
    val comment = rich?.comment?.takeIf { it.isNotBlank() } ?: ingredient.comment.takeIf { it.isNotBlank() }
    val foodDbId = ingredient.foodDbId ?: rich?.foodDbId

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Quick tags: Dietary & Flavor
        if (dietaryFlags.isNotEmpty() || flavorProfile.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                dietaryFlags.forEach { flag ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = flag,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                flavorProfile.forEach { flavor ->
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = flavor,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // About / Comment
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            elevation = CardDefaults.elevatedCardElevation(2.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "About",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                val cleanComment = comment?.let {
                    androidx.core.text.HtmlCompat.fromHtml(
                        it,
                        androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT
                    ).toString().trim()
                }
                if (!cleanComment.isNullOrBlank()) {
                    Text(
                        text = cleanComment,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    Text(
                        text = "No notes available yet.",
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                val originParts = (countries + regions + cuisines).distinct().filter { it.isNotBlank() }
                if (originParts.isNotEmpty() || rich?.density != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    if (originParts.isNotEmpty()) {
                        Text(
                            text = "Origin & Cuisine: ${originParts.joinToString(" • ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    rich?.density?.let { d ->
                        Text(
                            text = "Density: ${String.format(Locale.US, "%.2f", d)} g/ml",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Nutrition Facts Card (Per 100g)
        rich?.nutrition?.let { nut ->
            NutritionFactsCard(nut)
        }

        // Substitutes & Pairings
        if (!rich?.substitutes.isNullOrEmpty() || !rich?.pairsWith.isNullOrEmpty()) {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                elevation = CardDefaults.elevatedCardElevation(2.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!rich?.substitutes.isNullOrEmpty()) {
                        Text(
                            text = "Substitutes",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            rich?.substitutes?.forEach { sub ->
                                SuggestionChip(onClick = {}, label = { Text(sub) })
                            }
                        }
                    }
                    if (!rich?.pairsWith.isNullOrEmpty()) {
                        Text(
                            text = "Pairs Well With",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            rich?.pairsWith?.take(12)?.forEach { pair ->
                                SuggestionChip(onClick = {}, label = { Text(pair) })
                            }
                        }
                    }
                }
            }
        }

        // FoodRepo link
        if (!foodDbId.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        val url = "https://food.seyone.dev/ingredients/$foodDbId"
                        val intent = android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(url)
                        )
                        context.startActivity(intent)
                    }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = "FoodRepo Link",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "View on FoodRepo",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun NutritionFactsCard(nutrition: FoodRepoNutrition) {
    val hasAny = listOf(
        nutrition.caloriesKcal,
        nutrition.proteinG,
        nutrition.fatG,
        nutrition.carbsG,
        nutrition.fiberG,
        nutrition.sugarG,
        nutrition.sodiumMg
    ).any { it != null }
    if (!hasAny) return

    fun fmtG(v: Double): String {
        val s = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
        return "${s}g"
    }

    fun dvPct(value: Double?, dailyMax: Double): String? {
        if (value == null || dailyMax <= 0.0) return null
        return "${kotlin.math.round((value / dailyMax) * 100.0).toInt()}%"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "Nutrition Facts",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Serving size: 100g",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface)

            nutrition.caloriesKcal?.let { cal ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Calories",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${cal.toInt()}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            HorizontalDivider(thickness = 6.dp, color = MaterialTheme.colorScheme.onSurface)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "% Daily Value*",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface)

            @Composable
            fun NutrientRow(
                label: String,
                amount: String,
                dv: String? = null,
                boldLabel: Boolean = true,
                indented: Boolean = false
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = if (indented) 16.dp else 0.dp, top = 5.dp, bottom = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (boldLabel) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = amount,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (dv != null) {
                        Text(
                            text = dv,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }

            nutrition.fatG?.let {
                NutrientRow("Total Fat", fmtG(it), dvPct(it, 78.0))
            }
            nutrition.sodiumMg?.let {
                NutrientRow("Sodium", "${it.toInt()}mg", dvPct(it, 2300.0))
            }
            nutrition.carbsG?.let {
                NutrientRow("Total Carbohydrate", fmtG(it), dvPct(it, 275.0))
            }
            nutrition.fiberG?.let {
                NutrientRow("Dietary Fiber", fmtG(it), dvPct(it, 28.0), boldLabel = false, indented = true)
            }
            nutrition.sugarG?.let {
                NutrientRow("Total Sugars", fmtG(it), null, boldLabel = false, indented = true)
            }
            nutrition.proteinG?.let {
                NutrientRow("Protein", fmtG(it), dvPct(it, 50.0))
            }

            HorizontalDivider(thickness = 4.dp, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "* The % Daily Value (DV) tells you how much a nutrient in a serving of food contributes to a daily diet. 2,000 calories a day is used for general nutrition advice.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeaderImage(
    images: List<IngredientImage?>,
    fallbackImageUrl: String? = null,
    ingredientName: String = "",
    subtitle: String? = null
) {
    var imageLoadFailed by remember(fallbackImageUrl) { mutableStateOf(false) }

    if ((images.isEmpty() && fallbackImageUrl.isNullOrBlank()) || (images.isEmpty() && imageLoadFailed)) {
        val gradient = Brush.linearGradient(
            colors = listOf(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            )
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(104.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(gradient)
                    .padding(16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restaurant,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = ingredientName.ifBlank { "Ingredient" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle?.takeIf { it.isNotBlank() } ?: "FoodRepo Ingredient Profile",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    } else if (images.isEmpty() && !fallbackImageUrl.isNullOrBlank()) {
        AsyncImage(
            model = fallbackImageUrl,
            contentDescription = ingredientName,
            contentScale = ContentScale.Crop,
            onError = { imageLoadFailed = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(200.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        )
    } else {
        HorizontalUncontainedCarousel(
            state = rememberCarouselState { images.size },
            itemWidth = if (images.size > 1) 320.dp else 400.dp,
            itemSpacing = 8.dp,
            contentPadding = PaddingValues(horizontal = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(200.dp),
        ) { i ->
            AsyncImage(
                model = images[i]?.imagePath,
                contentDescription = ingredientName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            )
        }
    }
}

@Composable
fun VariantsList(
    list: List<IngredientProduct?>,
    measures: List<Measure?>,
    categorizedProducts: List<FoodRepoCategorizedProduct> = emptyList(),
    categories: List<FoodRepoProductCategory> = emptyList(),
    resolvedFromLabel: String? = null,
    preferredProductUniqueId: String? = null,
    onTogglePreferred: ((String) -> Unit)? = null
) {
    var selectedCategory by remember(categories) { mutableStateOf("All") }

    val itemsWithCategory: List<Pair<IngredientProduct, String?>> = if (categorizedProducts.isNotEmpty()) {
        categorizedProducts.map { it.product to it.categoryName }
    } else {
        list.filterNotNull().map { it to null }
    }

    val filteredItems = (if (selectedCategory == "All") {
        itemsWithCategory
    } else {
        itemsWithCategory.filter { it.second.equals(selectedCategory, ignoreCase = true) }
    }).sortedByDescending { (prod, _) ->
        !preferredProductUniqueId.isNullOrBlank() && prod.uniqueId == preferredProductUniqueId
    }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            modifier = Modifier.padding(vertical = 8.dp),
            text = "Supermarket Prices & Variants",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )

        if (!resolvedFromLabel.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Text(
                    text = resolvedFromLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (categories.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                items(categories) { cat ->
                    val isAll = cat.id.equals("all", ignoreCase = true) || cat.name.equals("All", ignoreCase = true)
                    val isSelected = if (isAll) selectedCategory == "All" else selectedCategory.equals(cat.name, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            selectedCategory = if (isAll || isSelected) "All" else cat.name
                        },
                        label = { Text("${cat.name} (${cat.count})") }
                    )
                }
            }
        }

        filteredItems.forEach { (variant, categoryName) ->
            if (variant.productName.isNotBlank()) {
                val isPreferred = !preferredProductUniqueId.isNullOrBlank() && variant.uniqueId == preferredProductUniqueId
                VariantCard(
                    variant = variant,
                    measures = measures,
                    categoryName = categoryName,
                    isPreferred = isPreferred,
                    onTogglePreferred = if (onTogglePreferred != null && variant.uniqueId.isNotBlank()) {
                        { onTogglePreferred(variant.uniqueId) }
                    } else null
                )
            }
        }
        if (filteredItems.isEmpty()) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    modifier = Modifier.padding(16.dp),
                    text = if (selectedCategory != "All") {
                        "No products under \"$selectedCategory\"."
                    } else {
                        "No supermarket prices found for this ingredient yet."
                    },
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
fun VariantCard(
    variant: IngredientProduct,
    measures: List<Measure?>,
    categoryName: String? = null,
    isPreferred: Boolean = false,
    onTogglePreferred: (() -> Unit)? = null
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        border = if (isPreferred) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            CardDefaults.outlinedCardBorder()
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!variant.image.isNullOrBlank()) {
                AsyncImage(
                    model = variant.image,
                    contentDescription = variant.productName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = variant.productName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val qtyStr = if (variant.quantity > 0.0) {
                    val q = if (variant.quantity % 1.0 == 0.0) variant.quantity.toInt().toString()
                    else String.format(Locale.US, "%.1f", variant.quantity)
                    "$q ${variant.item_unit.orEmpty()}".trim()
                } else variant.item_unit.orEmpty()
                val meta = listOfNotNull(variant.source?.takeIf { it.isNotBlank() }, qtyStr.takeIf { it.isNotBlank() })
                    .joinToString(" • ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!categoryName.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = categoryName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            val priceVal = variant.price ?: 0.0
            Text(
                text = if (priceVal > 0.0) {
                    "${variant.currency?.takeIf { it.isNotBlank() } ?: "Rs."} ${String.format(Locale.US, "%.2f", priceVal)}"
                } else "—",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            if (onTogglePreferred != null) {
                IconButton(
                    onClick = onTogglePreferred,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (isPreferred) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = if (isPreferred) "Preferred product" else "Set as preferred product",
                        tint = if (isPreferred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewVariantDialog(
    measures: List<Measure?>, onConfirm: (IngredientProductDetails) -> Unit, onDismiss: () -> Unit
) {
    var variant by remember { mutableStateOf(IngredientProductDetails()) }

    AlertDialog(
        onDismissRequest = { onDismiss() },
        title = { Text(text = "Add new Variant") },
        text = {
            Column {
                // Section for Variants
                var measuresExpanded by remember { mutableStateOf(false) }

                Column {
                    OutlinedTextField(
                        modifier = Modifier.width(310.dp),
                        value = variant.variantName,
                        onValueChange = { newVariantName ->
                            variant = variant.copy(variantName = newVariantName)
                        },
                        label = { Text("Name") },
                    )
                    Column(
                        modifier = Modifier
                            .width(346.dp)
                            .padding(0.dp, 0.dp, 0.dp, 0.dp)
                    ) {
                        OutlinedTextField(
                            value = variant.brand,
                            onValueChange = { newVariantBrand ->
                                variant = variant.copy(brand = newVariantBrand)
                            },
                            label = { Text("Brand") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = variant.type,
                            onValueChange = { newVariantType ->
                                variant = variant.copy(type = newVariantType)
                            },
                            label = { Text("Purchased From") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row {
                            OutlinedTextField(
                                value = variant.price,
                                onValueChange = { newVariantPrice ->
                                    variant = variant.copy(price = newVariantPrice)
                                },
                                label = { Text("Price") },
                                modifier = Modifier
                                    .width(140.dp)
                                    .padding(0.dp, 0.dp, 8.dp, 0.dp),
                                keyboardOptions = KeyboardOptions.Default.copy(
                                    imeAction = ImeAction.Done, keyboardType = KeyboardType.Number
                                )
                            )
                            OutlinedTextField(
                                value = variant.quantity,
                                onValueChange = { newVariantQuantity ->
                                    variant = variant.copy(quantity = newVariantQuantity)
                                },
                                label = { Text("Per") },
                                modifier = Modifier
                                    .width(84.dp)
                                    .padding(0.dp, 0.dp, 8.dp, 0.dp),
                                keyboardOptions = KeyboardOptions.Default.copy(
                                    imeAction = ImeAction.Done, keyboardType = KeyboardType.Number
                                )
                            )

                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(variant) }) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        })
}

@Composable
fun NewSubstituteDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { onDismiss() },
        title = { Text(text = "Add new Substitute") },
        text = {

        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToShoppingListDialog(
    ingredientId: UUID,
    shoppingLists: List<ShoppingList?>,
    measures: List<Measure?>,
    onConfirm: (ShoppingListItem) -> Unit,
    onDismiss: () -> Unit
) {
    var shoppingListExpanded by remember { mutableStateOf(false) }
    var measuresExpanded by remember { mutableStateOf(false) }

    var selectedShoppingListIndex by remember { mutableIntStateOf(0) }
    var quantity by remember { mutableStateOf("") }
    var selectedMeasureId by remember { mutableLongStateOf(-1) }

    AlertDialog(
        onDismissRequest = { onDismiss() },
        title = { Text(text = "Add to a Shopping List") },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ExposedDropdownMenuBox(expanded = shoppingListExpanded, onExpandedChange = {
                        shoppingListExpanded = !shoppingListExpanded
                    }) {
                        OutlinedTextField(
                            modifier = Modifier
                                .padding(
                                    0.dp, 0.dp, 8.dp, 0.dp
                                )
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryEditable, true)
                                .clickable(enabled = true) {
                                    shoppingListExpanded = true
                                },
                            value = if (shoppingLists.isNotEmpty()) {
                                shoppingLists[selectedShoppingListIndex]?.name ?: ""
                            } else {
                                ""
                            },
                            readOnly = true,
                            onValueChange = { },
                            label = { Text("") },
                            singleLine = true,
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = shoppingListExpanded)
                            })

                        ExposedDropdownMenu(
                            expanded = shoppingListExpanded,
                            onDismissRequest = { shoppingListExpanded = false }) {
                            shoppingLists.forEachIndexed { index, shoppingList ->
                                shoppingList?.let {
                                    DropdownMenuItem(text = { Text(shoppingList.name) }, onClick = {
                                        selectedShoppingListIndex = index
                                        shoppingListExpanded = false
                                    })
                                }
                            }
                        }
                    }
                    Column(modifier = Modifier.align(Alignment.CenterVertically)) {
                        IconButton(
                            modifier = Modifier
                                .width(48.dp)
                                .height(48.dp),
                            onClick = { /*TODO*/ },
                            content = {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                )
                            })
                    }
                }
                Row {
                    OutlinedTextField(
                        modifier = Modifier
                            .width(64.dp)
                            .padding(0.dp, 0.dp, 8.dp, 0.dp),
                        value = quantity,
                        singleLine = true,
                        onValueChange = { newQty ->
                            quantity = newQty
                        },
                        label = { Text("No") },
                        keyboardOptions = KeyboardOptions.Default.copy(
                            imeAction = ImeAction.Next, keyboardType = KeyboardType.Number
                        )
                    )
                    ExposedDropdownMenuBox(expanded = measuresExpanded, onExpandedChange = {
                        measuresExpanded = !measuresExpanded
                    }) {
                        OutlinedTextField(
                            modifier = Modifier
                                .padding(
                                    0.dp, 0.dp, 8.dp, 0.dp
                                )
                                .menuAnchor(MenuAnchorType.PrimaryEditable, true)
                                .width(80.dp)
                                .clickable(enabled = true) {
                                    measuresExpanded = true
                                },
                            value = measures.find { m -> m?.id?.toInt() == selectedMeasureId.toInt() }?.abbreviation
                                ?: "",
                            readOnly = true,
                            onValueChange = { },
                            label = { Text("") },
                            singleLine = true,
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = measuresExpanded)
                            })

                        ExposedDropdownMenu(
                            expanded = measuresExpanded,
                            onDismissRequest = { measuresExpanded = false }) {
                            measures.forEach { measure ->
                                measure?.let {
                                    DropdownMenuItem(
                                        text = { Text(measure.abbreviation) },
                                        onClick = {
                                            selectedMeasureId = measure.id
                                            measuresExpanded = false
                                        })
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                shoppingLists[selectedShoppingListIndex]?.id?.let {
                    onConfirm(
                        ShoppingListItem(
                            0,
                            shoppingLists[selectedShoppingListIndex]?.id ?: -1,
                            ingredientId,
                            quantity.toDouble(),
                            selectedMeasureId
                        )
                    )
                }
            }) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        })
}