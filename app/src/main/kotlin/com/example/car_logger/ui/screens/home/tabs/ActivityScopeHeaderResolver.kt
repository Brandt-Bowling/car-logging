package com.example.car_logger.ui.screens.home.tabs

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.components.VehicleScopeFilterMode

@Immutable
data class ActivityScopeHeaderState(
    val showOuterStrip: Boolean,
    val vehicleFilterMode: VehicleScopeFilterMode,
    val selectableCars: List<Car>
)

object ActivityScopeHeaderResolver {

    fun resolve(
        currentTab: GarageNavigationTab,
        selectableCars: List<Car>
    ): ActivityScopeHeaderState {
        val isActivityWithMultipleCars =
            currentTab == GarageNavigationTab.ACTIVITY && selectableCars.size > 1
        val vehicleFilterMode = when {
            !isActivityWithMultipleCars -> VehicleScopeFilterMode.HIDDEN
            selectableCars.size <= 3 -> VehicleScopeFilterMode.CONNECTED_BUTTON_GROUP
            else -> VehicleScopeFilterMode.SCROLLABLE_CONNECTED_BUTTON_GROUP
        }
        return ActivityScopeHeaderState(
            showOuterStrip = vehicleFilterMode != VehicleScopeFilterMode.HIDDEN,
            vehicleFilterMode = vehicleFilterMode,
            selectableCars = selectableCars
        )
    }
}
