package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab

enum class InsightsVehicleFilterMode {
    HIDDEN,
    CONNECTED_BUTTON_GROUP,
    SCROLLABLE_CHIPS
}

@Immutable
data class InsightsScopeHeaderState(
    val showOuterStrip: Boolean,
    val vehicleFilterMode: InsightsVehicleFilterMode,
    val showObservationWindowRow: Boolean,
    val showResetAffordance: Boolean,
    val showMileageSplitCard: Boolean
) {
    val showVehicleFilterRow: Boolean
        get() = vehicleFilterMode != InsightsVehicleFilterMode.HIDDEN
}

object InsightsScopeHeaderResolver {

    fun resolveActiveCars(cars: List<Car>): List<Car> =
        cars.filter { !it.isArchived }.ifEmpty { cars }

    fun resolve(
        currentTab: GarageNavigationTab,
        cars: List<Car>,
        hasOdometerData: Boolean,
        hasChargingData: Boolean,
        selectedCarId: String?,
        canGoNext: Boolean
    ): InsightsScopeHeaderState {
        val activeCars = resolveActiveCars(cars)
        val isInsightsWithCars = currentTab == GarageNavigationTab.INSIGHTS && cars.isNotEmpty()
        val vehicleFilterMode = when {
            !isInsightsWithCars || activeCars.size <= 1 -> InsightsVehicleFilterMode.HIDDEN
            activeCars.size == 2 -> InsightsVehicleFilterMode.CONNECTED_BUTTON_GROUP
            else -> InsightsVehicleFilterMode.SCROLLABLE_CHIPS
        }
        val showObservationWindowRow = isInsightsWithCars && (hasOdometerData || hasChargingData)
        val showOuterStrip =
            isInsightsWithCars && (vehicleFilterMode != InsightsVehicleFilterMode.HIDDEN || showObservationWindowRow)
        val showResetAffordance = showObservationWindowRow && canGoNext
        val showMileageSplitCard = hasOdometerData && selectedCarId == null

        return InsightsScopeHeaderState(
            showOuterStrip = showOuterStrip,
            vehicleFilterMode = vehicleFilterMode,
            showObservationWindowRow = showObservationWindowRow,
            showResetAffordance = showResetAffordance,
            showMileageSplitCard = showMileageSplitCard
        )
    }

    fun resolveObservationWindowLabel(state: InsightsUiState): String = when {
        state.hasOdometerData && state.observationWindowText.isNotBlank() -> state.observationWindowText
        state.gasPricePeriodHistory.windowLabel.isNotBlank() -> state.gasPricePeriodHistory.windowLabel
        else -> InsightsCalculationEngine.formatObservationWindowText(state.granularity, state.periodOffset)
    }
}
