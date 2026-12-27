package com.example.car_logger.ui.screens.vehicledetails.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.VehicleCostHistory
import com.example.car_logger.data.insights.VehicleFuelMetrics
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import com.example.car_logger.ui.components.activity.ActivityCardCallbacks
import com.example.car_logger.ui.components.activity.ActivityDetailSheetsHost
import com.example.car_logger.ui.components.activity.ActivityEmptyState
import com.example.car_logger.ui.components.activity.ActivityFilterCallbacks
import com.example.car_logger.ui.components.activity.ActivityFilterControls
import com.example.car_logger.ui.components.activity.ActivityFilterState
import com.example.car_logger.ui.components.activity.ActivityItemCard
import com.example.car_logger.ui.components.activity.ActivityMutationActions
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleCostHistoryCard
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleHeroCard
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoGrid
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoState
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleTireHealthCard
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import java.util.Locale

@Immutable
data class VehicleOverviewState(
    val car: Car,
    val records: List<MaintenanceRecord>,
    val costHistory: VehicleCostHistory,
    val bentoState: VehicleInsightsBentoState,
    val bentoGranularity: InsightsTimeGranularity,
    val activeTire: Tire?,
    val fuelFillUps: List<FuelFillUp> = emptyList(),
    val fuelMetrics: VehicleFuelMetrics? = null,
    val allCars: List<Car> = emptyList(),
    val activityFeed: ActivityFeedResult = ActivityFeedResult.EMPTY,
    val activityFilterState: ActivityFilterState = ActivityFilterState(
        searchQuery = "",
        availableCategories = listOf(ActivityCategory.ALL, ActivityCategory.SERVICE),
        selectedCategory = ActivityCategory.ALL,
        availableYears = emptyList(),
        selectedYear = null,
        onlyAttachments = false,
        hasAnyAttachments = false,
        searchPlaceholder = "Search activity history"
    )
)

@Immutable
data class VehicleOverviewActions(
    val onSelectBentoGranularity: (InsightsTimeGranularity) -> Unit,
    val onOpenPhotoCustomizer: () -> Unit,
    val onEditVinClick: () -> Unit,
    val onEditLicensePlateClick: () -> Unit,
    val onLogRotationClick: () -> Unit,
    val onEditIntervalClick: () -> Unit,
    val onInstallNewTireClick: () -> Unit,
    val onRecordClick: (MaintenanceRecord) -> Unit,
    val onAttachmentClick: (MaintenanceRecord) -> Unit,
    val onLogFuelClick: () -> Unit = {},
    val onFuelFillUpClick: (FuelFillUp) -> Unit = {},
    val onFuelAttachmentClick: (FuelFillUp) -> Unit = {},
    val activityFilterCallbacks: ActivityFilterCallbacks = ActivityFilterCallbacks(
        onSearchQueryChange = {},
        onSelectCategory = {},
        onSelectYear = {},
        onToggleOnlyAttachments = {},
        onClearFilters = {}
    ),
    val activityMutations: ActivityMutationActions = ActivityMutationActions()
)

@Composable
fun VehicleOverviewTab(
    state: VehicleOverviewState,
    actions: VehicleOverviewActions,
    modifier: Modifier = Modifier
) {
    val car = state.car
    val feed = state.activityFeed
    val filterState = state.activityFilterState
    var selectedDetailKey by remember { mutableStateOf<String?>(null) }

    val activePeriodMetrics = remember(state.bentoState, state.bentoGranularity) {
        state.bentoState.metricsFor(state.bentoGranularity)
    }

    val cardCallbacks = remember(actions) {
        ActivityCardCallbacks(
            onServiceClick = actions.onRecordClick,
            onServiceAttachmentClick = actions.onAttachmentClick,
            onFuelClick = actions.onFuelFillUpClick,
            onFuelAttachmentClick = actions.onFuelAttachmentClick,
            onChargingClick = { selectedDetailKey = it.key },
            onTireClick = { selectedDetailKey = it.key },
            onTireAttachmentClick = actions.activityMutations.onTireAttachmentClick,
            onOdometerClick = { selectedDetailKey = it.key }
        )
    }

    val hasActiveFilters = filterState.searchQuery.isNotBlank() ||
        feed.effectiveCategory != ActivityCategory.ALL ||
        feed.effectiveSelectedYear != null ||
        filterState.onlyAttachments

    ActivityDetailSheetsHost(
        selectedItemKey = selectedDetailKey,
        feed = feed,
        cars = state.allCars.ifEmpty { listOf(car) },
        actions = actions.activityMutations,
        onClearSelection = { selectedDetailKey = null },
        onViewVehicle = null
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "hero") {
            VehicleHeroCard(
                car = car,
                onOpenPhotoCustomizer = actions.onOpenPhotoCustomizer,
                onEditVinClick = actions.onEditVinClick,
                onEditLicensePlateClick = actions.onEditLicensePlateClick,
                dailyRate = activePeriodMetrics.dailyRate.takeIf { activePeriodMetrics.hasOdometerData }
            )
        }

        item(key = "bento") {
            VehicleInsightsBentoGrid(
                state = state.bentoState,
                granularity = state.bentoGranularity,
                onSelectGranularity = actions.onSelectBentoGranularity
            )
        }

        item(key = "tires") {
            VehicleTireHealthCard(
                car = car,
                activeTire = state.activeTire,
                records = state.records,
                onLogRotationClick = actions.onLogRotationClick,
                onEditIntervalClick = actions.onEditIntervalClick,
                onInstallNewTireClick = actions.onInstallNewTireClick
            )
        }

        item(key = "cost_history") {
            VehicleCostHistoryCard(
                costHistory = state.costHistory,
                selectedYear = filterState.selectedYear,
                onSelectYear = actions.activityFilterCallbacks.onSelectYear
            )
        }

        if (!car.isEv) {
            item(key = "fuel_summary") {
                VehicleFuelSummaryCard(
                    fuelMetrics = state.fuelMetrics,
                    fillUpCount = state.fuelFillUps.size,
                    lifetimeSpendFallback = state.fuelFillUps.sumOf { it.totalCost },
                    onLogFuelClick = actions.onLogFuelClick
                )
            }
        }

        item(key = "activity_filters") {
            ActivityFilterControls(
                state = filterState,
                callbacks = actions.activityFilterCallbacks,
                horizontalPadding = PaddingValues(horizontal = 0.dp)
            )
        }

        item(key = "activity_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (feed.effectiveSelectedYear != null) {
                        "${feed.effectiveSelectedYear} activity"
                    } else {
                        "Activity history"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasActiveFilters) {
                        TextButton(onClick = actions.activityFilterCallbacks.onClearFilters) {
                            Text("Clear")
                        }
                    }
                    val count = feed.filteredItems.size
                    Text(
                        text = "$count ${if (count == 1) "entry" else "entries"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (feed.filteredItems.isEmpty()) {
            item(key = "activity_empty") {
                ActivityEmptyState(
                    hasActiveFilters = hasActiveFilters,
                    onClearFilters = actions.activityFilterCallbacks.onClearFilters,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        } else {
            items(feed.filteredItems, key = { it.key }) { item ->
                ActivityItemCard(
                    item = item,
                    car = car,
                    showVehicleLabel = false,
                    callbacks = cardCallbacks,
                    modifier = Modifier.animateItem(
                        fadeInSpec = ExpressiveMotionTokens.ItemFadeSpring,
                        fadeOutSpec = ExpressiveMotionTokens.ItemFadeSpring,
                        placementSpec = ExpressiveMotionTokens.ItemPlacementSpring
                    )
                )
            }
        }

        item(key = "toolbar_spacer") {
            Spacer(modifier = Modifier.height(96.dp))
        }
    }
}

@Composable
private fun VehicleFuelSummaryCard(
    fuelMetrics: VehicleFuelMetrics?,
    fillUpCount: Int,
    lifetimeSpendFallback: Double,
    onLogFuelClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.LocalGasStation,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Fuel summary",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                FilledTonalButton(onClick = onLogFuelClick) {
                    Text("Log fuel")
                }
            }

            val totalSpend = fuelMetrics?.lifetimeTotalCost ?: lifetimeSpendFallback
            val mpgText = fuelMetrics?.lifetimeMpg?.let {
                String.format(Locale.US, "%.1f MPG", it)
            } ?: "Log 2 full tanks for MPG"
            val countLabel = "$fillUpCount fill-up${if (fillUpCount == 1) "" else "s"}"
            Text(
                text = "Total fuel: $${String.format(Locale.US, "%.2f", totalSpend)} • $mpgText • $countLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
