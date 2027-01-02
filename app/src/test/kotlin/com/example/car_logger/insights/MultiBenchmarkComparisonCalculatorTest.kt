package com.example.car_logger.insights

import com.example.car_logger.data.insights.BreakEvenResult
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.MultiBenchmarkComparisonCalculator
import com.example.car_logger.data.insights.VehicleCostHistory
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.insights.InsightsTestFixtures.tsAtHour
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoCalculator
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiBenchmarkComparisonCalculatorTest {

    private fun evCar(
        id: String = "ev1",
        model: String = "Model 3",
        comparisonName: String? = null,
        comparisonMpg: Float? = null,
        comparisonYear: Int? = null,
        comparisonSource: String? = null,
        comparisonPowertrain: String? = null,
        comparisonWinterLossPct: Float? = null
    ) = Car(
        id = id,
        year = 2024,
        make = "Tesla",
        model = model,
        isEv = true,
        comparisonVehicleName = comparisonName,
        comparisonVehicleMpg = comparisonMpg,
        comparisonVehicleYear = comparisonYear,
        comparisonVehicleSource = comparisonSource,
        comparisonVehiclePowertrain = comparisonPowertrain,
        comparisonVehicleWinterLossPct = comparisonWinterLossPct
    )

    @Test
    fun singleEv_evaluatesCustomMultiBenchmarkLineupWithDailyGasPrices() {
        val ev = evCar()
        val benchmarks = listOf(
            ComparisonBenchmark(
                id = "b_ice",
                carId = "ev1",
                sortOrder = 0,
                name = "Explorer AWD",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.GAS,
                ratedMpg = 20f
            ),
            ComparisonBenchmark(
                id = "b_hev",
                carId = "ev1",
                sortOrder = 1,
                name = "RAV4 Hybrid",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.HYBRID,
                ratedMpg = 40f
            )
        )
        // Mon 2026-07-06 to Tue 2026-07-07 (July = 0% winter loss) -> 200 mi total across 2 days (100 mi/day approx)
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10_000, tsAtHour("2026-07-06", 0), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10_100, tsAtHour("2026-07-07", 0), "TELEMETRY"),
            OdometerLogEntity("l3", "ev1", 10_200, tsAtHour("2026-07-08", 0), "TELEMETRY")
        )
        val snapshots = listOf(
            GasPriceSnapshotEntity("2026-07-06", LocalDate.of(2026, 7, 6).toEpochDay(), "MI", 3.00, 1L),
            GasPriceSnapshotEntity("2026-07-07", LocalDate.of(2026, 7, 7).toEpochDay(), "MI", 5.00, 2L)
        )
        val sessions = listOf(
            ChargingSessionEntity(
                id = "c1",
                carId = "ev1",
                startDateMs = tsAtHour("2026-07-06", 12),
                endDateMs = tsAtHour("2026-07-06", 14),
                kwh = 50.0,
                venue = "HOME",
                isSummary = false,
                fingerprint = "fp1"
            )
        )
        val bills = listOf(
            UtilityBillEntity(
                id = "bill1",
                providerName = "DTE",
                startDateMs = tsAtHour("2026-07-01", 0),
                endDateMs = tsAtHour("2026-07-31", 23),
                totalKwh = 500.0,
                totalAmount = 100.0,
                fixedCharges = 0.0,
                calculatedRate = 0.20,
                effectiveRate = 0.20,
                uploadedAtMs = tsAtHour("2026-07-31", 23)
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 3.50f,
            baselineMpg = 28f,
            nowMs = tsAtHour("2026-07-08", 12),
            utilityBills = bills,
            chargingSessions = sessions,
            gasPriceSnapshots = snapshots,
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true,
            comparisonBenchmarks = benchmarks
        )

        val anchor = state.gasComparison.heroAnchor
        assertNotNull(anchor)
        anchor!!
        assertEquals("Model 3", anchor.title)
        assertEquals(200, anchor.miles)
        assertTrue(anchor.hasChargingData)
        assertEquals(10.0, anchor.chargingCost!!, 0.01) // 50 kWh * $0.20
        assertEquals(50.0, anchor.chargingKwh, 0.01)
        assertEquals(0.05, anchor.costPerMileDollars!!, 0.001)
        assertEquals(4.0, anchor.milesPerKwh!!, 0.01)
        assertFalse(anchor.isFleetScope)
        assertTrue(anchor.fleetSegments.isEmpty())

        val evals = state.gasComparison.benchmarkEvaluations
        assertEquals(2, evals.size)

        // Day 1: 100 mi @ $3.00/gal; Day 2: 100 mi @ $5.00/gal
        // ICE (20 MPG): 5 gal * $3 + 5 gal * $5 = 10 gal, $40.00; savings = $40 - $10 = $30.00
        val iceEval = evals[0]
        assertEquals("b_ice", iceEval.benchmark.id)
        assertEquals(20.0f, iceEval.effectiveMpg, 0.01f)
        assertFalse(iceEval.isWinterAdjusted)
        assertEquals(10.0, iceEval.gasGallons, 0.01)
        assertEquals(40.0, iceEval.gasEquivalentCost, 0.05)
        assertEquals(0.20, iceEval.costPerMileDollars!!, 0.002)
        assertEquals(30.0, iceEval.netFuelSavings!!, 0.05)

        // Hybrid (40 MPG): 2.5 gal * $3 + 2.5 gal * $5 = 5 gal, $20.00; savings = $20 - $10 = $10.00
        val hevEval = evals[1]
        assertEquals("b_hev", hevEval.benchmark.id)
        assertEquals(40.0f, hevEval.effectiveMpg, 0.01f)
        assertEquals(5.0, hevEval.gasGallons, 0.01)
        assertEquals(20.0, hevEval.gasEquivalentCost, 0.05)
        assertEquals(0.10, hevEval.costPerMileDollars!!, 0.002)
        assertEquals(10.0, hevEval.netFuelSavings!!, 0.05)

        assertEquals(30.0, anchor.maxNetFuelSavings!!, 0.05)
        assertEquals("b_ice", anchor.maxSavingsBenchmarkId)
    }

    @Test
    fun winterAdjustment_appliesPowertrainDefaultsAndCustomPeakOverrideInJanuary() {
        val ev = evCar()
        val benchmarks = listOf(
            ComparisonBenchmark(
                id = "b_gas",
                carId = "ev1",
                sortOrder = 0,
                name = "Explorer",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.GAS,
                ratedMpg = 25f
            ),
            ComparisonBenchmark(
                id = "b_hev",
                carId = "ev1",
                sortOrder = 1,
                name = "Escape HEV",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.HYBRID,
                ratedMpg = 40f
            ),
            ComparisonBenchmark(
                id = "b_custom",
                carId = "ev1",
                sortOrder = 2,
                name = "Custom SUV",
                year = 2024,
                source = ComparisonVehicleSource.CUSTOM,
                powertrain = ComparisonPowertrain.GAS,
                ratedMpg = 30f,
                customWinterLossPct = 30f
            )
        )
        // Jan 12, 2026 (Monday, seasonal factor = 1.00 in MI severe tier weight = 1.00)
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 1_000, tsAtHour("2026-01-12", 8), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 1_220, tsAtHour("2026-01-12", 18), "TELEMETRY")
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = tsAtHour("2026-01-14", 12),
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true,
            comparisonBenchmarks = benchmarks
        )

        val evals = state.gasComparison.benchmarkEvaluations
        assertEquals(3, evals.size)

        // Gas 12% loss -> 25 * 0.88 = 22.0 MPG -> 220 / 22 = 10.0 gal -> $40.00
        assertEquals(22.0f, evals[0].effectiveMpg, 0.05f)
        assertEquals(12.0f, evals[0].winterMpgLossPct, 0.1f)
        assertTrue(evals[0].isWinterAdjusted)
        assertEquals(40.0, evals[0].gasEquivalentCost, 0.05)

        // Hybrid 20% loss -> 40 * 0.80 = 32.0 MPG -> 220 / 32 = 6.875 gal -> $27.50
        assertEquals(32.0f, evals[1].effectiveMpg, 0.05f)
        assertEquals(20.0f, evals[1].winterMpgLossPct, 0.1f)
        assertTrue(evals[1].isWinterAdjusted)
        assertEquals(27.50, evals[1].gasEquivalentCost, 0.05)

        // Custom 30% loss -> 30 * 0.70 = 21.0 MPG -> 220 / 21 = 10.476 gal -> $41.90
        assertEquals(21.0f, evals[2].effectiveMpg, 0.05f)
        assertEquals(30.0f, evals[2].winterMpgLossPct, 0.1f)
        assertTrue(evals[2].isWinterAdjusted)
        assertEquals(41.90, evals[2].gasEquivalentCost, 0.05)
    }

    @Test
    fun allScope_aggregatesEvFleetOnly_excludesIceCar_andBuildsFleetSegments() {
        val ev1 = evCar(id = "ev1", model = "Model 3")
        val ev2 = evCar(id = "ev2", model = "Blazer EV")
        val ice = Car(id = "ice1", year = 2022, make = "Honda", model = "Civic", isEv = false)

        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10_000, tsAtHour("2026-07-06", 8), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10_300, tsAtHour("2026-07-06", 18), "TELEMETRY"), // 300 mi
            OdometerLogEntity("l3", "ev2", 5_000, tsAtHour("2026-07-06", 8), "TELEMETRY"),
            OdometerLogEntity("l4", "ev2", 5_100, tsAtHour("2026-07-06", 18), "TELEMETRY"), // 100 mi
            OdometerLogEntity("l5", "ice1", 20_000, tsAtHour("2026-07-06", 8), "TELEMETRY"),
            OdometerLogEntity("l6", "ice1", 20_500, tsAtHour("2026-07-06", 18), "TELEMETRY") // 500 mi excluded
        )
        val sessions = listOf(
            ChargingSessionEntity("c1", "ev1", tsAtHour("2026-07-06", 12), tsAtHour("2026-07-06", 14), 75.0, "PUBLIC", directCost = 15.0, isSummary = false, fingerprint = "fp1"),
            ChargingSessionEntity("c2", "ev2", tsAtHour("2026-07-06", 16), tsAtHour("2026-07-06", 18), 25.0, "PUBLIC", directCost = 5.0, isSummary = false, fingerprint = "fp2")
        )
        val ev1Benchmarks = listOf(
            ComparisonBenchmark(
                id = "b_primary",
                carId = "ev1",
                sortOrder = 0,
                name = "Odyssey",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.GAS,
                ratedMpg = 20f
            ),
            ComparisonBenchmark(
                id = "b_hev",
                carId = "ev1",
                sortOrder = 1,
                name = "RAV4 Hybrid",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.HYBRID,
                ratedMpg = 40f
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1, ev2, ice),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = tsAtHour("2026-07-08", 12),
            chargingSessions = sessions,
            winterMpgAdjustmentEnabled = false,
            comparisonBenchmarks = ev1Benchmarks
        )

        val anchor = state.gasComparison.heroAnchor!!
        assertEquals("EV fleet (2)", anchor.title)
        assertTrue(anchor.isFleetScope)
        assertEquals(400, anchor.miles) // 300 + 100 (500 ICE miles excluded!)
        assertEquals(20.0, anchor.chargingCost!!, 0.01) // $15 + $5
        assertEquals(100.0, anchor.chargingKwh, 0.01)
        assertEquals(2, anchor.fleetSegments.size)
        assertEquals(0.75f, anchor.fleetSegments[0].shareFraction, 0.01f)
        assertEquals(0.25f, anchor.fleetSegments[1].shareFraction, 0.01f)

        // 400 EV miles vs 20 MPG @ $4 = 20 gal = $80; savings = $80 - $20 = $60
        val iceEval = state.gasComparison.benchmarkEvaluations[0]
        assertEquals(20.0, iceEval.gasGallons, 0.01)
        assertEquals(80.0, iceEval.gasEquivalentCost, 0.01)
        assertEquals(60.0, iceEval.netFuelSavings!!, 0.01)

        // 400 EV miles vs 40 MPG @ $4 = 10 gal = $40; savings = $40 - $20 = $20
        val hevEval = state.gasComparison.benchmarkEvaluations[1]
        assertEquals(10.0, hevEval.gasGallons, 0.01)
        assertEquals(40.0, hevEval.gasEquivalentCost, 0.01)
        assertEquals(20.0, hevEval.netFuelSavings!!, 0.01)
        assertEquals(60.0, anchor.maxNetFuelSavings!!, 0.01)
    }

    @Test
    fun unconfiguredEv_synthesizesThreeTierDefaultLineup_andHandlesNoChargingAndNegativeSavings() {
        val ev = evCar()
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10_000, tsAtHour("2026-07-06", 8), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10_230, tsAtHour("2026-07-06", 18), "TELEMETRY") // 230 mi
        )

        // Case 1: No charging logged
        val noChargeState = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = tsAtHour("2026-07-08", 12),
            winterMpgAdjustmentEnabled = false
        )
        val noChargeAnchor = noChargeState.gasComparison.heroAnchor!!
        assertFalse(noChargeAnchor.hasChargingData)
        assertNull(noChargeAnchor.chargingCost)
        assertNull(noChargeAnchor.maxNetFuelSavings)
        assertEquals(3, noChargeState.gasComparison.benchmarkEvaluations.size)
        assertTrue(noChargeState.gasComparison.benchmarkEvaluations.all { it.isDefaultGenerated && it.netFuelSavings == null })
        assertEquals(
            ComparisonPowertrain.GAS,
            noChargeState.gasComparison.benchmarkEvaluations[0].benchmark.powertrain
        )
        assertEquals(
            ComparisonPowertrain.HYBRID,
            noChargeState.gasComparison.benchmarkEvaluations[1].benchmark.powertrain
        )
        assertEquals(
            ComparisonPowertrain.PHEV,
            noChargeState.gasComparison.benchmarkEvaluations[2].benchmark.powertrain
        )
        assertEquals(
            2.7f,
            noChargeState.gasComparison.benchmarkEvaluations[2].benchmark.electricMiPerKwh!!,
            0.001f
        )
        assertEquals(
            65,
            noChargeState.gasComparison.benchmarkEvaluations[2].benchmark.evMileSharePct
        )
        // Explorer 23 MPG: 230 / 23 = 10 gal -> $40.00
        assertEquals(10.0, noChargeState.gasComparison.benchmarkEvaluations[0].gasGallons, 0.01)
        assertEquals(40.0, noChargeState.gasComparison.benchmarkEvaluations[0].gasEquivalentCost, 0.01)

        // Case 2: Expensive public DC fast charging yields negative net savings
        val expensiveSession = listOf(
            ChargingSessionEntity(
                id = "dc1",
                carId = "ev1",
                startDateMs = tsAtHour("2026-07-06", 12),
                endDateMs = tsAtHour("2026-07-06", 13),
                kwh = 80.0,
                venue = "PUBLIC",
                directCost = 48.00,
                isSummary = false,
                fingerprint = "fp_dc1"
            )
        )
        val negativeState = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = tsAtHour("2026-07-08", 12),
            chargingSessions = expensiveSession,
            winterMpgAdjustmentEnabled = false
        )
        val negAnchor = negativeState.gasComparison.heroAnchor!!
        // Explorer: $40 - $48 = -$8; RAV4 Hybrid: $23 - $48 = -$25; max is -$8
        assertEquals(-8.0, negativeState.gasComparison.benchmarkEvaluations[0].netFuelSavings!!, 0.05)
        assertEquals(-25.0, negativeState.gasComparison.benchmarkEvaluations[1].netFuelSavings!!, 0.05)
        assertEquals(-8.0, negAnchor.maxNetFuelSavings!!, 0.05)
    }

    @Test
    fun slotZeroParity_matchesVehicleInsightsBentoCalculator() {
        val ev = evCar(
            comparisonName = "Explorer 2.3L EcoBoost AWD",
            comparisonMpg = 23f,
            comparisonYear = 2025,
            comparisonSource = "EPA_CATALOG",
            comparisonPowertrain = "GAS"
        )
        val slotZero = ComparisonBenchmark(
            id = "slot0",
            carId = "ev1",
            sortOrder = 0,
            name = "Explorer 2.3L EcoBoost AWD",
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.GAS,
            ratedMpg = 23f
        )
        val secondary = ComparisonBenchmark(
            id = "slot1",
            carId = "ev1",
            sortOrder = 1,
            name = "RAV4 Hybrid AWD",
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.HYBRID,
            ratedMpg = 40f
        )
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10_000, tsAtHour("2026-07-06", 8), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10_230, tsAtHour("2026-07-08", 10), "TELEMETRY")
        )
        val sessions = listOf(
            ChargingSessionEntity("c1", "ev1", tsAtHour("2026-07-06", 12), tsAtHour("2026-07-06", 14), 60.0, "PUBLIC", directCost = 12.0, isSummary = false, fingerprint = "fp1")
        )
        val nowMs = tsAtHour("2026-07-08", 12)

        val insightsState = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = nowMs,
            chargingSessions = sessions,
            winterMpgAdjustmentEnabled = false,
            comparisonBenchmarks = listOf(slotZero, secondary)
        )
        val bento = VehicleInsightsBentoCalculator.compute(
            targetCar = ev,
            allCars = listOf(ev),
            allLogs = logs,
            records = emptyList(),
            costHistory = VehicleCostHistory(
                lifetimeTotalCost = 0.0,
                lifetimeCostPerMile = null,
                yearlyBreakdowns = emptyList(),
                averageAnnualSpend = 0.0
            ),
            utilityBills = emptyList(),
            chargingSessions = sessions,
            gasPrice = 4.00f,
            baselineMpg = 28f,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false,
            nowMs = nowMs,
            winterMpgAdjustmentEnabled = false
        )

        val slot0Eval = insightsState.gasComparison.benchmarkEvaluations.first()
        assertEquals(bento.weekly.gasEquivalentCost, slot0Eval.gasEquivalentCost, 0.01)
        assertEquals(bento.weekly.gasGallonsSaved, slot0Eval.gasGallons, 0.01)
        assertEquals(bento.weekly.netFuelSavings!!, slot0Eval.netFuelSavings!!, 0.01)
        assertEquals(bento.weekly.gasEquivalentCost, insightsState.gasComparison.totalCost, 0.01)
        assertEquals(bento.weekly.netFuelSavings!!, insightsState.gasComparison.netFuelSavings!!, 0.01)
        assertEquals(3, MultiBenchmarkComparisonCalculator.defaultLineupForCar("ev1").size)
    }

    @Test
    fun computeBreakEven_coversPriceNoChargingTinyGallonsAndPhevCases() {
        val priceResult = MultiBenchmarkComparisonCalculator.computeBreakEven(
            evChargingCost = 22.94,
            gasGallons = 24.30
        )
        assertTrue(priceResult is BreakEvenResult.Price)
        assertEquals(
            0.944,
            (priceResult as BreakEvenResult.Price).dollarsPerGallon,
            0.001
        )

        val freeChargeResult = MultiBenchmarkComparisonCalculator.computeBreakEven(
            evChargingCost = 0.0,
            gasGallons = 10.0
        )
        assertEquals(BreakEvenResult.Price(0.0), freeChargeResult)

        assertEquals(
            BreakEvenResult.NoCharging,
            MultiBenchmarkComparisonCalculator.computeBreakEven(
                evChargingCost = null,
                gasGallons = 10.0
            )
        )
        assertEquals(
            BreakEvenResult.NoCharging,
            MultiBenchmarkComparisonCalculator.computeBreakEven(
                evChargingCost = Double.NaN,
                gasGallons = 10.0
            )
        )
        assertEquals(
            BreakEvenResult.NoCharging,
            MultiBenchmarkComparisonCalculator.computeBreakEven(
                evChargingCost = 12.0,
                gasGallons = 0.0
            )
        )
        assertEquals(
            BreakEvenResult.NoCharging,
            MultiBenchmarkComparisonCalculator.computeBreakEven(
                evChargingCost = 12.0,
                gasGallons = 0.01
            )
        )
        assertEquals(
            BreakEvenResult.EvOnly,
            MultiBenchmarkComparisonCalculator.computeBreakEven(
                evChargingCost = 12.0,
                gasGallons = 0.01,
                isPhev = true
            )
        )
        assertEquals(
            BreakEvenResult.AlwaysEv,
            MultiBenchmarkComparisonCalculator.computeBreakEven(
                evChargingCost = 12.0,
                gasGallons = 5.0,
                phevElecCost = 12.0,
                isPhev = true
            )
        )
        val phevResidual = MultiBenchmarkComparisonCalculator.computeBreakEven(
            evChargingCost = 15.0,
            gasGallons = 5.0,
            phevElecCost = 5.0,
            isPhev = true
        )
        assertEquals(
            2.0,
            (phevResidual as BreakEvenResult.Price).dollarsPerGallon,
            0.001
        )
    }

    @Test
    fun phevDualFuel_splitsMilesUsingHouseholdEffectiveRateAndDailyGasPrices() {
        val ev = evCar()
        val phev = ComparisonBenchmark(
            id = "b_phev",
            carId = "ev1",
            sortOrder = 0,
            name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.PHEV,
            ratedMpg = 40f,
            electricMiPerKwh = 2.5f,
            evMileSharePct = 60
        )
        // Mon 2026-07-06 to Tue 2026-07-07 (July = 0% winter loss) -> 100 mi/day = 200 mi total
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10_000, tsAtHour("2026-07-06", 0), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10_100, tsAtHour("2026-07-07", 0), "TELEMETRY"),
            OdometerLogEntity("l3", "ev1", 10_200, tsAtHour("2026-07-08", 0), "TELEMETRY")
        )
        val snapshots = listOf(
            GasPriceSnapshotEntity("2026-07-06", LocalDate.of(2026, 7, 6).toEpochDay(), "MI", 3.00, 1L),
            GasPriceSnapshotEntity("2026-07-07", LocalDate.of(2026, 7, 7).toEpochDay(), "MI", 5.00, 2L)
        )
        val sessions = listOf(
            ChargingSessionEntity(
                id = "c1",
                carId = "ev1",
                startDateMs = tsAtHour("2026-07-06", 12),
                endDateMs = tsAtHour("2026-07-06", 14),
                kwh = 50.0,
                venue = "HOME",
                isSummary = false,
                fingerprint = "fp1"
            )
        )
        val bills = listOf(
            UtilityBillEntity(
                id = "bill1",
                providerName = "DTE",
                startDateMs = tsAtHour("2026-07-01", 0),
                endDateMs = tsAtHour("2026-07-31", 23),
                totalKwh = 500.0,
                totalAmount = 100.0,
                fixedCharges = 0.0,
                calculatedRate = 0.20,
                effectiveRate = 0.20,
                uploadedAtMs = tsAtHour("2026-07-31", 23)
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 3.50f,
            baselineMpg = 28f,
            nowMs = tsAtHour("2026-07-08", 12),
            utilityBills = bills,
            chargingSessions = sessions,
            defaultElectricityRate = 0.12f,
            gasPriceSnapshots = snapshots,
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true,
            comparisonBenchmarks = listOf(phev)
        )

        val eval = state.gasComparison.benchmarkEvaluations.single()
        val phevBreakdown = eval.phevBreakdown!!
        // 200 mi * 60% = 120 EV mi / 2.5 mi/kWh = 48 kWh * $0.20/kWh = $9.60 elec
        // 200 mi * 40% = 80 gas mi (40 mi/day) / 40 MPG = 1 gal/day -> 1*$3 + 1*$5 = $8.00 gas, 2.0 gal
        // Total = $17.60; EV charging = 50 * $0.20 = $10.00 -> savings = $7.60
        assertEquals(9.60, phevBreakdown.electricCost, 0.01)
        assertEquals(8.00, phevBreakdown.gasCost, 0.01)
        assertEquals(17.60, eval.gasEquivalentCost, 0.01)
        assertEquals(2.0, eval.gasGallons, 0.01)
        assertEquals(2.5f, phevBreakdown.effectiveElectricMiPerKwh, 0.01f)
        assertEquals(40.0f, eval.effectiveMpg, 0.01f)
        assertEquals(60, phevBreakdown.evMileSharePct)
        assertEquals(7.60, eval.netFuelSavings!!, 0.01)
        assertEquals(17.60 / 200.0, eval.costPerMileDollars!!, 0.001)
    }

    @Test
    fun phevDualFuel_fallsBackToDefaultElectricityRateWhenNoUtilityBillExists() {
        val ev = evCar()
        val phev = ComparisonBenchmark(
            id = "b_phev",
            carId = "ev1",
            sortOrder = 0,
            name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.PHEV,
            ratedMpg = 40f,
            electricMiPerKwh = 2.5f,
            evMileSharePct = 50
        )
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10_000, tsAtHour("2026-07-06", 8), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10_200, tsAtHour("2026-07-06", 18), "TELEMETRY")
        )
        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = tsAtHour("2026-07-08", 12),
            defaultElectricityRate = 0.15f,
            winterMpgAdjustmentEnabled = false,
            comparisonBenchmarks = listOf(phev)
        )

        val eval = state.gasComparison.benchmarkEvaluations.single()
        val phevBreakdown = eval.phevBreakdown!!
        // 100 EV mi / 2.5 = 40 kWh * $0.15 = $6.00; 100 gas mi / 40 = 2.5 gal * $4.00 = $10.00 -> $16.00
        assertEquals(6.00, phevBreakdown.electricCost, 0.01)
        assertEquals(10.00, phevBreakdown.gasCost, 0.01)
        assertEquals(16.00, eval.gasEquivalentCost, 0.01)
        assertEquals(2.5, eval.gasGallons, 0.01)
        assertNull(eval.netFuelSavings)
    }

    @Test
    fun phevWinterDegradation_applies20PctGasAnd15PctElectricLossInJanuary() {
        val ev = evCar()
        val phev = ComparisonBenchmark(
            id = "b_phev",
            carId = "ev1",
            sortOrder = 0,
            name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.PHEV,
            ratedMpg = 40f,
            electricMiPerKwh = 2.0f,
            evMileSharePct = 50
        )
        // Jan 12, 2026 (MI severe tier = 1.0, Jan factor = 1.0):
        // Gas MPG: 40 * 0.80 = 32.0 MPG; Elec: 2.0 * 0.85 = 1.70 mi/kWh
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 1_000, tsAtHour("2026-01-12", 8), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 1_200, tsAtHour("2026-01-12", 18), "TELEMETRY")
        )
        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = tsAtHour("2026-01-14", 12),
            defaultElectricityRate = 0.17f,
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true,
            comparisonBenchmarks = listOf(phev)
        )

        val eval = state.gasComparison.benchmarkEvaluations.single()
        val phevBreakdown = eval.phevBreakdown!!
        // 100 EV mi / 1.7 mi/kWh * $0.17 = $10.00
        // 100 gas mi / 32.0 MPG = 3.125 gal * $4.00 = $12.50
        assertEquals(32.0f, eval.effectiveMpg, 0.05f)
        assertEquals(20.0f, eval.winterMpgLossPct, 0.1f)
        assertTrue(eval.isWinterAdjusted)
        assertEquals(1.70f, phevBreakdown.effectiveElectricMiPerKwh, 0.01f)
        assertEquals(10.00, phevBreakdown.electricCost, 0.01)
        assertEquals(12.50, phevBreakdown.gasCost, 0.01)
        assertEquals(22.50, eval.gasEquivalentCost, 0.01)
        assertEquals(3.125, eval.gasGallons, 0.01)
    }

    @Test
    fun phevZeroEquivalentCost_computesNegativeNetFuelSavings() {
        val ev = evCar()
        val phev = ComparisonBenchmark(
            id = "b_phev_zero",
            carId = "ev1",
            sortOrder = 0,
            name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.PHEV,
            ratedMpg = 38f,
            electricMiPerKwh = 2.5f,
            evMileSharePct = 100
        )
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10_000, tsAtHour("2026-07-06", 8), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10_100, tsAtHour("2026-07-06", 18), "TELEMETRY")
        )
        val sessions = listOf(
            ChargingSessionEntity(
                id = "c_pub",
                carId = "ev1",
                startDateMs = tsAtHour("2026-07-06", 12),
                endDateMs = tsAtHour("2026-07-06", 13),
                kwh = 40.0,
                venue = "PUBLIC",
                directCost = 10.0,
                isSummary = false,
                fingerprint = "fp_pub"
            )
        )
        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = tsAtHour("2026-07-08", 12),
            chargingSessions = sessions,
            defaultElectricityRate = 0.0f,
            winterMpgAdjustmentEnabled = false,
            comparisonBenchmarks = listOf(phev)
        )

        val eval = state.gasComparison.benchmarkEvaluations.single()
        assertEquals(0.0, eval.gasEquivalentCost, 0.001)
        assertEquals(-10.0, eval.netFuelSavings!!, 0.001)

        val recomputed = MultiBenchmarkComparisonCalculator.recomputePhevForEvShare(
            evaluation = eval,
            evMileSharePct = 100,
            evChargingCost = 10.0,
            anchorMiles = 100
        )
        assertEquals(0.0, recomputed.gasEquivalentCost, 0.001)
        assertEquals(-10.0, recomputed.netFuelSavings!!, 0.001)
    }

    @Test
    fun phevBreakEvenAndAllScope_coverEvOnlyAlwaysEvFleetRollupAndSlotZeroBentoParity() {
        val ev1 = evCar(id = "ev1", model = "Model 3")
        val ev2 = evCar(id = "ev2", model = "Blazer EV")
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10_000, tsAtHour("2026-07-06", 8), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10_200, tsAtHour("2026-07-06", 18), "TELEMETRY"),
            OdometerLogEntity("l3", "ev2", 5_000, tsAtHour("2026-07-06", 8), "TELEMETRY"),
            OdometerLogEntity("l4", "ev2", 5_100, tsAtHour("2026-07-06", 18), "TELEMETRY")
        )
        val sessions = listOf(
            ChargingSessionEntity("c1", "ev1", tsAtHour("2026-07-06", 12), tsAtHour("2026-07-06", 14), 50.0, "PUBLIC", directCost = 8.0, isSummary = false, fingerprint = "fp1"),
            ChargingSessionEntity("c2", "ev2", tsAtHour("2026-07-06", 16), tsAtHour("2026-07-06", 18), 25.0, "PUBLIC", directCost = 4.0, isSummary = false, fingerprint = "fp2")
        )
        val phev100Ev = ComparisonBenchmark(
            id = "b_phev_100",
            carId = "ev1",
            sortOrder = 0,
            name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.PHEV,
            ratedMpg = 38f,
            electricMiPerKwh = 2.5f,
            evMileSharePct = 100
        )
        val phev60Ev = phev100Ev.copy(id = "b_phev_60", sortOrder = 1, evMileSharePct = 60)
        val nowMs = tsAtHour("2026-07-08", 12)

        // All scope: 300 fleet EV mi, $12 fleet charging, default rate $0.20/kWh
        val allState = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1, ev2),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = nowMs,
            chargingSessions = sessions,
            defaultElectricityRate = 0.20f,
            winterMpgAdjustmentEnabled = false,
            comparisonBenchmarks = listOf(phev100Ev, phev60Ev)
        )
        val evOnlyEval = allState.gasComparison.benchmarkEvaluations[0]
        val evOnlyBreakdown = evOnlyEval.phevBreakdown!!
        assertEquals(0.0, evOnlyEval.gasGallons, 0.001)
        assertEquals(24.0, evOnlyBreakdown.electricCost, 0.01) // 300 / 2.5 * 0.20
        assertEquals(0.0, evOnlyBreakdown.gasCost, 0.01)
        assertEquals(
            BreakEvenResult.EvOnly,
            MultiBenchmarkComparisonCalculator.computeBreakEven(
                evChargingCost = allState.gasComparison.heroAnchor!!.chargingCost,
                gasGallons = evOnlyEval.gasGallons,
                phevElecCost = evOnlyBreakdown.electricCost,
                isPhev = true
            )
        )

        val alwaysEvEval = allState.gasComparison.benchmarkEvaluations[1]
        val alwaysEvBreakdown = alwaysEvEval.phevBreakdown!!
        // 180 EV mi / 2.5 * 0.20 = $14.40 > $12.00 EV charging -> Always EV
        assertEquals(14.40, alwaysEvBreakdown.electricCost, 0.01)
        assertEquals(
            BreakEvenResult.AlwaysEv,
            MultiBenchmarkComparisonCalculator.computeBreakEven(
                evChargingCost = allState.gasComparison.heroAnchor!!.chargingCost,
                gasGallons = alwaysEvEval.gasGallons,
                phevElecCost = alwaysEvBreakdown.electricCost,
                isPhev = true
            )
        )

        // Slot-0 Bento parity with PHEV in slot 0 (single car scope)
        val singleEvLogs = logs.filter { it.carId == "ev1" }
        val singleEvSessions = sessions.filter { it.carId == "ev1" }
        val singleBenchmarks = listOf(phev60Ev.copy(sortOrder = 0))
        val singleState = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1),
            allLogs = singleEvLogs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28f,
            nowMs = nowMs,
            chargingSessions = singleEvSessions,
            defaultElectricityRate = 0.20f,
            winterMpgAdjustmentEnabled = false,
            comparisonBenchmarks = singleBenchmarks
        )
        val bento = VehicleInsightsBentoCalculator.compute(
            targetCar = ev1,
            allCars = listOf(ev1),
            allLogs = singleEvLogs,
            records = emptyList(),
            costHistory = VehicleCostHistory(
                lifetimeTotalCost = 0.0,
                lifetimeCostPerMile = null,
                yearlyBreakdowns = emptyList(),
                averageAnnualSpend = 0.0
            ),
            utilityBills = emptyList(),
            chargingSessions = singleEvSessions,
            gasPrice = 4.00f,
            baselineMpg = 28f,
            defaultElectricityRate = 0.20f,
            useCustomElectricityRate = false,
            nowMs = nowMs,
            winterMpgAdjustmentEnabled = false,
            comparisonBenchmarks = singleBenchmarks
        )
        val slot0Eval = singleState.gasComparison.benchmarkEvaluations.single()
        assertEquals(slot0Eval.gasEquivalentCost, singleState.gasComparison.totalCost, 0.01)
        assertEquals(slot0Eval.gasGallons, singleState.gasComparison.totalGallons, 0.01)
        assertEquals(slot0Eval.netFuelSavings!!, singleState.gasComparison.netFuelSavings!!, 0.01)
        assertEquals(slot0Eval.gasEquivalentCost, bento.weekly.gasEquivalentCost, 0.01)
        assertEquals(slot0Eval.gasGallons, bento.weekly.gasGallonsSaved, 0.01)
        assertEquals(slot0Eval.netFuelSavings!!, bento.weekly.netFuelSavings!!, 0.01)

        // Live drag recompute from 100% down to 60% and down to 0% matches exact dual-fuel math
        val draggedTo60 = MultiBenchmarkComparisonCalculator.recomputePhevForEvShare(
            evaluation = evOnlyEval,
            evMileSharePct = 60,
            evChargingCost = 12.0,
            anchorMiles = 300
        )
        val dragged60Breakdown = draggedTo60.phevBreakdown!!
        assertEquals(alwaysEvBreakdown.electricCost, dragged60Breakdown.electricCost, 0.01)
        assertEquals(alwaysEvBreakdown.gasCost, dragged60Breakdown.gasCost, 0.01)
        assertEquals(alwaysEvEval.gasEquivalentCost, draggedTo60.gasEquivalentCost, 0.01)
        assertEquals(alwaysEvEval.gasGallons, draggedTo60.gasGallons, 0.01)
        assertEquals(alwaysEvEval.netFuelSavings!!, draggedTo60.netFuelSavings!!, 0.01)
        assertEquals(60, dragged60Breakdown.evMileSharePct)

        val draggedTo0 = MultiBenchmarkComparisonCalculator.recomputePhevForEvShare(
            evaluation = draggedTo60,
            evMileSharePct = 0,
            evChargingCost = 12.0,
            anchorMiles = 300
        )
        val dragged0Breakdown = draggedTo0.phevBreakdown!!
        assertEquals(0.0, dragged0Breakdown.electricCost, 0.01)
        assertEquals(300.0 / 38.0, draggedTo0.gasGallons, 0.01)
        assertEquals(dragged0Breakdown.gasCost, draggedTo0.gasEquivalentCost, 0.01)
    }
}
