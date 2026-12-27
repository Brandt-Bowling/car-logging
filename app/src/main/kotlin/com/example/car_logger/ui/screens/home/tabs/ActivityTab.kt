package com.example.car_logger.ui.screens.home.tabs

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.activity.ActivityCategory
import com.example.car_logger.data.activity.ActivityFeedResult
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.ui.components.activity.ActivityCardCallbacks
import com.example.car_logger.ui.components.activity.ActivityDetailSheetsHost
import com.example.car_logger.ui.components.activity.ActivityEmptyState
import com.example.car_logger.ui.components.activity.ActivityFilterCallbacks
import com.example.car_logger.ui.components.activity.ActivityFilterControls
import com.example.car_logger.ui.components.activity.ActivityFilterState
import com.example.car_logger.ui.components.activity.ActivityItemCard
import com.example.car_logger.ui.components.activity.ActivityMutationActions
import com.example.car_logger.ui.theme.ExpressiveMotionTokens

@Immutable
data class ActivityTabActions(
    val onRecordClick: (MaintenanceRecord) -> Unit,
    val onRecordAttachmentClick: (MaintenanceRecord) -> Unit,
    val onFuelFillUpClick: (FuelFillUp) -> Unit,
    val onFuelAttachmentClick: (FuelFillUp) -> Unit,
    val mutations: ActivityMutationActions,
    val onViewVehicle: (Car) -> Unit
)

@Composable
fun ActivityTab(
    feed: ActivityFeedResult,
    cars: List<Car>,
    filterState: ActivityFilterState,
    filterCallbacks: ActivityFilterCallbacks,
    actions: ActivityTabActions,
    modifier: Modifier = Modifier
) {
    val carMap = remember(cars) { cars.associateBy { it.id } }
    var selectedDetailKey by remember { mutableStateOf<String?>(null) }

    val cardCallbacks = remember(actions) {
        ActivityCardCallbacks(
            onServiceClick = actions.onRecordClick,
            onServiceAttachmentClick = actions.onRecordAttachmentClick,
            onFuelClick = actions.onFuelFillUpClick,
            onFuelAttachmentClick = actions.onFuelAttachmentClick,
            onChargingClick = { selectedDetailKey = it.key },
            onTireClick = { selectedDetailKey = it.key },
            onTireAttachmentClick = actions.mutations.onTireAttachmentClick,
            onOdometerClick = { selectedDetailKey = it.key }
        )
    }

    val hasActiveFilters = filterState.searchQuery.isNotBlank() ||
        feed.effectiveCategory != ActivityCategory.ALL ||
        feed.effectiveSelectedYear != null ||
        filterState.onlyAttachments

    val showVehicleLabel = feed.effectiveSelectedCarId == null

    ActivityDetailSheetsHost(
        selectedItemKey = selectedDetailKey,
        feed = feed,
        cars = cars,
        actions = actions.mutations,
        onClearSelection = { selectedDetailKey = null },
        onViewVehicle = actions.onViewVehicle
    )

    Column(modifier = modifier.fillMaxSize()) {
        ActivityFilterControls(
            state = filterState,
            callbacks = filterCallbacks,
            modifier = Modifier.padding(top = 8.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val count = feed.filteredItems.size
            Text(
                text = "$count ${if (count == 1) "entry" else "entries"}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (hasActiveFilters) {
                TextButton(onClick = filterCallbacks.onClearFilters) {
                    Text("Clear filters")
                }
            }
        }

        if (feed.filteredItems.isEmpty()) {
            ActivityEmptyState(
                hasActiveFilters = hasActiveFilters,
                onClearFilters = filterCallbacks.onClearFilters,
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(feed.filteredItems, key = { it.key }) { item ->
                    ActivityItemCard(
                        item = item,
                        car = carMap[item.carId],
                        showVehicleLabel = showVehicleLabel,
                        callbacks = cardCallbacks,
                        modifier = Modifier.animateItem(
                            fadeInSpec = ExpressiveMotionTokens.ItemFadeSpring,
                            fadeOutSpec = ExpressiveMotionTokens.ItemFadeSpring,
                            placementSpec = ExpressiveMotionTokens.ItemPlacementSpring
                        )
                    )
                }
                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(80.dp))
                }
            }
        }
    }
}
