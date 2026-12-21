package me.rerere.rikkahub.ui.pages.setting.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFilter
import me.rerere.ai.provider.Model
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.rikkahub.R

internal fun Model.matchesFilter(filterText: String): Boolean {
    val filterKeywords = filterText.split(" ").filter { it.isNotBlank() }
    if (filterKeywords.isEmpty()) return true
    return filterKeywords.all { keyword ->
        modelId.contains(keyword, ignoreCase = true) || displayName.contains(keyword, ignoreCase = true)
    }
}

internal fun filterModels(models: List<Model>, filterText: String): List<Model> {
    return models.fastFilter { it.matchesFilter(filterText) }
}

@Composable
internal fun FloatingModelSearchPill(
    filterText: String,
    onFilterTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isImeVisible = WindowInsets.isImeVisible
    val searchWidthFraction by animateFloatAsState(
        targetValue = if (isImeVisible) 1f else 0.6f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "searchWidth",
    )
    TextField(
        value = filterText,
        onValueChange = onFilterTextChange,
        modifier = modifier
            .padding(bottom = 16.dp)
            .shadow(6.dp, CircleShape)
            .fillMaxWidth(searchWidthFraction),
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        leadingIcon = {
            Icon(HugeIcons.Search01, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        placeholder = {
            Text(
                text = stringResource(R.string.setting_provider_page_filter_placeholder),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingIcon = if (filterText.isNotEmpty()) {
            {
                Surface(
                    onClick = { onFilterTextChange("") },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Icon(
                        HugeIcons.Cancel01,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(6.dp),
                    )
                }
            }
        } else null,
        singleLine = true,
    )
}
