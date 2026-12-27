package com.example.car_logger.ui.components.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.activity.ActivityCategory

@Immutable
data class ActivityFilterState(
    val searchQuery: String,
    val availableCategories: List<ActivityCategory>,
    val selectedCategory: ActivityCategory,
    val availableYears: List<Int>,
    val selectedYear: Int?,
    val onlyAttachments: Boolean,
    val hasAnyAttachments: Boolean,
    val searchPlaceholder: String = "Search vehicle activity"
)

@Immutable
data class ActivityFilterCallbacks(
    val onSearchQueryChange: (String) -> Unit,
    val onSelectCategory: (ActivityCategory) -> Unit,
    val onSelectYear: (Int?) -> Unit,
    val onToggleOnlyAttachments: () -> Unit,
    val onClearFilters: () -> Unit
)

@Composable
fun ActivityFilterControls(
    state: ActivityFilterState,
    callbacks: ActivityFilterCallbacks,
    modifier: Modifier = Modifier,
    horizontalPadding: PaddingValues = PaddingValues(horizontal = 16.dp)
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = callbacks.onSearchQueryChange,
            placeholder = { Text(state.searchPlaceholder) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { callbacks.onSearchQueryChange("") }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                    }
                }
            },
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontalPadding),
            singleLine = true
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = horizontalPadding,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.availableCategories.size > 1) {
                items(state.availableCategories, key = { it.name }) { category ->
                    FilterChip(
                        selected = state.selectedCategory == category,
                        onClick = { callbacks.onSelectCategory(category) },
                        label = { Text(category.label) }
                    )
                }
            }
            if (state.availableYears.isNotEmpty()) {
                item(key = "all_years") {
                    FilterChip(
                        selected = state.selectedYear == null,
                        onClick = { callbacks.onSelectYear(null) },
                        label = { Text("All years") }
                    )
                }
                items(state.availableYears, key = { "year_$it" }) { year ->
                    FilterChip(
                        selected = state.selectedYear == year,
                        onClick = { callbacks.onSelectYear(if (state.selectedYear == year) null else year) },
                        label = { Text(year.toString()) }
                    )
                }
            }
            if (state.hasAnyAttachments || state.onlyAttachments) {
                item(key = "with_receipt") {
                    FilterChip(
                        selected = state.onlyAttachments,
                        onClick = callbacks.onToggleOnlyAttachments,
                        label = { Text("With receipt") },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.AttachFile,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}
