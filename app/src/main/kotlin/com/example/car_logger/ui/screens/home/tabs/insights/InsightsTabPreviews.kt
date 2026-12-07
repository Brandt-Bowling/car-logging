package com.example.car_logger.ui.screens.home.tabs.insights

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.DrivingActivityBar
import com.example.car_logger.data.insights.ElectricityCostData
import com.example.car_logger.data.insights.GasComparisonData
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.screens.home.tabs.InsightsTab
import com.example.car_logger.ui.theme.CarLoggerTheme
import com.example.car_logger.ui.theme.ExpressiveThemeTokens

private val sampleCars = listOf(
    Car(
        id = "car_1",
        year = 2023,
        make = "Tesla",
        model = "Model 3",
        trim = "Long Range AWD",
        odometer = 24500,
        isEv = true,
        isArchived = false
    ),
    Car(
        id = "car_2",
        year = 2022,
        make = "Chevrolet",
        model = "Bolt EUV",
        trim = "Premier",
        odometer = 18200,
        isEv = true,
        isArchived = false
    )
)

private val sampleUiState = InsightsUiState(
    selectedCarId = null,
    granularity = InsightsTimeGranularity.WEEKLY,
    totalMiles = 559,
    fleetTotalMiles = 559,
    car1Id = "car_1",
    car1Name = "Model 3",
    car1Miles = 307,
    car1SharePct = 55,
    car1DailyRate = 43.9f,
    car2Id = "car_2",
    car2Name = "Bolt EUV",
    car2Miles = 252,
    car2SharePct = 45,
    car2DailyRate = 36.0f,
    observationWindowText = "Oct 21 – Oct 27",
    activityBars = listOf(
        DrivingActivityBar("Mon, Oct 21", "Mon", 42, 25, 67, 0, 0),
        DrivingActivityBar("Tue, Oct 22", "Tue", 55, 30, 85, 0, 0),
        DrivingActivityBar("Wed, Oct 23", "Wed", 38, 12, 50, 0, 0),
        DrivingActivityBar("Thu, Oct 24", "Thu", 60, 40, 100, 0, 0),
        DrivingActivityBar("Fri, Oct 25", "Fri", 72, 35, 107, 0, 0),
        DrivingActivityBar("Sat, Oct 26", "Sat", 25, 65, 90, 0, 0),
        DrivingActivityBar("Sun, Oct 27", "Sun", 15, 45, 60, 0, 0)
    ),
    gasComparison = GasComparisonData(
        totalCost = 72.86,
        totalGallons = 19.96,
        co2Lbs = 392,
        car1Cost = 40.00,
        car1Gallons = 10.96,
        car2Cost = 32.86,
        car2Gallons = 9.00,
        electricityTotalCost = 22.94,
        netFuelSavings = 49.92,
        vehicleItems = listOf(
            VehicleGasComparisonItem(
                carId = "car_1",
                carName = "Model 3",
                isEv = true,
                miles = 307,
                comparisonVehicleLabel = "2022 BMW 330i",
                hasAssignedComparisonVehicle = true,
                effectiveBaselineMpg = 28.0f,
                gasEquivalentCost = 40.00,
                gasGallons = 10.96,
                chargingCost = 12.62,
                chargingKwh = 85.25,
                hasChargingData = true
            ),
            VehicleGasComparisonItem(
                carId = "car_2",
                carName = "Bolt EUV",
                isEv = true,
                miles = 252,
                comparisonVehicleLabel = "28 MPG fallback",
                hasAssignedComparisonVehicle = false,
                effectiveBaselineMpg = 28.0f,
                gasEquivalentCost = 32.86,
                gasGallons = 9.00,
                chargingCost = 10.32,
                chargingKwh = 69.75,
                hasChargingData = true
            )
        )
    ),
    gasPrice = 3.65f,
    baselineMpg = 28.0f,
    hasOdometerData = true,
    canGoPrevious = true,
    canGoNext = false,
    periodOffset = 0,
    electricityCost = ElectricityCostData(
        hasHomeData = true,
        hasPublicData = false,
        hasAnyData = true,
        homeTotalCost = 22.94,
        homeTotalKwh = 155.0,
        homeMilesPerKwh = 3.61,
        homeCostPerMile = 0.041,
        homeEffectiveRate = 0.148,
        homeRateSourceLabel = "PG&E · Oct 1–Oct 31",
        homeIsEstimatedRate = false,
        homeHasMatchedBill = true,
        homeCar1Cost = 12.62,
        homeCar1Kwh = 85.25,
        homeCar1SharePct = 55,
        homeCar2Cost = 10.32,
        homeCar2Kwh = 69.75,
        homeCar2SharePct = 45,
        homeSessionCount = 6,
        combinedTotalCost = 22.94,
        combinedTotalKwh = 155.0,
        combinedMilesPerKwh = 3.61,
        combinedCostPerMile = 0.041,
        latestBillEffectiveRate = 0.148,
        latestBillLabel = "PG&E · Oct 1–Oct 31"
    )
)

@Preview(name = "Insights Tab - Light", showBackground = true)
@Composable
private fun InsightsTabLightPreview() {
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            InsightsTab(
                state = sampleUiState,
                cars = sampleCars,
                actions = InsightsActions()
            )
        }
    }
}

@Preview(name = "Insights Tab - Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun InsightsTabDarkPreview() {
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            InsightsTab(
                state = sampleUiState,
                cars = sampleCars,
                actions = InsightsActions()
            )
        }
    }
}

@Preview(name = "Insights Tab - Single Vehicle", showBackground = true)
@Composable
private fun InsightsTabSingleVehiclePreview() {
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            InsightsTab(
                state = sampleUiState.copy(
                    selectedCarId = "car_1",
                    totalMiles = 307,
                    gasComparison = sampleUiState.gasComparison.copy(
                        totalCost = 40.00,
                        totalGallons = 10.96,
                        co2Lbs = 215,
                        electricityTotalCost = 12.62,
                        netFuelSavings = 27.38,
                        vehicleItems = listOf(sampleUiState.gasComparison.vehicleItems.first())
                    )
                ),
                cars = sampleCars,
                actions = InsightsActions()
            )
        }
    }
}

@Preview(name = "Mileage Split Card - Display Only", showBackground = true)
@Composable
private fun FleetShareCardPreview() {
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            FleetShareCard(
                totalMiles = sampleUiState.fleetTotalMiles,
                car1Name = sampleUiState.car1Name,
                car1Miles = sampleUiState.car1Miles,
                car1SharePct = sampleUiState.car1SharePct,
                car1DailyRate = sampleUiState.car1DailyRate,
                hasTwoCars = true,
                car2Name = sampleUiState.car2Name,
                car2Miles = sampleUiState.car2Miles,
                car2SharePct = sampleUiState.car2SharePct,
                car2DailyRate = sampleUiState.car2DailyRate,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

@Preview(name = "Driving Activity Card - Google Health Style", showBackground = true)
@Composable
private fun DrivingActivityCardGoogleHealthPreview() {
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            DrivingActivityCard(
                granularity = InsightsTimeGranularity.WEEKLY,
                activityBars = sampleUiState.activityBars,
                observationWindowText = "Oct 21 – Oct 27",
                totalMiles = sampleUiState.totalMiles,
                dailyRate = sampleUiState.car1DailyRate + sampleUiState.car2DailyRate,
                car1Name = "Model 3",
                car2Name = "Bolt EUV",
                selectedCarId = null,
                car1Id = "car_1",
                car2Id = "car_2"
            )
        }
    }
}

@Preview(name = "Insights Tab - Empty State", showBackground = true)
@Composable
private fun InsightsTabEmptyPreview() {
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            InsightsTab(
                state = InsightsUiState(
                    hasOdometerData = false,
                    observationWindowText = "Initial reading logged on Oct 29 (more readings needed for activity)"
                ),
                cars = sampleCars,
                actions = InsightsActions()
            )
        }
    }
}

@Preview(name = "Gas Comparison - All Vehicles EV+EV Light", showBackground = true)
@Composable
private fun GasComparisonAllVehiclesEvEvLightPreview() {
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = sampleUiState.gasComparison,
                gasPrice = 3.65f,
                selectedCarId = null,
                onOpenEditSheet = {},
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                car2Id = "car_2"
            )
        }
    }
}

@Preview(
    name = "Gas Comparison - All Vehicles EV+EV Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true
)
@Composable
private fun GasComparisonAllVehiclesEvEvDarkPreview() {
    CarLoggerTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = sampleUiState.gasComparison,
                gasPrice = 4.15f,
                selectedCarId = null,
                onOpenEditSheet = {},
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                car2Id = "car_2"
            )
        }
    }
}

@Preview(name = "Gas Comparison - All Vehicles EV+ICE", showBackground = true)
@Composable
private fun GasComparisonAllVehiclesEvIcePreview() {
    val evAndIce = GasComparisonData(
        totalCost = 92.86,
        totalGallons = 23.22,
        co2Lbs = 456,
        car1Cost = 40.00,
        car1Gallons = 10.00,
        car2Cost = 52.86,
        car2Gallons = 13.22,
        electricityTotalCost = 12.62,
        netFuelSavings = 27.38,
        vehicleItems = listOf(
            VehicleGasComparisonItem(
                carId = "car_1",
                carName = "Model 3",
                isEv = true,
                miles = 280,
                comparisonVehicleLabel = "2022 BMW 330i",
                hasAssignedComparisonVehicle = true,
                effectiveBaselineMpg = 28.0f,
                gasEquivalentCost = 40.00,
                gasGallons = 10.00,
                chargingCost = 12.62,
                chargingKwh = 85.3,
                hasChargingData = true
            ),
            VehicleGasComparisonItem(
                carId = "car_ice",
                carName = "Civic",
                isEv = false,
                miles = 423,
                comparisonVehicleLabel = "2020 Honda Civic",
                hasAssignedComparisonVehicle = true,
                effectiveBaselineMpg = 32.0f,
                gasEquivalentCost = 52.86,
                gasGallons = 13.22,
                chargingCost = null,
                chargingKwh = 0.0,
                hasChargingData = false
            )
        )
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = evAndIce,
                gasPrice = 4.00f,
                selectedCarId = null,
                onOpenEditSheet = {},
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                car2Id = "car_ice"
            )
        }
    }
}

@Preview(name = "Gas Comparison - Single EV With Charging Light", showBackground = true)
@Composable
private fun GasComparisonSingleEvWithChargingLightPreview() {
    val singleEv = sampleUiState.gasComparison.copy(
        totalCost = 40.00,
        totalGallons = 10.96,
        co2Lbs = 215,
        electricityTotalCost = 12.62,
        netFuelSavings = 27.38,
        vehicleItems = listOf(sampleUiState.gasComparison.vehicleItems.first())
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = singleEv,
                gasPrice = 3.65f,
                selectedCarId = "car_1",
                onOpenEditSheet = {},
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                car2Id = "car_2"
            )
        }
    }
}

@Preview(
    name = "Gas Comparison - Single EV With Charging Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true
)
@Composable
private fun GasComparisonSingleEvWithChargingDarkPreview() {
    val singleEv = sampleUiState.gasComparison.copy(
        totalCost = 40.00,
        totalGallons = 10.96,
        co2Lbs = 215,
        electricityTotalCost = 12.62,
        netFuelSavings = 27.38,
        vehicleItems = listOf(sampleUiState.gasComparison.vehicleItems.first())
    )
    CarLoggerTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = singleEv,
                gasPrice = 4.10f,
                selectedCarId = "car_1",
                onOpenEditSheet = {},
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                car2Id = "car_2"
            )
        }
    }
}

@Preview(name = "Gas Comparison - Single EV Free Work Charging", showBackground = true)
@Composable
private fun GasComparisonSingleEvFreeWorkChargingPreview() {
    val freeWork = GasComparisonData(
        totalCost = 40.00,
        totalGallons = 10.00,
        co2Lbs = 196,
        car1Cost = 40.00,
        car1Gallons = 10.00,
        car2Cost = 0.0,
        car2Gallons = 0.0,
        electricityTotalCost = 0.0,
        netFuelSavings = 40.00,
        vehicleItems = listOf(
            VehicleGasComparisonItem(
                carId = "car_1",
                carName = "Model 3",
                isEv = true,
                miles = 250,
                comparisonVehicleLabel = "2021 BMW 330i",
                hasAssignedComparisonVehicle = true,
                effectiveBaselineMpg = 25.0f,
                gasEquivalentCost = 40.00,
                gasGallons = 10.00,
                chargingCost = 0.0,
                chargingKwh = 35.0,
                hasChargingData = true
            )
        )
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = freeWork,
                gasPrice = 4.00f,
                selectedCarId = "car_1",
                onOpenEditSheet = {},
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1"
            )
        }
    }
}

@Preview(name = "Gas Comparison - Single EV No Charging Logged", showBackground = true)
@Composable
private fun GasComparisonSingleEvNoChargingPreview() {
    val noCharging = GasComparisonData(
        totalCost = 32.86,
        totalGallons = 9.00,
        co2Lbs = 177,
        car1Cost = 0.0,
        car1Gallons = 0.0,
        car2Cost = 32.86,
        car2Gallons = 9.00,
        electricityTotalCost = 0.0,
        netFuelSavings = null,
        vehicleItems = listOf(
            VehicleGasComparisonItem(
                carId = "car_2",
                carName = "Bolt EUV",
                isEv = true,
                miles = 252,
                comparisonVehicleLabel = "28 MPG fallback",
                hasAssignedComparisonVehicle = false,
                effectiveBaselineMpg = 28.0f,
                gasEquivalentCost = 32.86,
                gasGallons = 9.00,
                chargingCost = null,
                chargingKwh = 0.0,
                hasChargingData = false
            )
        )
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = noCharging,
                gasPrice = 3.65f,
                selectedCarId = "car_2",
                onOpenEditSheet = {},
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                car2Id = "car_2"
            )
        }
    }
}

@Preview(name = "Gas Comparison - Single ICE Vehicle", showBackground = true)
@Composable
private fun GasComparisonSingleIcePreview() {
    val iceOnly = GasComparisonData(
        totalCost = 40.00,
        totalGallons = 10.00,
        co2Lbs = 196,
        car1Cost = 40.00,
        car1Gallons = 10.00,
        car2Cost = 0.0,
        car2Gallons = 0.0,
        electricityTotalCost = 0.0,
        netFuelSavings = null,
        vehicleItems = listOf(
            VehicleGasComparisonItem(
                carId = "car_ice",
                carName = "Civic",
                isEv = false,
                miles = 320,
                comparisonVehicleLabel = "2020 Honda Civic",
                hasAssignedComparisonVehicle = true,
                effectiveBaselineMpg = 32.0f,
                gasEquivalentCost = 40.00,
                gasGallons = 10.00,
                chargingCost = null,
                chargingKwh = 0.0,
                hasChargingData = false
            )
        )
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = iceOnly,
                gasPrice = 4.00f,
                selectedCarId = "car_ice",
                onOpenEditSheet = {},
                modifier = Modifier.padding(16.dp),
                car1Id = "car_ice"
            )
        }
    }
}

private val multiSampleCars = sampleCars + listOf(
    Car(
        id = "car_3",
        year = 2024,
        make = "Hyundai",
        model = "Ioniq 5",
        trim = "Limited AWD",
        odometer = 9400,
        isEv = true,
        isArchived = false
    ),
    Car(
        id = "car_4",
        year = 2021,
        make = "Honda",
        model = "Civic",
        trim = "Touring",
        odometer = 41200,
        isEv = false,
        isArchived = false
    )
)

@Preview(name = "Scope Strip - 2 Vehicles Light", showBackground = true)
@Composable
private fun InsightsOuterShellScopeStripTwoVehiclesLightPreview() {
    val headerState = InsightsScopeHeaderResolver.resolve(
        currentTab = GarageNavigationTab.INSIGHTS,
        cars = sampleCars,
        hasOdometerData = true,
        hasChargingData = true,
        selectedCarId = null,
        canGoNext = false
    )
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ExpressiveThemeTokens.shellColor
        ) {
            InsightsOuterShellScopeStrip(
                headerState = headerState,
                activeCars = sampleCars,
                selectedCarId = null,
                observationWindowState = InsightsObservationWindowStripState(
                    granularity = InsightsTimeGranularity.WEEKLY,
                    observationWindowLabel = "Oct 21 – Oct 27",
                    canGoPrevious = true,
                    canGoNext = false,
                    showResetAffordance = headerState.showResetAffordance
                ),
                callbacks = InsightsScopeStripCallbacks(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Preview(name = "Scope Strip - 3+ Vehicles Chips Light", showBackground = true)
@Composable
private fun InsightsOuterShellScopeStripMultiVehicleChipsLightPreview() {
    val headerState = InsightsScopeHeaderResolver.resolve(
        currentTab = GarageNavigationTab.INSIGHTS,
        cars = multiSampleCars,
        hasOdometerData = true,
        hasChargingData = true,
        selectedCarId = "car_3",
        canGoNext = false
    )
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ExpressiveThemeTokens.shellColor
        ) {
            InsightsOuterShellScopeStrip(
                headerState = headerState,
                activeCars = multiSampleCars,
                selectedCarId = "car_3",
                observationWindowState = InsightsObservationWindowStripState(
                    granularity = InsightsTimeGranularity.MONTHLY,
                    observationWindowLabel = "October",
                    canGoPrevious = true,
                    canGoNext = false,
                    showResetAffordance = headerState.showResetAffordance
                ),
                callbacks = InsightsScopeStripCallbacks(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Preview(
    name = "Scope Strip - 2 Vehicles Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true
)
@Composable
private fun InsightsOuterShellScopeStripTwoVehiclesDarkPreview() {
    val headerState = InsightsScopeHeaderResolver.resolve(
        currentTab = GarageNavigationTab.INSIGHTS,
        cars = sampleCars,
        hasOdometerData = true,
        hasChargingData = true,
        selectedCarId = "car_1",
        canGoNext = false
    )
    CarLoggerTheme(darkTheme = true) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ExpressiveThemeTokens.shellColor
        ) {
            InsightsOuterShellScopeStrip(
                headerState = headerState,
                activeCars = sampleCars,
                selectedCarId = "car_1",
                observationWindowState = InsightsObservationWindowStripState(
                    granularity = InsightsTimeGranularity.WEEKLY,
                    observationWindowLabel = "Oct 21 – Oct 27",
                    canGoPrevious = true,
                    canGoNext = false,
                    showResetAffordance = headerState.showResetAffordance
                ),
                callbacks = InsightsScopeStripCallbacks(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Preview(
    name = "Scope Strip - 3+ Vehicles Chips Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true
)
@Composable
private fun InsightsOuterShellScopeStripMultiVehicleChipsDarkPreview() {
    val headerState = InsightsScopeHeaderResolver.resolve(
        currentTab = GarageNavigationTab.INSIGHTS,
        cars = multiSampleCars,
        hasOdometerData = true,
        hasChargingData = true,
        selectedCarId = null,
        canGoNext = false
    )
    CarLoggerTheme(darkTheme = true) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ExpressiveThemeTokens.shellColor
        ) {
            InsightsOuterShellScopeStrip(
                headerState = headerState,
                activeCars = multiSampleCars,
                selectedCarId = null,
                observationWindowState = InsightsObservationWindowStripState(
                    granularity = InsightsTimeGranularity.YTD,
                    observationWindowLabel = "2026",
                    canGoPrevious = true,
                    canGoNext = false,
                    showResetAffordance = headerState.showResetAffordance
                ),
                callbacks = InsightsScopeStripCallbacks(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Preview(name = "Scope Strip - Past Window Reset Pill", showBackground = true)
@Composable
private fun InsightsOuterShellScopeStripPastWindowPreview() {
    val headerState = InsightsScopeHeaderResolver.resolve(
        currentTab = GarageNavigationTab.INSIGHTS,
        cars = sampleCars,
        hasOdometerData = true,
        hasChargingData = true,
        selectedCarId = null,
        canGoNext = true
    )
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ExpressiveThemeTokens.shellColor
        ) {
            InsightsOuterShellScopeStrip(
                headerState = headerState,
                activeCars = sampleCars,
                selectedCarId = null,
                observationWindowState = InsightsObservationWindowStripState(
                    granularity = InsightsTimeGranularity.WEEKLY,
                    observationWindowLabel = "Oct 14 – Oct 20",
                    canGoPrevious = true,
                    canGoNext = true,
                    showResetAffordance = headerState.showResetAffordance
                ),
                callbacks = InsightsScopeStripCallbacks(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Preview(
    name = "Scope Strip - Narrow 360dp Cross-Year",
    widthDp = 360,
    showBackground = true
)
@Composable
private fun InsightsOuterShellScopeStripNarrowCrossYearPreview() {
    val headerState = InsightsScopeHeaderResolver.resolve(
        currentTab = GarageNavigationTab.INSIGHTS,
        cars = sampleCars,
        hasOdometerData = true,
        hasChargingData = false,
        selectedCarId = null,
        canGoNext = true
    )
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ExpressiveThemeTokens.shellColor
        ) {
            InsightsOuterShellScopeStrip(
                headerState = headerState,
                activeCars = sampleCars,
                selectedCarId = null,
                observationWindowState = InsightsObservationWindowStripState(
                    granularity = InsightsTimeGranularity.WEEKLY,
                    observationWindowLabel = "Dec 29, 2025 – Jan 4, 2026",
                    canGoPrevious = true,
                    canGoNext = true,
                    showResetAffordance = headerState.showResetAffordance
                ),
                callbacks = InsightsScopeStripCallbacks(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Preview(name = "Scope Strip - Single Vehicle Observation Window Only", showBackground = true)
@Composable
private fun InsightsOuterShellScopeStripSingleVehicleOnlyPreview() {
    val singleCar = listOf(sampleCars.first())
    val headerState = InsightsScopeHeaderResolver.resolve(
        currentTab = GarageNavigationTab.INSIGHTS,
        cars = singleCar,
        hasOdometerData = false,
        hasChargingData = true,
        selectedCarId = null,
        canGoNext = false
    )
    CarLoggerTheme {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ExpressiveThemeTokens.shellColor
        ) {
            InsightsOuterShellScopeStrip(
                headerState = headerState,
                activeCars = singleCar,
                selectedCarId = null,
                observationWindowState = InsightsObservationWindowStripState(
                    granularity = InsightsTimeGranularity.WEEKLY,
                    observationWindowLabel = "Oct 21 – Oct 27",
                    canGoPrevious = true,
                    canGoNext = false,
                    showResetAffordance = headerState.showResetAffordance
                ),
                callbacks = InsightsScopeStripCallbacks(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Preview(
    name = "Scope Strip - Past Window Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true
)
@Composable
private fun InsightsOuterShellScopeStripPastWindowDarkPreview() {
    val singleCar = listOf(sampleCars.first())
    val headerState = InsightsScopeHeaderResolver.resolve(
        currentTab = GarageNavigationTab.INSIGHTS,
        cars = singleCar,
        hasOdometerData = true,
        hasChargingData = true,
        selectedCarId = null,
        canGoNext = true
    )
    CarLoggerTheme(darkTheme = true) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ExpressiveThemeTokens.shellColor
        ) {
            InsightsOuterShellScopeStrip(
                headerState = headerState,
                activeCars = singleCar,
                selectedCarId = null,
                observationWindowState = InsightsObservationWindowStripState(
                    granularity = InsightsTimeGranularity.WEEKLY,
                    observationWindowLabel = "Dec 29, 2025 – Jan 4, 2026",
                    canGoPrevious = true,
                    canGoNext = true,
                    showResetAffordance = headerState.showResetAffordance
                ),
                callbacks = InsightsScopeStripCallbacks(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

