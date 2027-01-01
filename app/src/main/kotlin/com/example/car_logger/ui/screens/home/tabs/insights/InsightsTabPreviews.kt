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
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.insights.ObservationWindowDisplayLabel
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.screens.home.OuterShellScopeStripContent
import com.example.car_logger.ui.screens.home.OuterShellScopeStripContentState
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
        ),
        heroAnchor = com.example.car_logger.data.insights.GasComparisonHeroAnchor(
            title = "EV fleet (2)",
            miles = 559,
            chargingCost = 22.94,
            chargingKwh = 155.0,
            costPerMileDollars = 22.94 / 559.0,
            milesPerKwh = 559.0 / 155.0,
            hasChargingData = true,
            isFleetScope = true,
            fleetSegments = listOf(
                com.example.car_logger.data.insights.FleetShareSegment("car_1", "Model 3", 307, 0.55f, 0),
                com.example.car_logger.data.insights.FleetShareSegment("car_2", "Bolt EUV", 252, 0.45f, 1)
            ),
            maxNetFuelSavings = 65.77,
            maxSavingsBenchmarkId = "sample_ice"
        ),
        benchmarkEvaluations = listOf(
            com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
                benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
                    id = "sample_ice",
                    carId = "car_1",
                    sortOrder = 0,
                    name = "Ford Explorer 2.3L EcoBoost AWD",
                    year = 2025,
                    source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.GAS,
                    ratedMpg = 23f
                ),
                displayLabel = "2025 Ford Explorer 2.3L EcoBoost AWD",
                effectiveMpg = 23f,
                ratedMpg = 23f,
                winterMpgLossPct = 0f,
                isWinterAdjusted = false,
                gasEquivalentCost = 88.71,
                gasGallons = 24.30,
                costPerMileDollars = 88.71 / 559.0,
                netFuelSavings = 65.77
            ),
            com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
                benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
                    id = "sample_hev",
                    carId = "car_1",
                    sortOrder = 1,
                    name = "Toyota RAV4 Hybrid AWD",
                    year = 2025,
                    source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.HYBRID,
                    ratedMpg = 40f
                ),
                displayLabel = "2025 Toyota RAV4 Hybrid AWD",
                effectiveMpg = 40f,
                ratedMpg = 40f,
                winterMpgLossPct = 0f,
                isWinterAdjusted = false,
                gasEquivalentCost = 51.01,
                gasGallons = 13.98,
                costPerMileDollars = 51.01 / 559.0,
                netFuelSavings = 28.07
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
                callbacks = GasComparisonCardCallbacks(),
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1"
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
                callbacks = GasComparisonCardCallbacks(),
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1"
            )
        }
    }
}

private val sampleWinterFleetEvaluations = listOf(
    com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
        benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
            id = "p_ice",
            carId = "car_1",
            sortOrder = 0,
            name = "Ford Explorer 2.3L EcoBoost AWD",
            year = 2025,
            source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
            powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.GAS,
            ratedMpg = 23f
        ),
        displayLabel = "2025 Ford Explorer 2.3L EcoBoost AWD",
        effectiveMpg = 20.2f,
        ratedMpg = 23f,
        winterMpgLossPct = 12f,
        isWinterAdjusted = true,
        gasEquivalentCost = 107.02,
        gasGallons = 27.67,
        costPerMileDollars = 107.02 / 559.0,
        netFuelSavings = 84.08
    ),
    com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
        benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
            id = "p_hev",
            carId = "car_1",
            sortOrder = 1,
            name = "Toyota RAV4 Hybrid AWD",
            year = 2025,
            source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
            powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.HYBRID,
            ratedMpg = 40f
        ),
        displayLabel = "2025 Toyota RAV4 Hybrid AWD",
        effectiveMpg = 32.0f,
        ratedMpg = 40f,
        winterMpgLossPct = 20f,
        isWinterAdjusted = true,
        gasEquivalentCost = 67.59,
        gasGallons = 17.47,
        costPerMileDollars = 67.59 / 559.0,
        netFuelSavings = 44.65
    ),
    com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
        benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
            id = "p_phev",
            carId = "car_1",
            sortOrder = 2,
            name = "Toyota RAV4 Plug-in Hybrid",
            year = 2025,
            source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
            powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.PHEV,
            ratedMpg = 38f,
            electricMiPerKwh = 2.7f,
            evMileSharePct = 65
        ),
        displayLabel = "2025 Toyota RAV4 Plug-in Hybrid",
        effectiveMpg = 30.4f,
        ratedMpg = 38f,
        winterMpgLossPct = 20f,
        isWinterAdjusted = true,
        gasEquivalentCost = 48.21,
        gasGallons = 6.44,
        costPerMileDollars = 48.21 / 559.0,
        netFuelSavings = 25.27,
        phevElectricCost = 23.31,
        phevGasCost = 24.90,
        effectiveElectricMiPerKwh = 2.3f,
        evMileSharePct = 65,
        phevFullElectricCost = 35.86,
        phevFullGasCost = 71.15,
        phevFullGasGallons = 18.39
    )
)

private val sampleWinterFleetGasComparison = GasComparisonData(
    totalCost = 96.40,
    totalGallons = 24.3,
    co2Lbs = 477,
    car1Cost = 52.80,
    car1Gallons = 13.3,
    car2Cost = 43.60,
    car2Gallons = 11.0,
    electricityTotalCost = 22.94,
    netFuelSavings = 73.46,
    winterAdjustmentEnabled = true,
    isWinterAdjustmentActive = true,
    winterClimateLabel = "MI · Cold winter",
    heroAnchor = com.example.car_logger.data.insights.GasComparisonHeroAnchor(
        title = "EV fleet (2)",
        miles = 559,
        chargingCost = 22.94,
        chargingKwh = 155.0,
        costPerMileDollars = 22.94 / 559.0,
        milesPerKwh = 559.0 / 155.0,
        hasChargingData = true,
        isFleetScope = true,
        fleetSegments = listOf(
            com.example.car_logger.data.insights.FleetShareSegment("car_1", "Model 3", 307, 0.55f, 0),
            com.example.car_logger.data.insights.FleetShareSegment("car_2", "Bolt EUV", 252, 0.45f, 1)
        ),
        maxNetFuelSavings = 84.08,
        maxSavingsBenchmarkId = "p_ice"
    ),
    benchmarkEvaluations = sampleWinterFleetEvaluations
)

@Preview(name = "Gas Comparison - All EV Fleet 360dp Light", widthDp = 360, showBackground = true)
@Preview(name = "Gas Comparison - All EV Fleet 360dp Dark", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GasComparisonAllVehiclesEvFleetPreview() {
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = sampleWinterFleetGasComparison,
                gasPrice = 3.87f,
                selectedCarId = null,
                callbacks = GasComparisonCardCallbacks(),
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                gasPriceStateCode = "MI"
            )
        }
    }
}

@Preview(name = "Gas Comparison - 3-Tier PHEV Expanded 360dp Light", widthDp = 360, showBackground = true)
@Preview(name = "Gas Comparison - 3-Tier PHEV Expanded 360dp Dark", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GasComparisonThreeTierPhevExpandedPreview() {
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = sampleWinterFleetGasComparison,
                gasPrice = 3.87f,
                selectedCarId = null,
                callbacks = GasComparisonCardCallbacks(),
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                gasPriceStateCode = "MI",
                initialExpandedBenchmarkId = "p_phev"
            )
        }
    }
}

@Preview(name = "Gas Comparison - Expanded Drawer 360dp Light", widthDp = 360, showBackground = true)
@Preview(name = "Gas Comparison - Expanded Drawer 360dp Dark", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GasComparisonExpandedDrawerPreview() {
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = sampleWinterFleetGasComparison,
                gasPrice = 3.87f,
                selectedCarId = null,
                callbacks = GasComparisonCardCallbacks(),
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                gasPriceStateCode = "MI",
                initialExpandedBenchmarkId = "p_hev"
            )
        }
    }
}

@Preview(name = "Gas Comparison - Single Opponent Min-1 Guard 360dp Light", widthDp = 360, showBackground = true)
@Preview(name = "Gas Comparison - Single Opponent Min-1 Guard 360dp Dark", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GasComparisonSingleOpponentDrawerPreview() {
    val onlyOne = sampleWinterFleetGasComparison.copy(
        benchmarkEvaluations = listOf(sampleWinterFleetEvaluations.first())
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = onlyOne,
                gasPrice = 3.87f,
                selectedCarId = null,
                callbacks = GasComparisonCardCallbacks(),
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                gasPriceStateCode = "MI",
                initialExpandedBenchmarkId = sampleWinterFleetEvaluations.first().benchmark.id
            )
        }
    }
}

@Preview(name = "Gas Comparison - Single EV Light", widthDp = 360, showBackground = true)
@Preview(name = "Gas Comparison - Single EV Dark", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GasComparisonSingleEvWithChargingPreview() {
    val singleEv = GasComparisonData(
        totalCost = 48.00,
        totalGallons = 13.3,
        co2Lbs = 261,
        car1Cost = 48.00,
        car1Gallons = 13.3,
        car2Cost = 0.0,
        car2Gallons = 0.0,
        electricityTotalCost = 12.62,
        netFuelSavings = 35.38,
        winterAdjustmentEnabled = false,
        heroAnchor = com.example.car_logger.data.insights.GasComparisonHeroAnchor(
            title = "Model 3",
            miles = 307,
            chargingCost = 12.62,
            chargingKwh = 85.3,
            costPerMileDollars = 12.62 / 307.0,
            milesPerKwh = 307.0 / 85.3,
            hasChargingData = true,
            isFleetScope = false,
            maxNetFuelSavings = 36.08,
            maxSavingsBenchmarkId = "s_ice"
        ),
        benchmarkEvaluations = listOf(
            com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
                benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
                    id = "s_ice",
                    carId = "car_1",
                    sortOrder = 0,
                    name = "Honda Odyssey 3.5L V6",
                    year = 2025,
                    source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.GAS,
                    ratedMpg = 22f
                ),
                displayLabel = "2025 Honda Odyssey 3.5L V6",
                effectiveMpg = 22f,
                ratedMpg = 22f,
                winterMpgLossPct = 0f,
                isWinterAdjusted = false,
                gasEquivalentCost = 50.93,
                gasGallons = 13.95,
                costPerMileDollars = 50.93 / 307.0,
                netFuelSavings = 38.31
            ),
            com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
                benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
                    id = "s_hev",
                    carId = "car_1",
                    sortOrder = 1,
                    name = "Ford Escape HEV FWD",
                    year = 2025,
                    source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.HYBRID,
                    ratedMpg = 39f
                ),
                displayLabel = "2025 Ford Escape HEV FWD",
                effectiveMpg = 39f,
                ratedMpg = 39f,
                winterMpgLossPct = 0f,
                isWinterAdjusted = false,
                gasEquivalentCost = 28.73,
                gasGallons = 7.87,
                costPerMileDollars = 28.73 / 307.0,
                netFuelSavings = 16.11
            )
        )
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = singleEv,
                gasPrice = 3.65f,
                selectedCarId = "car_1",
                callbacks = GasComparisonCardCallbacks(),
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1",
                gasPriceStateCode = "OH"
            )
        }
    }
}

@Preview(name = "Gas Comparison - Negative Savings Light", widthDp = 360, showBackground = true)
@Preview(name = "Gas Comparison - Negative Savings Dark", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GasComparisonNegativeSavingsPreview() {
    val negative = GasComparisonData(
        totalCost = 26.80,
        totalGallons = 7.4,
        co2Lbs = 145,
        car1Cost = 26.80,
        car1Gallons = 7.4,
        car2Cost = 0.0,
        car2Gallons = 0.0,
        electricityTotalCost = 48.00,
        netFuelSavings = -21.20,
        heroAnchor = com.example.car_logger.data.insights.GasComparisonHeroAnchor(
            title = "Model 3",
            miles = 230,
            chargingCost = 48.00,
            chargingKwh = 80.0,
            costPerMileDollars = 48.00 / 230.0,
            milesPerKwh = 230.0 / 80.0,
            hasChargingData = true,
            isFleetScope = false,
            maxNetFuelSavings = -8.00,
            maxSavingsBenchmarkId = "n_ice"
        ),
        benchmarkEvaluations = listOf(
            com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
                benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
                    id = "n_ice",
                    carId = "car_1",
                    sortOrder = 0,
                    name = "Ford Explorer AWD",
                    year = 2025,
                    source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.GAS,
                    ratedMpg = 23f
                ),
                displayLabel = "2025 Ford Explorer AWD",
                effectiveMpg = 23f,
                ratedMpg = 23f,
                winterMpgLossPct = 0f,
                isWinterAdjusted = false,
                gasEquivalentCost = 40.00,
                gasGallons = 10.0,
                costPerMileDollars = 40.00 / 230.0,
                netFuelSavings = -8.00
            ),
            com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
                benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
                    id = "n_hev",
                    carId = "car_1",
                    sortOrder = 1,
                    name = "Toyota RAV4 Hybrid AWD",
                    year = 2025,
                    source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.HYBRID,
                    ratedMpg = 40f
                ),
                displayLabel = "2025 Toyota RAV4 Hybrid AWD",
                effectiveMpg = 40f,
                ratedMpg = 40f,
                winterMpgLossPct = 0f,
                isWinterAdjusted = false,
                gasEquivalentCost = 23.00,
                gasGallons = 5.75,
                costPerMileDollars = 23.00 / 230.0,
                netFuelSavings = -25.00
            )
        )
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = negative,
                gasPrice = 4.00f,
                selectedCarId = "car_1",
                callbacks = GasComparisonCardCallbacks(),
                modifier = Modifier.padding(16.dp),
                car1Id = "car_1"
            )
        }
    }
}

@Preview(name = "Gas Comparison - No Charging Logged", widthDp = 360, showBackground = true)
@Composable
private fun GasComparisonNoChargingPreview() {
    val noCharging = GasComparisonData(
        totalCost = 40.00,
        totalGallons = 10.0,
        co2Lbs = 196,
        car1Cost = 40.00,
        car1Gallons = 10.0,
        car2Cost = 0.0,
        car2Gallons = 0.0,
        electricityTotalCost = 0.0,
        netFuelSavings = null,
        heroAnchor = com.example.car_logger.data.insights.GasComparisonHeroAnchor(
            title = "Bolt EUV",
            miles = 230,
            chargingCost = null,
            chargingKwh = 0.0,
            costPerMileDollars = null,
            milesPerKwh = null,
            hasChargingData = false,
            isFleetScope = false,
            maxNetFuelSavings = null
        ),
        benchmarkEvaluations = listOf(
            com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
                benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
                    id = "nc_ice",
                    carId = "car_2",
                    sortOrder = 0,
                    name = "Ford Explorer AWD",
                    year = 2025,
                    source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.GAS,
                    ratedMpg = 23f
                ),
                displayLabel = "2025 Ford Explorer AWD",
                effectiveMpg = 23f,
                ratedMpg = 23f,
                winterMpgLossPct = 0f,
                isWinterAdjusted = false,
                gasEquivalentCost = 40.00,
                gasGallons = 10.0,
                costPerMileDollars = 40.00 / 230.0,
                netFuelSavings = null
            ),
            com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation(
                benchmark = com.example.car_logger.data.model.ComparisonBenchmark(
                    id = "nc_hev",
                    carId = "car_2",
                    sortOrder = 1,
                    name = "Toyota RAV4 Hybrid AWD",
                    year = 2025,
                    source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.HYBRID,
                    ratedMpg = 40f
                ),
                displayLabel = "2025 Toyota RAV4 Hybrid AWD",
                effectiveMpg = 40f,
                ratedMpg = 40f,
                winterMpgLossPct = 0f,
                isWinterAdjusted = false,
                gasEquivalentCost = 23.00,
                gasGallons = 5.75,
                costPerMileDollars = 23.00 / 230.0,
                netFuelSavings = null
            )
        )
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            GasComparisonCard(
                gasComparison = noCharging,
                gasPrice = 4.00f,
                selectedCarId = "car_2",
                callbacks = GasComparisonCardCallbacks(),
                modifier = Modifier.padding(16.dp),
                car1Id = "car_2",
                gasPriceStateCode = "CA"
            )
        }
    }
}

private val threeSampleCars = sampleCars + listOf(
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

@Composable
private fun ScopeStripPreviewSurface(
    cars: List<Car>,
    selectedCarId: String?,
    granularity: InsightsTimeGranularity,
    observationWindowLabel: String,
    modifier: Modifier = Modifier,
    displayLabel: ObservationWindowDisplayLabel = ObservationWindowDisplayLabel(observationWindowLabel),
    darkTheme: Boolean = false,
    hasOdometerData: Boolean = true,
    hasChargingData: Boolean = true,
    canGoPrevious: Boolean = true,
    canGoNext: Boolean = false
) {
    val headerState = InsightsScopeHeaderResolver.resolve(
        currentTab = GarageNavigationTab.INSIGHTS,
        cars = cars,
        hasOdometerData = hasOdometerData,
        hasChargingData = hasChargingData,
        selectedCarId = selectedCarId,
        canGoNext = canGoNext
    )
    CarLoggerTheme(darkTheme = darkTheme) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = ExpressiveThemeTokens.shellColor
        ) {
            if (headerState.showOuterStrip) {
                OuterShellScopeStripContent(
                    state = OuterShellScopeStripContentState(
                        vehicleMode = headerState.vehicleFilterMode,
                        vehicleCars = InsightsCalculationEngine.resolveActiveCars(cars),
                        selectedCarId = selectedCarId,
                        showObservationWindowRow = headerState.showObservationWindowRow,
                        observationWindowState = InsightsObservationWindowStripState(
                            granularity = granularity,
                            observationWindowLabel = observationWindowLabel,
                            displayLabel = displayLabel,
                            canGoPrevious = canGoPrevious,
                            canGoNext = canGoNext,
                            showResetAffordance = headerState.showResetAffordance
                        ),
                        onSelectVehicle = {},
                        insightsCallbacks = InsightsScopeStripCallbacks()
                    ),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Preview(name = "Scope Strip - 2 Vehicles Connected Light", showBackground = true)
@Composable
private fun InsightsOuterShellScopeStripTwoVehiclesLightPreview() {
    ScopeStripPreviewSurface(
        cars = sampleCars,
        selectedCarId = "car_1",
        granularity = InsightsTimeGranularity.WEEKLY,
        observationWindowLabel = "Dec 7 – Dec 13",
        displayLabel = ObservationWindowDisplayLabel("Dec 7 – 13")
    )
}

@Preview(name = "Scope Strip - 3 Vehicles Connected Light", showBackground = true)
@Composable
private fun InsightsOuterShellScopeStripThreeVehiclesLightPreview() {
    ScopeStripPreviewSurface(
        cars = threeSampleCars,
        selectedCarId = null,
        granularity = InsightsTimeGranularity.WEEKLY,
        observationWindowLabel = "Dec 7 – Dec 13",
        displayLabel = ObservationWindowDisplayLabel("Dec 7 – 13")
    )
}

@Preview(
    name = "Scope Strip - 3 Vehicles Connected Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true
)
@Composable
private fun InsightsOuterShellScopeStripThreeVehiclesDarkPreview() {
    ScopeStripPreviewSurface(
        cars = threeSampleCars,
        selectedCarId = "car_4",
        granularity = InsightsTimeGranularity.WEEKLY,
        observationWindowLabel = "Dec 7 – Dec 13",
        displayLabel = ObservationWindowDisplayLabel("Dec 7 – 13"),
        darkTheme = true
    )
}

@Preview(name = "Scope Strip - 4+ Vehicles Scrollable Connected Light", showBackground = true)
@Composable
private fun InsightsOuterShellScopeStripMultiVehicleConnectedLightPreview() {
    ScopeStripPreviewSurface(
        cars = multiSampleCars,
        selectedCarId = "car_3",
        granularity = InsightsTimeGranularity.MONTHLY,
        observationWindowLabel = "December"
    )
}

@Preview(
    name = "Scope Strip - 4+ Vehicles Scrollable Connected Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true
)
@Composable
private fun InsightsOuterShellScopeStripMultiVehicleConnectedDarkPreview() {
    ScopeStripPreviewSurface(
        cars = multiSampleCars,
        selectedCarId = null,
        granularity = InsightsTimeGranularity.YTD,
        observationWindowLabel = "2026",
        darkTheme = true
    )
}

@Preview(name = "Scope Strip - 3 Months Rolling Light", widthDp = 360, showBackground = true)
@Composable
private fun InsightsOuterShellScopeStripThreeMonthsLightPreview() {
    ScopeStripPreviewSurface(
        cars = threeSampleCars,
        selectedCarId = null,
        granularity = InsightsTimeGranularity.THREE_MONTHS,
        observationWindowLabel = "Oct – Dec"
    )
}

@Preview(
    name = "Scope Strip - Narrow 360dp 3M Cross-Year Dark",
    widthDp = 360,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true
)
@Composable
private fun InsightsOuterShellScopeStripThreeMonthsCrossYearDarkPreview() {
    ScopeStripPreviewSurface(
        cars = threeSampleCars,
        selectedCarId = null,
        granularity = InsightsTimeGranularity.THREE_MONTHS,
        observationWindowLabel = "Nov 2025 – Jan 2026",
        displayLabel = ObservationWindowDisplayLabel("Nov – Jan", "2025 – 2026"),
        darkTheme = true,
        canGoNext = true
    )
}

@Preview(
    name = "Scope Strip - Narrow 360dp Week Cross-Year",
    widthDp = 360,
    showBackground = true
)
@Composable
private fun InsightsOuterShellScopeStripNarrowCrossYearPreview() {
    ScopeStripPreviewSurface(
        cars = threeSampleCars,
        selectedCarId = null,
        granularity = InsightsTimeGranularity.WEEKLY,
        observationWindowLabel = "Dec 29, 2025 – Jan 4, 2026",
        displayLabel = ObservationWindowDisplayLabel("Dec 29 – Jan 4", "2025 – 2026"),
        hasChargingData = false,
        canGoNext = true
    )
}

@Preview(name = "Driving Activity Card - 3 Months Weekly Bars", widthDp = 360, showBackground = true)
@Composable
private fun DrivingActivityCardThreeMonthsPreview() {
    val weeklyBars = listOf(
        DrivingActivityBar("Oct 1 – Oct 7", "Oct", 120, 80, 200, 0, 0),
        DrivingActivityBar("Oct 8 – Oct 14", "", 150, 95, 245, 0, 0),
        DrivingActivityBar("Oct 15 – Oct 21", "", 95, 60, 155, 0, 0),
        DrivingActivityBar("Oct 22 – Oct 28", "", 180, 110, 290, 0, 0),
        DrivingActivityBar("Oct 29 – Nov 4", "", 140, 85, 225, 0, 0),
        DrivingActivityBar("Nov 5 – Nov 11", "Nov", 110, 75, 185, 0, 0),
        DrivingActivityBar("Nov 12 – Nov 18", "", 165, 90, 255, 0, 0),
        DrivingActivityBar("Nov 19 – Nov 25", "", 130, 105, 235, 0, 0),
        DrivingActivityBar("Nov 26 – Dec 2", "", 145, 80, 225, 0, 0),
        DrivingActivityBar("Dec 3 – Dec 9", "Dec", 175, 115, 290, 0, 0),
        DrivingActivityBar("Dec 10 – Dec 16", "", 125, 70, 195, 0, 0),
        DrivingActivityBar("Dec 17 – Dec 23", "", 155, 95, 250, 0, 0),
        DrivingActivityBar("Dec 24 – Dec 31", "", 90, 60, 150, 0, 0)
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            DrivingActivityCard(
                activityBars = weeklyBars,
                observationWindowText = "Oct – Dec",
                totalMiles = 2800,
                dailyRate = 30.4f,
                car1Name = "Model 3",
                car2Name = "Bolt EUV",
                selectedCarId = null,
                car1Id = "car_1",
                car2Id = "car_2",
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}
