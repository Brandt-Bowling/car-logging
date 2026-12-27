package com.example.car_logger.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.components.VehicleScopeConnectedButtonGroup
import com.example.car_logger.ui.components.VehicleScopeFilterMode
import com.example.car_logger.ui.components.VehicleScopeOption
import com.example.car_logger.ui.screens.home.tabs.ActivityScopeHeaderState
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsObservationWindowStripState
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeHeaderResolver
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeHeaderState
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeStripCallbacks
import com.example.car_logger.ui.screens.home.tabs.insights.ObservationWindowConnectedRow
import com.example.car_logger.ui.theme.ExpressiveMotionTokens

@Immutable
internal data class HomeInsightsOuterStripUiState(
    val isVisible: Boolean,
    val headerState: InsightsScopeHeaderState,
    val activeCars: List<Car>,
    val observationWindowState: InsightsObservationWindowStripState,
    val callbacks: InsightsScopeStripCallbacks
)

@Immutable
internal data class OuterShellScopeStripContentState(
    val vehicleMode: VehicleScopeFilterMode,
    val vehicleCars: List<Car>,
    val selectedCarId: String?,
    val showObservationWindowRow: Boolean,
    val observationWindowState: InsightsObservationWindowStripState,
    val onSelectVehicle: (String?) -> Unit,
    val insightsCallbacks: InsightsScopeStripCallbacks
)

/**
 * Resolves which vehicle should be pre-selected when launching the Charger Usage sheet from Home,
 * without leaking the Insights tab's selected vehicle when Activity is scoped to **All**.
 */
internal fun resolveInitialChargerCarId(
    currentTab: GarageNavigationTab,
    activitySelectedCarId: String?,
    insightsSelectedCarId: String?
): String? = when (currentTab) {
    GarageNavigationTab.ACTIVITY -> activitySelectedCarId
    GarageNavigationTab.INSIGHTS -> insightsSelectedCarId
    else -> null
}

@Composable
internal fun rememberInsightsOuterStripState(
    currentTab: GarageNavigationTab,
    cars: List<Car>,
    insightsUiState: InsightsUiState,
    callbacks: InsightsScopeStripCallbacks
): HomeInsightsOuterStripUiState {
    val activeCars = remember(cars) { InsightsCalculationEngine.resolveActiveCars(cars) }
    val insightsStripState = remember(
        cars,
        insightsUiState.hasOdometerData,
        insightsUiState.electricityCost.hasAnyData,
        insightsUiState.fuelInsights.hasAnyData,
        insightsUiState.selectedCarId,
        insightsUiState.canGoNext
    ) {
        InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = cars,
            hasOdometerData = insightsUiState.hasOdometerData,
            hasChargingData = insightsUiState.electricityCost.hasAnyData,
            selectedCarId = insightsUiState.selectedCarId,
            canGoNext = insightsUiState.canGoNext,
            hasFuelData = insightsUiState.fuelInsights.hasAnyData
        )
    }
    val isOuterStripVisible =
        currentTab == GarageNavigationTab.INSIGHTS && insightsStripState.showOuterStrip
    val observationWindowLabel = remember(
        insightsUiState.hasOdometerData,
        insightsUiState.observationWindowText,
        insightsUiState.gasPricePeriodHistory.windowLabel,
        insightsUiState.granularity,
        insightsUiState.periodOffset
    ) {
        InsightsCalculationEngine.resolveObservationWindowLabel(insightsUiState)
    }
    val observationWindowDisplayLabel = remember(
        insightsUiState.granularity,
        insightsUiState.periodOffset,
        observationWindowLabel
    ) {
        InsightsCalculationEngine.formatCompactObservationWindowLabel(
            granularity = insightsUiState.granularity,
            periodOffset = insightsUiState.periodOffset
        )
    }
    val observationWindowState = remember(
        insightsUiState.granularity,
        observationWindowLabel,
        observationWindowDisplayLabel,
        insightsUiState.canGoPrevious,
        insightsUiState.canGoNext,
        insightsStripState.showResetAffordance
    ) {
        InsightsObservationWindowStripState(
            granularity = insightsUiState.granularity,
            observationWindowLabel = observationWindowLabel,
            displayLabel = observationWindowDisplayLabel,
            canGoPrevious = insightsUiState.canGoPrevious,
            canGoNext = insightsUiState.canGoNext,
            showResetAffordance = insightsStripState.showResetAffordance
        )
    }
    return remember(
        isOuterStripVisible,
        insightsStripState,
        activeCars,
        observationWindowState,
        callbacks
    ) {
        HomeInsightsOuterStripUiState(
            isVisible = isOuterStripVisible,
            headerState = insightsStripState,
            activeCars = activeCars,
            observationWindowState = observationWindowState,
            callbacks = callbacks
        )
    }
}

@Composable
internal fun HomeOuterShellScopeStrip(
    currentTab: GarageNavigationTab,
    outerStripState: HomeInsightsOuterStripUiState,
    insightsSelectedCarId: String?,
    activityStripState: ActivityScopeHeaderState,
    activitySelectedCarId: String?,
    onSelectActivityVehicle: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var lastScopeTab by remember { mutableStateOf(GarageNavigationTab.INSIGHTS) }
    LaunchedEffect(currentTab) {
        if (currentTab == GarageNavigationTab.INSIGHTS || currentTab == GarageNavigationTab.ACTIVITY) {
            lastScopeTab = currentTab
        }
    }
    val activeStripTab = if (
        currentTab == GarageNavigationTab.INSIGHTS || currentTab == GarageNavigationTab.ACTIVITY
    ) {
        currentTab
    } else {
        lastScopeTab
    }
    val showAnyOuterStrip = (currentTab == GarageNavigationTab.INSIGHTS && outerStripState.isVisible) ||
        (currentTab == GarageNavigationTab.ACTIVITY && activityStripState.showOuterStrip)

    AnimatedVisibility(
        visible = showAnyOuterStrip,
        enter = expandVertically(animationSpec = ExpressiveMotionTokens.SpatialSizeSpring) +
            fadeIn(animationSpec = ExpressiveMotionTokens.SpatialSpring),
        exit = shrinkVertically(animationSpec = ExpressiveMotionTokens.SnappySizeSpring) +
            fadeOut(animationSpec = ExpressiveMotionTokens.SnappySpring),
        label = "home_outer_scope_strip",
        modifier = modifier
    ) {
        val isActivityStrip = activeStripTab == GarageNavigationTab.ACTIVITY
        OuterShellScopeStripContent(
            state = OuterShellScopeStripContentState(
                vehicleMode = if (isActivityStrip) {
                    activityStripState.vehicleFilterMode
                } else {
                    outerStripState.headerState.vehicleFilterMode
                },
                vehicleCars = if (isActivityStrip) {
                    activityStripState.selectableCars
                } else {
                    outerStripState.activeCars
                },
                selectedCarId = if (isActivityStrip) activitySelectedCarId else insightsSelectedCarId,
                // Pin observation row visibility to activeStripTab so exiting Insights doesn't double-collapse.
                showObservationWindowRow = !isActivityStrip && outerStripState.headerState.showObservationWindowRow,
                observationWindowState = outerStripState.observationWindowState,
                onSelectVehicle = if (isActivityStrip) {
                    onSelectActivityVehicle
                } else {
                    outerStripState.callbacks.onSelectVehicle
                },
                insightsCallbacks = outerStripState.callbacks
            )
        )
    }
}

@Composable
internal fun OuterShellScopeStripContent(
    state: OuterShellScopeStripContentState,
    modifier: Modifier = Modifier
) {
    val vehicleOptions = remember(state.vehicleCars) {
        listOf(VehicleScopeOption(label = "All", carId = null)) +
            state.vehicleCars.map { car ->
                VehicleScopeOption(
                    label = car.model.ifBlank { car.displayName },
                    carId = car.id
                )
            }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AnimatedVisibility(
            visible = state.vehicleMode != VehicleScopeFilterMode.HIDDEN,
            enter = expandVertically(animationSpec = ExpressiveMotionTokens.SpatialSizeSpring) +
                fadeIn(animationSpec = ExpressiveMotionTokens.SpatialSpring),
            exit = shrinkVertically(animationSpec = ExpressiveMotionTokens.SnappySizeSpring) +
                fadeOut(animationSpec = ExpressiveMotionTokens.SnappySpring),
            label = "outer_vehicle_selector"
        ) {
            VehicleScopeConnectedButtonGroup(
                options = vehicleOptions,
                selectedCarId = state.selectedCarId,
                isScrollable = state.vehicleMode == VehicleScopeFilterMode.SCROLLABLE_CONNECTED_BUTTON_GROUP,
                onSelectVehicle = state.onSelectVehicle
            )
        }
        AnimatedVisibility(
            visible = state.showObservationWindowRow,
            enter = expandVertically(animationSpec = ExpressiveMotionTokens.SpatialSizeSpring) +
                fadeIn(animationSpec = ExpressiveMotionTokens.SpatialSpring),
            exit = shrinkVertically(animationSpec = ExpressiveMotionTokens.SnappySizeSpring) +
                fadeOut(animationSpec = ExpressiveMotionTokens.SnappySpring),
            label = "outer_observation_window"
        ) {
            ObservationWindowConnectedRow(
                state = state.observationWindowState,
                callbacks = state.insightsCallbacks,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}
