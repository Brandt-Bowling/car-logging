package com.example.car_logger.insights

import com.example.car_logger.data.insights.GasPricePeriodHistory
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeHeaderResolver
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsVehicleFilterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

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

        assertEquals(emptyList<Car>(), InsightsScopeHeaderResolver.resolveActiveCars(emptyList()))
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
        assertEquals(listOf("active-1"), InsightsScopeHeaderResolver.resolveActiveCars(singleActiveWithArchived).map { it.id })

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
    fun `three or more active cars show scrollable chips`() {
        val threeActive = listOf(
            car("c1", "Model 3"),
            car("c2", "Bolt EUV"),
            car("c3", "Ioniq 5")
        )
        val fourWithArchived = threeActive + car("c4", "Model Y") + car("arch", "Prius", isArchived = true)

        for (cars in listOf(threeActive, fourWithArchived)) {
            val state = InsightsScopeHeaderResolver.resolve(
                currentTab = GarageNavigationTab.INSIGHTS,
                cars = cars,
                hasOdometerData = false,
                hasChargingData = false,
                selectedCarId = null,
                canGoNext = false
            )
            assertTrue(state.showOuterStrip)
            assertEquals(InsightsVehicleFilterMode.SCROLLABLE_CHIPS, state.vehicleFilterMode)
            assertTrue(state.showVehicleFilterRow)
        }
    }

    @Test
    fun `all-archived garage falls back to all archived cars for active car count`() {
        val oneArchived = listOf(car("a1", "Civic", isArchived = true))
        val twoArchived = listOf(car("a1", "Civic", isArchived = true), car("a2", "Accord", isArchived = true))
        val threeArchived = twoArchived + car("a3", "CR-V", isArchived = true)

        assertEquals(listOf("a1"), InsightsScopeHeaderResolver.resolveActiveCars(oneArchived).map { it.id })
        assertEquals(listOf("a1", "a2"), InsightsScopeHeaderResolver.resolveActiveCars(twoArchived).map { it.id })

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
        assertEquals(InsightsVehicleFilterMode.SCROLLABLE_CHIPS, threeState.vehicleFilterMode)
        assertTrue(threeState.showOuterStrip)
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
    fun `InsightsTimeGranularity provides compact single-letter labels for outer strip`() {
        assertEquals("Week", InsightsTimeGranularity.WEEKLY.label)
        assertEquals("W", InsightsTimeGranularity.WEEKLY.compactLabel)
        assertEquals("Month", InsightsTimeGranularity.MONTHLY.label)
        assertEquals("M", InsightsTimeGranularity.MONTHLY.compactLabel)
        assertEquals("Year", InsightsTimeGranularity.YTD.label)
        assertEquals("Y", InsightsTimeGranularity.YTD.compactLabel)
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
    fun `resolveObservationWindowLabel prefers odometer window text, falls back to gas history windowLabel for charging-only, and formats blank states`() {
        val odometerPresent = InsightsUiState(
            hasOdometerData = true,
            granularity = InsightsTimeGranularity.WEEKLY,
            observationWindowText = "Dec 29, 2025 – Jan 4, 2026",
            gasPricePeriodHistory = GasPricePeriodHistory(windowLabel = "Ignored label")
        )
        assertEquals(
            "Dec 29, 2025 – Jan 4, 2026",
            InsightsScopeHeaderResolver.resolveObservationWindowLabel(odometerPresent)
        )

        val chargingOnlyWithStatusCopy = InsightsUiState(
            hasOdometerData = false,
            granularity = InsightsTimeGranularity.WEEKLY,
            periodOffset = -1,
            observationWindowText = "No odometer readings logged yet",
            gasPricePeriodHistory = GasPricePeriodHistory(windowLabel = "Oct 14 – Oct 20")
        )
        assertEquals(
            "Oct 14 – Oct 20",
            InsightsScopeHeaderResolver.resolveObservationWindowLabel(chargingOnlyWithStatusCopy)
        )

        val singleOdometerSyncWithCharging = InsightsUiState(
            hasOdometerData = false,
            granularity = InsightsTimeGranularity.MONTHLY,
            observationWindowText = "Initial sync logged on Oct 29 (more readings needed to compute driving activity)",
            gasPricePeriodHistory = GasPricePeriodHistory(windowLabel = "October")
        )
        assertEquals(
            "October",
            InsightsScopeHeaderResolver.resolveObservationWindowLabel(singleOdometerSyncWithCharging)
        )

        val blankFallback = InsightsUiState(
            hasOdometerData = false,
            granularity = InsightsTimeGranularity.YTD,
            periodOffset = -1,
            observationWindowText = "No odometer readings logged yet",
            gasPricePeriodHistory = GasPricePeriodHistory(windowLabel = "")
        )
        assertEquals(
            (LocalDate.now().year - 1).toString(),
            InsightsScopeHeaderResolver.resolveObservationWindowLabel(blankFallback)
        )
    }
}
