package com.seyone22.cook.ui.screen.ingredients.composables

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.seyone22.cook.data.model.Ingredient
import com.seyone22.cook.data.model.IngredientImage

@Composable
fun IngredientListItem(
    ingredient: Ingredient,
    image: IngredientImage?,
    fallbackImageUrl: String?,
    modifier: Modifier = Modifier
) {
    val imageModel: Any? = when {
        image != null -> image.imagePath
        ingredient.image.isNotBlank() -> ingredient.image
        !fallbackImageUrl.isNullOrBlank() -> fallbackImageUrl
        else -> null
    }
    var imageFailed by remember(imageModel) { mutableStateOf(false) }

    Card(
        modifier = modifier.padding(6.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column {
            if (imageModel != null && !imageFailed) {
                AsyncImage(
                    model = imageModel,
                    contentScale = ContentScale.Crop,
                    contentDescription = ingredient.name,
                    onError = { imageFailed = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.2f)
                        .clip(RoundedCornerShape(16.dp, 16.dp, 0.dp, 0.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.2f)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = ingredient.name.take(1).uppercase(),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = ingredient.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!ingredient.category.isNullOrBlank() &&
                    !ingredient.category.equals("Uncategorized", ignoreCase = true)
                ) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = ingredient.category,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}