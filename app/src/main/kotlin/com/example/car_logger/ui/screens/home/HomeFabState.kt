package com.example.car_logger.ui.screens.home

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab

enum class HomeFabAction(val label: String) {
    ADD_VEHICLE("Add vehicle"),
    LOG_FUEL("Log fuel"),
    LOG_CHARGING("Log charging"),
    LOG_SERVICE("Log service"),
    SCAN_DOCUMENT("Scan document")
}

@Immutable
data class HomeFabState(
    val isVisible: Boolean = false,
    val directAddVehicleOnTap: Boolean = true,
    val actions: List<HomeFabAction> = emptyList()
)

object HomeFabResolver {

    fun resolve(
        cars: List<Car>,
        currentTab: GarageNavigationTab,
        includeFuelAction: Boolean = false
    ): HomeFabState {
        val isVisible = currentTab == GarageNavigationTab.GARAGE ||
            currentTab == GarageNavigationTab.ACTIVITY
        if (!isVisible) {
            return HomeFabState(
                isVisible = false,
                directAddVehicleOnTap = false,
                actions = emptyList()
            )
        }

        val activeCars = cars.filter { !it.isArchived }
        if (activeCars.isEmpty()) {
            return HomeFabState(
                isVisible = true,
                directAddVehicleOnTap = true,
                actions = emptyList()
            )
        }

        val hasActiveEv = activeCars.any { it.isEv }
        val hasActiveGas = activeCars.any { !it.isEv }

        // Ordered top-to-bottom in ascending frequency (furthest-to-closest from thumb above '+')
        val actions = buildList {
            add(HomeFabAction.ADD_VEHICLE)
            if (includeFuelAction && hasActiveGas) {
                add(HomeFabAction.LOG_FUEL)
            }
            if (hasActiveEv) {
                add(HomeFabAction.LOG_CHARGING)
            }
            add(HomeFabAction.LOG_SERVICE)
            add(HomeFabAction.SCAN_DOCUMENT)
        }

        return HomeFabState(
            isVisible = true,
            directAddVehicleOnTap = false,
            actions = actions
        )
    }
}
