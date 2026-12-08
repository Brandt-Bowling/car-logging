package com.example.car_logger.insights

import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeHeaderResolver
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsVehicleFilterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsScopeHeaderResolverTest {

    private fun car(
        id: String,
        model: String = "Vehicle $id",
        isArchived: Boolean = false
    ) = Car(
        id = id,
        make = "Make",
        model = model,
        year = 2024,
        isEv = true,
        isArchived = isArchived
    )

    @Test
    fun `non-Insights tabs hide outer strip and vehicle filter regardless of cars or data`() {
        val cars = listOf(car("c1", "Model 3"), car("c2", "Bolt EUV"), car("c3", "Ioniq 5"))
        val nonInsightsTabs = listOf(
            GarageNavigationTab.GARAGE,
            GarageNavigationTab.ACTIVITY,
            GarageNavigationTab.SETTINGS
        )

        for (tab in nonInsightsTabs) {
            val state = InsightsScopeHeaderResolver.resolve(
                currentTab = tab,
                cars = cars,
                hasOdometerData = true,
                hasChargingData = true,
                selectedCarId = null,
                canGoNext = true
            )

            assertFalse("Expected showOuterStrip false on $tab", state.showOuterStrip)
            assertEquals("Expected HIDDEN filter mode on $tab", InsightsVehicleFilterMode.HIDDEN, state.vehicleFilterMode)
            assertFalse("Expected showVehicleFilterRow false on $tab", state.showVehicleFilterRow)
            assertFalse("Expected showObservationWindowRow false on $tab", state.showObservationWindowRow)
            assertFalse("Expected showResetAffordance false on $tab", state.showResetAffordance)
        }
    }

    @Test
    fun `empty garage on Insights hides outer strip and all scope controls`() {
        val state = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = emptyList(),
            hasOdometerData = false,
            hasChargingData = true,
            selectedCarId = null,
            canGoNext = true
        )

        assertFalse(state.showOuterStrip)
        assertEquals(InsightsVehicleFilterMode.HIDDEN, state.vehicleFilterMode)
        assertFalse(state.showVehicleFilterRow)
        assertFalse(state.showObservationWindowRow)
        assertFalse(state.showResetAffordance)
        assertFalse(state.showMileageSplitCard)
    }

    @Test
    fun `single active car hides vehicle filter row and toggles strip by data availability`() {
        val singleActiveWithArchived = listOf(
            car("active-1", "Model 3", isArchived = false),
            car("archived-1", "Civic", isArchived = true)
        )

        val noData = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = listOf(car("active-1", "Model 3")),
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = false
        )
        assertFalse(noData.showOuterStrip)
        assertEquals(InsightsVehicleFilterMode.HIDDEN, noData.vehicleFilterMode)
        assertFalse(noData.showVehicleFilterRow)
        assertFalse(noData.showObservationWindowRow)
        assertFalse(noData.showResetAffordance)

        val odometerData = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = singleActiveWithArchived,
            hasOdometerData = true,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = false
        )
        assertTrue(odometerData.showOuterStrip)
        assertEquals(InsightsVehicleFilterMode.HIDDEN, odometerData.vehicleFilterMode)
        assertFalse(odometerData.showVehicleFilterRow)
        assertTrue(odometerData.showObservationWindowRow)
        assertFalse(odometerData.showResetAffordance)

        val chargingOnlyPastWindow = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = singleActiveWithArchived,
            hasOdometerData = false,
            hasChargingData = true,
            selectedCarId = null,
            canGoNext = true
        )
        assertTrue(chargingOnlyPastWindow.showOuterStrip)
        assertEquals(InsightsVehicleFilterMode.HIDDEN, chargingOnlyPastWindow.vehicleFilterMode)
        assertFalse(chargingOnlyPastWindow.showVehicleFilterRow)
        assertTrue(chargingOnlyPastWindow.showObservationWindowRow)
        assertTrue(chargingOnlyPastWindow.showResetAffordance)
    }

    @Test
    fun `two active cars show connected button group even without data`() {
        val cars = listOf(
            car("c1", "Model 3"),
            car("c2", "Bolt EUV"),
            car("c-arch", "Civic", isArchived = true)
        )

        val stateNoData = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = cars,
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = false
        )

        assertTrue(stateNoData.showOuterStrip)
        assertEquals(InsightsVehicleFilterMode.CONNECTED_BUTTON_GROUP, stateNoData.vehicleFilterMode)
        assertTrue(stateNoData.showVehicleFilterRow)
        assertFalse(stateNoData.showObservationWindowRow)
        assertFalse(stateNoData.showResetAffordance)

        val stateWithData = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = cars,
            hasOdometerData = true,
            hasChargingData = true,
            selectedCarId = "c1",
            canGoNext = true
        )

        assertTrue(stateWithData.showOuterStrip)
        assertEquals(InsightsVehicleFilterMode.CONNECTED_BUTTON_GROUP, stateWithData.vehicleFilterMode)
        assertTrue(stateWithData.showVehicleFilterRow)
        assertTrue(stateWithData.showObservationWindowRow)
        assertTrue(stateWithData.showResetAffordance)
    }

    @Test
    fun `three active cars use connected button group and four or more use scrollable connected group`() {
        val threeActive = listOf(
            car("c1", "Model 3"),
            car("c2", "Bolt EUV"),
            car("c3", "Ioniq 5")
        )
        val threeWithArchived = threeActive + car("arch", "Prius", isArchived = true)

        for (cars in listOf(threeActive, threeWithArchived)) {
            val state = InsightsScopeHeaderResolver.resolve(
                currentTab = GarageNavigationTab.INSIGHTS,
                cars = cars,
                hasOdometerData = false,
                hasChargingData = false,
                selectedCarId = null,
                canGoNext = false
            )
            assertTrue(state.showOuterStrip)
            assertEquals(InsightsVehicleFilterMode.CONNECTED_BUTTON_GROUP, state.vehicleFilterMode)
            assertTrue(state.showVehicleFilterRow)
        }

        val fourActive = threeActive + car("c4", "Civic")
        val fiveWithArchived = fourActive + car("c5", "Tacoma") + car("arch2", "Leaf", isArchived = true)

        for (cars in listOf(fourActive, fiveWithArchived)) {
            val state = InsightsScopeHeaderResolver.resolve(
                currentTab = GarageNavigationTab.INSIGHTS,
                cars = cars,
                hasOdometerData = false,
                hasChargingData = false,
                selectedCarId = null,
                canGoNext = false
            )
            assertTrue(state.showOuterStrip)
            assertEquals(InsightsVehicleFilterMode.SCROLLABLE_CONNECTED_BUTTON_GROUP, state.vehicleFilterMode)
            assertTrue(state.showVehicleFilterRow)
        }
    }

    @Test
    fun `all-archived garage falls back to all archived cars for active car count`() {
        val oneArchived = listOf(car("a1", "Civic", isArchived = true))
        val twoArchived = listOf(car("a1", "Civic", isArchived = true), car("a2", "Accord", isArchived = true))
        val threeArchived = twoArchived + car("a3", "CR-V", isArchived = true)
        val fourArchived = threeArchived + car("a4", "Pilot", isArchived = true)

        val oneState = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = oneArchived,
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = false
        )
        assertEquals(InsightsVehicleFilterMode.HIDDEN, oneState.vehicleFilterMode)
        assertFalse(oneState.showVehicleFilterRow)

        val twoState = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = twoArchived,
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = false
        )
        assertEquals(InsightsVehicleFilterMode.CONNECTED_BUTTON_GROUP, twoState.vehicleFilterMode)
        assertTrue(twoState.showOuterStrip)

        val threeState = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = threeArchived,
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = false
        )
        assertEquals(InsightsVehicleFilterMode.CONNECTED_BUTTON_GROUP, threeState.vehicleFilterMode)
        assertTrue(threeState.showOuterStrip)

        val fourState = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = fourArchived,
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = false
        )
        assertEquals(InsightsVehicleFilterMode.SCROLLABLE_CONNECTED_BUTTON_GROUP, fourState.vehicleFilterMode)
        assertTrue(fourState.showOuterStrip)
    }

    @Test
    fun `showMileageSplitCard is true only when odometer data exists and All vehicles are selected`() {
        val cars = listOf(car("c1", "Model 3"), car("c2", "Bolt EUV"))

        val allVehiclesWithOdo = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = cars,
            hasOdometerData = true,
            hasChargingData = true,
            selectedCarId = null,
            canGoNext = false
        )
        assertTrue(allVehiclesWithOdo.showMileageSplitCard)

        val singleVehicleSelectedWithOdo = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = cars,
            hasOdometerData = true,
            hasChargingData = true,
            selectedCarId = "c1",
            canGoNext = false
        )
        assertFalse(singleVehicleSelectedWithOdo.showMileageSplitCard)

        val allVehiclesWithoutOdo = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = cars,
            hasOdometerData = false,
            hasChargingData = true,
            selectedCarId = null,
            canGoNext = false
        )
        assertFalse(allVehiclesWithoutOdo.showMileageSplitCard)

        val singleVehicleWithoutOdo = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = cars,
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = "c1",
            canGoNext = false
        )
        assertFalse(singleVehicleWithoutOdo.showMileageSplitCard)
    }

    @Test
    fun `InsightsTimeGranularity provides trigger labels and menu subtitles for outer strip`() {
        assertEquals("Week", InsightsTimeGranularity.WEEKLY.label)
        assertEquals("Week", InsightsTimeGranularity.WEEKLY.triggerLabel)
        assertEquals("7 days (Mon – Sun)", InsightsTimeGranularity.WEEKLY.menuSubtitle)
        assertEquals("Month", InsightsTimeGranularity.MONTHLY.label)
        assertEquals("Month", InsightsTimeGranularity.MONTHLY.triggerLabel)
        assertEquals("Calendar month", InsightsTimeGranularity.MONTHLY.menuSubtitle)
        assertEquals("3 Months", InsightsTimeGranularity.THREE_MONTHS.label)
        assertEquals("3 Mo", InsightsTimeGranularity.THREE_MONTHS.triggerLabel)
        assertEquals("Rolling 3 months", InsightsTimeGranularity.THREE_MONTHS.menuSubtitle)
        assertEquals("Year", InsightsTimeGranularity.YTD.label)
        assertEquals("Year", InsightsTimeGranularity.YTD.triggerLabel)
        assertEquals("Calendar year", InsightsTimeGranularity.YTD.menuSubtitle)
    }

    @Test
    fun `observation window row shows for odometer-only, charging-only, and both, and hides when neither exists`() {
        val singleCar = listOf(car("c1", "Model 3"))
        val multiCars = listOf(car("c1", "Model 3"), car("c2", "Bolt EUV"))
        val cases = listOf(
            Triple(false, false, false),
            Triple(true, false, true),
            Triple(false, true, true),
            Triple(true, true, true)
        )

        for (cars in listOf(singleCar, multiCars)) {
            for ((hasOdometer, hasCharging, expectedVisible) in cases) {
                val state = InsightsScopeHeaderResolver.resolve(
                    currentTab = GarageNavigationTab.INSIGHTS,
                    cars = cars,
                    hasOdometerData = hasOdometer,
                    hasChargingData = hasCharging,
                    selectedCarId = null,
                    canGoNext = false
                )
                assertEquals(
                    "Unexpected showObservationWindowRow for cars=${cars.size}, odo=$hasOdometer, charging=$hasCharging",
                    expectedVisible,
                    state.showObservationWindowRow
                )
            }
        }
    }

    @Test
    fun `showResetAffordance is true only when canGoNext is true and observation window row is shown`() {
        val multiCars = listOf(car("c1", "Model 3"), car("c2", "Bolt EUV"))

        val hiddenRowButCanGoNext = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = multiCars,
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = true
        )
        assertFalse(hiddenRowButCanGoNext.showObservationWindowRow)
        assertFalse(hiddenRowButCanGoNext.showResetAffordance)

        val shownRowCurrentWindow = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = multiCars,
            hasOdometerData = true,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = false
        )
        assertTrue(shownRowCurrentWindow.showObservationWindowRow)
        assertFalse(shownRowCurrentWindow.showResetAffordance)

        val shownRowPastWindow = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = listOf(car("c1", "Model 3")),
            hasOdometerData = true,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = true
        )
        assertTrue(shownRowPastWindow.showObservationWindowRow)
        assertTrue(shownRowPastWindow.showResetAffordance)
    }

    @Test
    fun `observation window row shows for fuel-only garage in current and past windows`() {
        val singleGasCar = listOf(car("gas-1", "Civic").copy(isEv = false))

        val currentFuelOnly = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = singleGasCar,
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = false,
            hasFuelData = true
        )
        assertTrue(currentFuelOnly.showOuterStrip)
        assertFalse(currentFuelOnly.showVehicleFilterRow)
        assertTrue(currentFuelOnly.showObservationWindowRow)
        assertFalse(currentFuelOnly.showResetAffordance)

        val pastFuelOnly = InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = singleGasCar,
            hasOdometerData = false,
            hasChargingData = false,
            selectedCarId = null,
            canGoNext = true,
            hasFuelData = true
        )
        assertTrue(pastFuelOnly.showOuterStrip)
        assertTrue(pastFuelOnly.showObservationWindowRow)
        assertTrue(pastFuelOnly.showResetAffordance)
    }
}
