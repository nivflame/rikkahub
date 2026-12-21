package me.rerere.rikkahub.ui.pages.setting.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TonalToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFilter
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Tick01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.ai.ModelAbilityTag
import me.rerere.rikkahub.ui.components.ai.ModelModalityTag
import me.rerere.rikkahub.ui.components.ai.ModelTypeTag
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.utils.plus
import kotlin.uuid.Uuid

@Composable
fun SubagentModelPickerSheet(
    entries: List<Pair<ProviderSetting, Model>>,
    selectedIds: Set<Uuid>,
    onToggle: (Uuid) -> Unit,
    onSelectAll: (List<Uuid>) -> Unit,
    onDeselectAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
    ) {
        var filterText by remember { mutableStateOf("") }
        val filteredEntries = remember(entries, filterText) {
            entries.fastFilter { it.second.matchesFilter(filterText) }
        }
        val groups = remember(filteredEntries) {
            filteredEntries
                .groupBy { it.first.id }
                .map { (_, pairs) -> pairs.first().first to pairs.map { it.second } }
        }
        val allIds = remember(entries) { entries.map { it.second.id } }
        val allSelected = entries.isNotEmpty() && selectedIds == allIds.toSet()
        val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.9f).dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .padding(8.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Additional Models",
                    style = MaterialTheme.typography.titleMedium
                )
                TonalToggleButton(
                    checked = allSelected,
                    onCheckedChange = {
                        if (allSelected) onDeselectAll() else onSelectAll(entries.map { it.second.id })
                    },
                    shapes = ToggleButtonShapes(
                        shape = CircleShape,
                        pressedShape = CircleShape,
                        checkedShape = CircleShape,
                    ),
                ) {
                    if (allSelected) {
                        Icon(HugeIcons.Tick01, null)
                    } else {
                        Icon(HugeIcons.Add01, null)
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (allSelected) stringResource(
                            R.string.setting_provider_page_deselect_models
                        ) else stringResource(R.string.setting_provider_page_select_all)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                if (entries.isEmpty()) {
                    Text(
                        text = stringResource(R.string.model_list_no_providers),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(8.dp) + PaddingValues(bottom = 96.dp),
                    ) {
                        groups.forEach { (provider, models) ->
                            stickyHeader(key = "header:${provider.id}") {
                                Text(
                                    text = provider.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            items(
                                items = models,
                                key = { it.id }
                            ) { model ->
                                val selected = model.id in selectedIds
                                Card(
                                    onClick = { onToggle(model.id) },
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surface,
                                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface,
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp, horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            shape = MaterialTheme.shapes.small,
                                        ) {
                                            AutoAIIcon(
                                                name = model.modelId,
                                                modifier = Modifier
                                                    .padding(4.dp)
                                                    .size(32.dp)
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = model.displayName.ifBlank { model.modelId },
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                ModelTypeTag(model = model)
                                                ModelModalityTag(model = model)
                                                ModelAbilityTag(model = model)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    FloatingModelSearchPill(
                        filterText = filterText,
                        onFilterTextChange = { filterText = it },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}
