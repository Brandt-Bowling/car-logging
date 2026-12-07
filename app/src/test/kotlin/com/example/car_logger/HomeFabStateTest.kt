package com.example.car_logger

import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.screens.home.HomeFabAction
import com.example.car_logger.ui.screens.home.HomeFabResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFabStateTest {

    @Test
    fun emptyGarageShowsDirectAddVehicleFabOnGarageAndActivityAndHidesOnInsightsAndSettings() {
        val garage = HomeFabResolver.resolve(emptyList(), GarageNavigationTab.GARAGE)
        assertTrue(garage.isVisible)
        assertTrue(garage.directAddVehicleOnTap)
        assertTrue(garage.actions.isEmpty())

        val activity = HomeFabResolver.resolve(emptyList(), GarageNavigationTab.ACTIVITY)
        assertTrue(activity.isVisible)
        assertTrue(activity.directAddVehicleOnTap)
        assertTrue(activity.actions.isEmpty())

        val insights = HomeFabResolver.resolve(emptyList(), GarageNavigationTab.INSIGHTS)
        assertFalse(insights.isVisible)
        assertFalse(insights.directAddVehicleOnTap)
        assertTrue(insights.actions.isEmpty())

        val settings = HomeFabResolver.resolve(emptyList(), GarageNavigationTab.SETTINGS)
        assertFalse(settings.isVisible)
        assertFalse(settings.directAddVehicleOnTap)
        assertTrue(settings.actions.isEmpty())
    }

    @Test
    fun archivedOnlyGarageBehavesAsEmptyActiveGarage() {
        val archivedCars = listOf(
            sampleCar(id = "ev-arch", isEv = true, isArchived = true),
            sampleCar(id = "gas-arch", isEv = false, isArchived = true)
        )

        val state = HomeFabResolver.resolve(archivedCars, GarageNavigationTab.GARAGE)
        assertTrue(state.isVisible)
        assertTrue(state.directAddVehicleOnTap)
        assertTrue(state.actions.isEmpty())
    }

    @Test
    fun evOnlyActiveGarageShowsFourActionsTopToBottomWithHighestFrequencyClosestToThumb() {
        val cars = listOf(
            sampleCar(id = "ev-1", isEv = true, isArchived = false),
            sampleCar(id = "gas-arch", isEv = false, isArchived = true)
        )

        val state = HomeFabResolver.resolve(cars, GarageNavigationTab.GARAGE)
        assertTrue(state.isVisible)
        assertFalse(state.directAddVehicleOnTap)
        assertEquals(
            listOf(
                HomeFabAction.ADD_VEHICLE,
                HomeFabAction.LOG_CHARGING,
                HomeFabAction.LOG_SERVICE,
                HomeFabAction.SCAN_DOCUMENT
            ),
            state.actions
        )
        assertEquals(
            listOf("Add vehicle", "Log charging", "Log service", "Scan document"),
            state.actions.map { it.label }
        )
    }

    @Test
    fun gasOnlyGarageShowsFourActionsIncludingLogFuelAndOmitsLogCharging() {
        val cars = listOf(sampleCar(id = "gas-1", isEv = false, isArchived = false))

        val state = HomeFabResolver.resolve(cars, GarageNavigationTab.ACTIVITY)
        assertTrue(state.isVisible)
        assertFalse(state.directAddVehicleOnTap)
        assertEquals(
            listOf(
                HomeFabAction.ADD_VEHICLE,
                HomeFabAction.LOG_FUEL,
                HomeFabAction.LOG_SERVICE,
                HomeFabAction.SCAN_DOCUMENT
            ),
            state.actions
        )
    }

    @Test
    fun mixedGarageOrdersFiveActionsIncludingLogFuelAndLogCharging() {
        val cars = listOf(
            sampleCar(id = "ev-1", isEv = true, isArchived = false),
            sampleCar(id = "gas-1", isEv = false, isArchived = false)
        )

        val state = HomeFabResolver.resolve(cars, GarageNavigationTab.GARAGE)
        assertEquals(
            listOf(
                HomeFabAction.ADD_VEHICLE,
                HomeFabAction.LOG_FUEL,
                HomeFabAction.LOG_CHARGING,
                HomeFabAction.LOG_SERVICE,
                HomeFabAction.SCAN_DOCUMENT
            ),
            state.actions
        )
    }

    private fun sampleCar(id: String, isEv: Boolean, isArchived: Boolean): Car = Car(
        id = id,
        make = if (isEv) "Tesla" else "Honda",
        model = if (isEv) "Model 3" else "Civic",
        year = 2024,
        isEv = isEv,
        isArchived = isArchived
    )
}
