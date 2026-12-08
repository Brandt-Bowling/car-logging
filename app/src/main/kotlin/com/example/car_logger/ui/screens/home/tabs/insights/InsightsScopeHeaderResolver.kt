package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab

enum class InsightsVehicleFilterMode {
    HIDDEN,
    CONNECTED_BUTTON_GROUP,
    SCROLLABLE_CONNECTED_BUTTON_GROUP
}

@Immutable
data class InsightsScopeHeaderState(
    val showOuterStrip: Boolean,
    val vehicleFilterMode: InsightsVehicleFilterMode,
    val showObservationWindowRow: Boolean,
    val showResetAffordance: Boolean,
    val showMileageSplitCard: Boolean
)

object InsightsScopeHeaderResolver {

    fun resolve(
        currentTab: GarageNavigationTab,
        cars: List<Car>,
        hasOdometerData: Boolean,
        hasChargingData: Boolean,
        selectedCarId: String?,
        canGoNext: Boolean,
        hasFuelData: Boolean = false
    ): InsightsScopeHeaderState {
        val activeCars = InsightsCalculationEngine.resolveActiveCars(cars)
        val isInsightsWithCars = currentTab == GarageNavigationTab.INSIGHTS && cars.isNotEmpty()
        val vehicleFilterMode = when {
            !isInsightsWithCars || activeCars.size <= 1 -> InsightsVehicleFilterMode.HIDDEN
            activeCars.size <= 3 -> InsightsVehicleFilterMode.CONNECTED_BUTTON_GROUP
            else -> InsightsVehicleFilterMode.SCROLLABLE_CONNECTED_BUTTON_GROUP
        }
        // Include hasFuelData so fuel-only ICE garages retain Observation Window controls after removing the in-list bar.
        val showObservationWindowRow =
            isInsightsWithCars && (hasOdometerData || hasChargingData || hasFuelData)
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
}
