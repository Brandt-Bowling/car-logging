package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.components.VehicleScopeFilterMode

@Immutable
data class InsightsScopeHeaderState(
    val showOuterStrip: Boolean,
    val vehicleFilterMode: VehicleScopeFilterMode,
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
            !isInsightsWithCars || activeCars.size <= 1 -> VehicleScopeFilterMode.HIDDEN
            activeCars.size <= 3 -> VehicleScopeFilterMode.CONNECTED_BUTTON_GROUP
            else -> VehicleScopeFilterMode.SCROLLABLE_CONNECTED_BUTTON_GROUP
        }
        // Include hasFuelData so fuel-only ICE garages retain Observation Window controls after removing the in-list bar.
        val showObservationWindowRow =
            isInsightsWithCars && (hasOdometerData || hasChargingData || hasFuelData)
        val showOuterStrip =
            isInsightsWithCars && (vehicleFilterMode != VehicleScopeFilterMode.HIDDEN || showObservationWindowRow)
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
