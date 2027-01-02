package com.example.car_logger.insights

import com.example.car_logger.data.gas.UsStateCatalog
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.CustomWinterLossParseResult
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.VehicleCostHistory
import com.example.car_logger.data.insights.WinterClimateTier
import com.example.car_logger.data.insights.WinterDegradationConfig
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.insights.InsightsTestFixtures.startMs
import com.example.car_logger.insights.InsightsTestFixtures.tsAtHour
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoCalculator
import java.time.LocalDate
import java.time.Month
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WinterMpgDegradationTest {

    @Test
    fun powertrainInference_distinguishesHybridsAndPhevsFromGasAndMildHybrids() {
        val hybridCases = listOf(
            "Ford Escape HEV FWD",
            "Toyota RAV4 Hybrid AWD",
            "Toyota Prius Limited",
            "Ford F-150 PowerBoost",
            "Honda Insight Touring",
            "Kia Niro EX",
            "Hyundai Ioniq Blue",
            "Toyota Venza LE",
            "Lexus ES 300h",
            "Lexus NX 350h"
        )
        hybridCases.forEach { text ->
            assertEquals("Expected HYBRID for '$text'", ComparisonPowertrain.HYBRID, ComparisonPowertrain.inferFromText(text))
        }

        val phevCases = listOf(
            "Honda Clarity Plug-in",
            "Jeep Wrangler 4xe",
            "Toyota RAV4 Prime SE",
            "Chrysler Pacifica Plug-in Hybrid",
            "Ford Escape PHEV FWD",
            "Hyundai Tucson Plug In Hybrid"
        )
        phevCases.forEach { text ->
            assertEquals("Expected PHEV for '$text'", ComparisonPowertrain.PHEV, ComparisonPowertrain.inferFromText(text))
        }

        val gasCases = listOf(
            "Chevrolet Equinox 1.5L Turbo",
            "Chevy Malibu LT",
            "Honda Civic EX",
            "Honda Odyssey 3.5L V6",
            "Mazda CX-90 3.3L Mild Hybrid AWD",
            "BMW X5 xDrive40i MHEV",
            "Ford F-150 3.5L EcoBoost",
            null,
            "   "
        )
        gasCases.forEach { text ->
            assertEquals("Expected GAS for '$text'", ComparisonPowertrain.GAS, ComparisonPowertrain.inferFromText(text))
        }

        assertEquals(
            ComparisonPowertrain.HYBRID,
            ComparisonPowertrain.inferFromFuelEconomy(atvType = "Hybrid", make = "Ford", model = "Maverick", transmission = null)
        )
        assertEquals(
            ComparisonPowertrain.PHEV,
            ComparisonPowertrain.inferFromFuelEconomy(atvType = "Plug-in Hybrid", make = "Kia", model = "Sportage", transmission = null)
        )
        assertEquals(
            ComparisonPowertrain.PHEV,
            ComparisonPowertrain.inferFromFuelEconomy(atvType = "PHEV", make = "Ford", model = "Escape", transmission = null)
        )
        assertEquals(
            ComparisonPowertrain.GAS,
            ComparisonPowertrain.inferFromFuelEconomy(atvType = "Mild Hybrid", make = "Mazda", model = "CX-90", transmission = null)
        )
        assertEquals(
            ComparisonPowertrain.HYBRID,
            ComparisonPowertrain.inferFromFuelEconomy(atvType = null, make = "Toyota", model = "RAV4 Hybrid", transmission = null)
        )
        assertEquals(
            ComparisonPowertrain.PHEV,
            ComparisonPowertrain.inferFromFuelEconomy(atvType = null, make = "Toyota", model = "RAV4 Prime", transmission = null)
        )
        assertEquals(
            ComparisonPowertrain.GAS,
            ComparisonPowertrain.inferFromFuelEconomy(atvType = null, make = "Chevrolet", model = "Equinox", transmission = "Automatic")
        )
    }

    @Test
    fun phevWinterDegradation_appliesSeparateGasAndElectricPeaksAndHarmonicMean() {
        assertEquals(20f, ComparisonPowertrain.PHEV.defaultPeakWinterLossPct, 0.001f)
        assertEquals(15f, WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_PEAK_WINTER_LOSS_PCT, 0.001f)
        assertEquals(2.7f, WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH, 0.001f)
        assertEquals(65, com.example.car_logger.data.model.ComparisonBenchmark.DEFAULT_EV_MILE_SHARE_PCT)

        assertEquals(15f, WinterMpgDegradationCalculator.resolveElectricPeakLossPct("MI"), 0.001f)
        assertEquals(9.75f, WinterMpgDegradationCalculator.resolveElectricPeakLossPct("VA"), 0.001f)
        assertEquals(0f, WinterMpgDegradationCalculator.resolveElectricPeakLossPct("FL"), 0.001f)

        // Jan 15 in MI (factor = 1.0, tier = 1.0): 2.7 * (1 - 0.15) = 2.295 mi/kWh
        val janEff = WinterMpgDegradationCalculator.effectiveElectricMiPerKwhForDate(
            ratedMiPerKwh = 2.7f,
            date = LocalDate.of(2026, 1, 15),
            stateCode = "MI",
            enabled = true
        )
        assertEquals(2.295, janEff, 0.001)

        // July in MI (factor = 0.0): unchanged
        val julyEff = WinterMpgDegradationCalculator.effectiveElectricMiPerKwhForDate(
            ratedMiPerKwh = 2.7f,
            date = LocalDate.of(2026, 7, 15),
            stateCode = "MI",
            enabled = true
        )
        assertEquals(2.7, julyEff, 0.001)

        // Disabled: unchanged even in Jan
        val disabledEff = WinterMpgDegradationCalculator.effectiveElectricMiPerKwhForDate(
            ratedMiPerKwh = 2.7f,
            date = LocalDate.of(2026, 1, 15),
            stateCode = "MI",
            enabled = false
        )
        assertEquals(2.7, disabledEff, 0.001)

        // Harmonic mean over Jan 31 (factor 1.0 -> 2.295) and Feb 1 (factor 0.9 -> 2.7 * 0.865 = 2.3355)
        val rangeEff = WinterMpgDegradationCalculator.effectiveElectricMiPerKwhForDateRange(
            ratedMiPerKwh = 2.7f,
            startDate = LocalDate.of(2026, 1, 31),
            endDate = LocalDate.of(2026, 2, 1),
            stateCode = "MI",
            enabled = true
        )
        val expectedHarmonic = 2.0 / ((1.0 / 2.295) + (1.0 / (2.7 * (1.0 - 0.15 * 0.9))))
        assertEquals(expectedHarmonic, rangeEff, 0.001)
    }

    @Test
    fun climateTiersAndSeasonalCurve_partitionAllUsStatesAndFollowNovThroughMarCurve() {
        val grouped = UsStateCatalog.states.groupBy { WinterMpgDegradationCalculator.climateTierForState(it.code) }
        assertEquals(51, grouped.values.sumOf { it.size })
        assertEquals(24, grouped[WinterClimateTier.SEVERE]?.size)
        assertEquals(16, grouped[WinterClimateTier.MODERATE]?.size)
        assertEquals(9, grouped[WinterClimateTier.MILD]?.size)
        assertEquals(2, grouped[WinterClimateTier.TROPICAL]?.size)

        assertEquals(WinterClimateTier.SEVERE, WinterMpgDegradationCalculator.climateTierForState("MI"))
        assertEquals(WinterClimateTier.SEVERE, WinterMpgDegradationCalculator.climateTierForState("oh"))
        assertEquals(WinterClimateTier.SEVERE, WinterMpgDegradationCalculator.climateTierForState("MN"))
        assertEquals(WinterClimateTier.MODERATE, WinterMpgDegradationCalculator.climateTierForState("VA"))
        assertEquals(WinterClimateTier.MODERATE, WinterMpgDegradationCalculator.climateTierForState("WA"))
        assertEquals(WinterClimateTier.MODERATE, WinterMpgDegradationCalculator.climateTierForState("DC"))
        assertEquals(WinterClimateTier.MILD, WinterMpgDegradationCalculator.climateTierForState("CA"))
        assertEquals(WinterClimateTier.MILD, WinterMpgDegradationCalculator.climateTierForState("TX"))
        assertEquals(WinterClimateTier.MILD, WinterMpgDegradationCalculator.climateTierForState("GA"))
        assertEquals(WinterClimateTier.TROPICAL, WinterMpgDegradationCalculator.climateTierForState("FL"))
        assertEquals(WinterClimateTier.TROPICAL, WinterMpgDegradationCalculator.climateTierForState("HI"))
        assertEquals(WinterClimateTier.SEVERE, WinterMpgDegradationCalculator.climateTierForState(null))
        assertEquals(WinterClimateTier.SEVERE, WinterMpgDegradationCalculator.climateTierForState("  "))
        assertEquals(WinterClimateTier.SEVERE, WinterMpgDegradationCalculator.climateTierForState("ZZ"))

        assertEquals(1.00, WinterMpgDegradationCalculator.seasonalFactor(Month.JANUARY), 0.0001)
        assertEquals(0.90, WinterMpgDegradationCalculator.seasonalFactor(Month.FEBRUARY), 0.0001)
        assertEquals(0.40, WinterMpgDegradationCalculator.seasonalFactor(Month.MARCH), 0.0001)
        listOf(
            Month.APRIL,
            Month.MAY,
            Month.JUNE,
            Month.JULY,
            Month.AUGUST,
            Month.SEPTEMBER,
            Month.OCTOBER
        ).forEach { month ->
            assertEquals("Expected 0.00 seasonal factor in $month", 0.00, WinterMpgDegradationCalculator.seasonalFactor(month), 0.0001)
        }
        assertEquals(0.40, WinterMpgDegradationCalculator.seasonalFactor(Month.NOVEMBER), 0.0001)
        assertEquals(0.85, WinterMpgDegradationCalculator.seasonalFactor(Month.DECEMBER), 0.0001)

        // Equal miles in Jan (31.2 MPG) and Jul (39.0 MPG): harmonic mean = 2 / (1/31.2 + 1/39.0) = 34.66667...
        val avgMpgSingleDayEach = (2.0 / ((1.0 / 31.2) + (1.0 / 39.0)))
        assertEquals(34.66667, avgMpgSingleDayEach, 0.001)

        // Jan 31 (31.2 MPG) + Feb 1 (39 * (1 - 0.20 * 0.90) = 31.98 MPG)
        val janFebTransitionMpg = WinterMpgDegradationCalculator.effectiveMpgForDateRange(
            ratedMpg = 39f,
            startDate = LocalDate.of(2026, 1, 31),
            endDate = LocalDate.of(2026, 2, 1),
            config = WinterDegradationConfig(
                powertrain = ComparisonPowertrain.HYBRID,
                stateCode = "MI"
            )
        )
        assertEquals(2.0 / ((1.0 / 31.2) + (1.0 / 31.98)), janFebTransitionMpg, 0.001)

        val rangeMpg = WinterMpgDegradationCalculator.effectiveMpgForDateRange(
            ratedMpg = 39f,
            startDate = LocalDate.of(2026, 1, 1),
            endDate = LocalDate.of(2026, 1, 31),
            config = WinterDegradationConfig(
                powertrain = ComparisonPowertrain.HYBRID,
                stateCode = "MI"
            )
        )
        assertEquals(31.2, rangeMpg, 0.001)

        assertNull(WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(Float.NaN))
        assertNull(WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(Float.POSITIVE_INFINITY))
        assertEquals(0f, WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(-5f)!!, 0.001f)
        assertEquals(60f, WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(85f)!!, 0.001f)
        assertEquals(25f, WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(25f)!!, 0.001f)
    }

    @Test
    fun calculationEngine_appliesStateWeightedSeasonalLossToHybridAndGasAndDisablesCleanlyInSummerAndToggleOff() {
        val evHybrid = Car(
            id = "ev_hybrid",
            year = 2024,
            make = "Chevrolet",
            model = "Blazer EV",
            isEv = true,
            comparisonVehicleName = "Ford Escape HEV FWD",
            comparisonVehicleMpg = 39.0f,
            comparisonVehicleYear = 2025,
            comparisonVehicleSource = "EPA_CATALOG",
            comparisonVehiclePowertrain = "HYBRID"
        )
        val evGas = Car(
            id = "ev_gas",
            year = 2024,
            make = "Tesla",
            model = "Model 3",
            isEv = true,
            comparisonVehicleName = "BMW 330i",
            comparisonVehicleMpg = 30.0f,
            comparisonVehicleYear = 2024,
            comparisonVehicleSource = "EPA_CATALOG",
            comparisonVehiclePowertrain = "GAS"
        )

        val janLogs = listOf(
            OdometerLogEntity("h1", "ev_hybrid", 1000, tsAtHour("2026-01-12", 12), "TELEMETRY"),
            OdometerLogEntity("h2", "ev_hybrid", 1100, tsAtHour("2026-01-15", 12), "TELEMETRY"),
            OdometerLogEntity("g1", "ev_gas", 2000, tsAtHour("2026-01-12", 12), "TELEMETRY"),
            OdometerLogEntity("g2", "ev_gas", 2100, tsAtHour("2026-01-15", 12), "TELEMETRY")
        )

        val janMiState = InsightsCalculationEngine.computeUiState(
            cars = listOf(evHybrid, evGas),
            allLogs = janLogs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-01-16", 12),
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true
        )

        assertTrue(janMiState.winterMpgAdjustmentEnabled)
        assertTrue(janMiState.gasComparison.winterAdjustmentEnabled)
        assertTrue(janMiState.gasComparison.isWinterAdjustmentActive)
        assertEquals("MI · Cold winter", janMiState.gasComparison.winterClimateLabel)
        assertEquals(16.0f, janMiState.gasComparison.averageWinterLossPct, 0.1f)

        val hybridItem = janMiState.gasComparison.vehicleItems.first { it.carId == "ev_hybrid" }
        assertEquals(ComparisonPowertrain.HYBRID, hybridItem.comparisonPowertrain)
        assertEquals(39.0f, hybridItem.ratedBaselineMpg, 0.001f)
        assertEquals(31.2f, hybridItem.effectiveBaselineMpg, 0.01f)
        assertEquals(20.0f, hybridItem.winterMpgLossPct, 0.1f)
        assertTrue(hybridItem.isWinterAdjusted)
        assertEquals(100.0 / 31.2, hybridItem.gasGallons, 0.01)
        assertEquals((100.0 / 31.2) * 4.00, hybridItem.gasEquivalentCost, 0.02)

        val gasItem = janMiState.gasComparison.vehicleItems.first { it.carId == "ev_gas" }
        assertEquals(ComparisonPowertrain.GAS, gasItem.comparisonPowertrain)
        assertEquals(30.0f, gasItem.ratedBaselineMpg, 0.001f)
        assertEquals(26.4f, gasItem.effectiveBaselineMpg, 0.01f)
        assertEquals(12.0f, gasItem.winterMpgLossPct, 0.1f)
        assertTrue(gasItem.isWinterAdjusted)
        assertEquals(100.0 / 26.4, gasItem.gasGallons, 0.01)

        // Toggle off restores rated MPG and exact unadjusted values
        val janDisabledState = InsightsCalculationEngine.computeUiState(
            cars = listOf(evHybrid, evGas),
            allLogs = janLogs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-01-16", 12),
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = false
        )
        assertFalse(janDisabledState.gasComparison.winterAdjustmentEnabled)
        assertFalse(janDisabledState.gasComparison.isWinterAdjustmentActive)
        val disabledHybrid = janDisabledState.gasComparison.vehicleItems.first { it.carId == "ev_hybrid" }
        assertEquals(39.0f, disabledHybrid.effectiveBaselineMpg, 0.001f)
        assertEquals(0.0f, disabledHybrid.winterMpgLossPct, 0.001f)
        assertFalse(disabledHybrid.isWinterAdjusted)

        // July week in Michigan applies 0% winter loss
        val julLogs = listOf(
            OdometerLogEntity("j1", "ev_hybrid", 1000, tsAtHour("2026-07-13", 12), "TELEMETRY"),
            OdometerLogEntity("j2", "ev_hybrid", 1100, tsAtHour("2026-07-16", 12), "TELEMETRY")
        )
        val julMiState = InsightsCalculationEngine.computeUiState(
            cars = listOf(evHybrid),
            allLogs = julLogs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-07-17", 12),
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true
        )
        assertFalse(julMiState.gasComparison.isWinterAdjustmentActive)
        assertEquals(39.0f, julMiState.gasComparison.vehicleItems.single().effectiveBaselineMpg, 0.001f)
        assertEquals(0.0f, julMiState.gasComparison.vehicleItems.single().winterMpgLossPct, 0.001f)

        // Zero-mile July YTD clamps endDate to today (Jan 1..Jul 17) rather than averaging Nov-Dec
        val prevYearLogs = listOf(
            OdometerLogEntity("p1", "ev_hybrid", 1000, tsAtHour("2025-05-01", 12), "TELEMETRY"),
            OdometerLogEntity("p2", "ev_hybrid", 1100, tsAtHour("2025-05-02", 12), "TELEMETRY")
        )
        val zeroMileJulYtd = InsightsCalculationEngine.computeUiState(
            cars = listOf(evHybrid),
            allLogs = prevYearLogs,
            granularity = InsightsTimeGranularity.YTD,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            periodOffset = 0,
            nowMs = tsAtHour("2026-07-17", 12),
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true
        )
        val expectedJanToJulMpg = WinterMpgDegradationCalculator.effectiveMpgForDateRange(
            ratedMpg = 39.0f,
            startDate = LocalDate.of(2026, 1, 1),
            endDate = LocalDate.of(2026, 7, 17),
            config = WinterDegradationConfig(
                powertrain = ComparisonPowertrain.HYBRID,
                stateCode = "MI"
            )
        ).toFloat()
        assertEquals(
            expectedJanToJulMpg,
            zeroMileJulYtd.gasComparison.vehicleItems.single().effectiveBaselineMpg,
            0.01f
        )

        val zeroMileJulMonth = InsightsCalculationEngine.computeUiState(
            cars = listOf(evHybrid),
            allLogs = prevYearLogs,
            granularity = InsightsTimeGranularity.MONTHLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            periodOffset = 0,
            nowMs = tsAtHour("2026-07-17", 12),
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true
        )
        assertEquals(39.0f, zeroMileJulMonth.gasComparison.vehicleItems.single().effectiveBaselineMpg, 0.001f)
        assertFalse(zeroMileJulMonth.gasComparison.isWinterAdjustmentActive)
    }

    @Test
    fun perCarCustomLossAndTropicalOverrideAndZeroOverrideIsolationWorkCorrectly() {
        val flLogs = listOf(
            OdometerLogEntity("f1", "ev_auto", 1000, tsAtHour("2026-01-12", 12), "TELEMETRY"),
            OdometerLogEntity("f2", "ev_auto", 1100, tsAtHour("2026-01-15", 12), "TELEMETRY"),
            OdometerLogEntity("f3", "ev_custom", 2000, tsAtHour("2026-01-12", 12), "TELEMETRY"),
            OdometerLogEntity("f4", "ev_custom", 2100, tsAtHour("2026-01-15", 12), "TELEMETRY")
        )
        val evAuto = Car(
            id = "ev_auto",
            year = 2024,
            make = "Chevrolet",
            model = "Blazer EV",
            isEv = true,
            comparisonVehicleName = "Ford Escape HEV",
            comparisonVehicleMpg = 39.0f,
            comparisonVehiclePowertrain = "HYBRID",
            comparisonVehicleWinterLossPct = null
        )
        val evCustom20 = evAuto.copy(
            id = "ev_custom",
            model = "Equinox EV",
            comparisonVehicleWinterLossPct = 20.0f
        )

        val flState = InsightsCalculationEngine.computeUiState(
            cars = listOf(evAuto, evCustom20),
            allLogs = flLogs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 3.50f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-01-16", 12),
            gasPriceStateCode = "FL",
            winterMpgAdjustmentEnabled = true
        )

        val flAutoItem = flState.gasComparison.vehicleItems.first { it.carId == "ev_auto" }
        assertEquals(39.0f, flAutoItem.effectiveBaselineMpg, 0.001f)
        assertEquals(0.0f, flAutoItem.winterMpgLossPct, 0.001f)
        assertFalse(flAutoItem.isWinterAdjusted)

        val flCustomItem = flState.gasComparison.vehicleItems.first { it.carId == "ev_custom" }
        assertEquals(31.2f, flCustomItem.effectiveBaselineMpg, 0.01f)
        assertEquals(20.0f, flCustomItem.winterMpgLossPct, 0.05f)
        assertTrue(flCustomItem.isWinterAdjusted)
        assertTrue(flState.gasComparison.isWinterAdjustmentActive)

        // In Michigan, 0% custom override isolates that vehicle from MI cold-weather loss
        val evZeroOverride = evCustom20.copy(comparisonVehicleWinterLossPct = 0.0f)
        val miState = InsightsCalculationEngine.computeUiState(
            cars = listOf(evAuto, evZeroOverride),
            allLogs = flLogs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 3.50f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-01-16", 12),
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true
        )
        val miAutoItem = miState.gasComparison.vehicleItems.first { it.carId == "ev_auto" }
        val miZeroItem = miState.gasComparison.vehicleItems.first { it.carId == "ev_custom" }
        assertEquals(31.2f, miAutoItem.effectiveBaselineMpg, 0.01f)
        assertEquals(20.0f, miAutoItem.winterMpgLossPct, 0.1f)
        assertEquals(39.0f, miZeroItem.effectiveBaselineMpg, 0.001f)
        assertEquals(0.0f, miZeroItem.winterMpgLossPct, 0.001f)
        assertFalse(miZeroItem.isWinterAdjusted)
    }

    @Test
    fun ytdAcrossJanuaryAndJulyWithDailyGasSnapshots_computesHarmonicMpgExactDailyGasCostAndBentoParity() {
        val evHybrid = Car(
            id = "ev1",
            year = 2024,
            make = "Chevrolet",
            model = "Blazer EV",
            isEv = true,
            comparisonVehicleName = "Ford Escape HEV FWD",
            comparisonVehicleMpg = 39.0f,
            comparisonVehicleYear = 2025,
            comparisonVehicleSource = "EPA_CATALOG",
            comparisonVehiclePowertrain = "HYBRID"
        )

        // Two isolated same-day segments: 100 mi on Jan 15 (31.2 MPG @ $3.00) and 100 mi on Jul 15 (39.0 MPG @ $4.00)
        val ytdLogs = listOf(
            OdometerLogEntity("a1", "ev1", 1000, tsAtHour("2026-01-15", 8), "TELEMETRY"),
            OdometerLogEntity("a2", "ev1", 1100, tsAtHour("2026-01-15", 18), "TELEMETRY"),
            OdometerLogEntity("b1", "ev1", 1100, tsAtHour("2026-07-15", 8), "TELEMETRY"),
            OdometerLogEntity("b2", "ev1", 1200, tsAtHour("2026-07-15", 18), "TELEMETRY")
        )
        val snapshots = listOf(
            GasPriceSnapshotEntity(
                dateIso = "2026-01-15",
                epochDay = LocalDate.of(2026, 1, 15).toEpochDay(),
                stateCode = "MI",
                pricePerGallon = 3.00,
                fetchedAtMs = 1_000L
            ),
            GasPriceSnapshotEntity(
                dateIso = "2026-07-15",
                epochDay = LocalDate.of(2026, 7, 15).toEpochDay(),
                stateCode = "MI",
                pricePerGallon = 4.00,
                fetchedAtMs = 2_000L
            )
        )

        val ytdState = InsightsCalculationEngine.computeUiState(
            cars = listOf(evHybrid),
            allLogs = ytdLogs,
            granularity = InsightsTimeGranularity.YTD,
            selectedCarId = null,
            gasPrice = 3.65f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-07-20", 12),
            gasPriceSnapshots = snapshots,
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true
        )

        val expectedGallons = (100.0 / 31.2) + (100.0 / 39.0)
        val expectedHarmonicMpg = (200.0 / expectedGallons).toFloat()
        val expectedGasCost = ((100.0 / 31.2) * 3.00) + ((100.0 / 39.0) * 4.00)
        val expectedBlendedLossPct = ((39.0f - expectedHarmonicMpg) / 39.0f) * 100f

        val item = ytdState.gasComparison.vehicleItems.single()
        assertEquals(200, item.miles)
        assertEquals(expectedGallons, item.gasGallons, 0.001)
        assertEquals(expectedHarmonicMpg, item.effectiveBaselineMpg, 0.01f)
        assertEquals(expectedGasCost, item.gasEquivalentCost, 0.015)
        assertEquals(expectedBlendedLossPct, item.winterMpgLossPct, 0.1f)
        assertTrue(item.isWinterAdjusted)

        // Verify VehicleInsightsBentoCalculator matches InsightsCalculationEngine for MI January weekly window
        val janWeekLogs = listOf(
            OdometerLogEntity("w1", "ev1", 5000, startMs("2026-01-12"), "TELEMETRY"),
            OdometerLogEntity("w2", "ev1", 5140, tsAtHour("2026-01-15", 16), "TELEMETRY")
        )
        val sessions = listOf(
            ChargingSessionEntity(
                id = "c1",
                carId = "ev1",
                startDateMs = tsAtHour("2026-01-14", 22),
                endDateMs = tsAtHour("2026-01-15", 6),
                kwh = 40.0,
                venue = "HOME",
                directCost = null,
                chargerName = "Wall Connector",
                isSummary = false,
                fingerprint = "fp-jan-1"
            )
        )
        val nowJanMs = tsAtHour("2026-01-16", 12)
        val engineWeekly = InsightsCalculationEngine.computeUiState(
            cars = listOf(evHybrid),
            allLogs = janWeekLogs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = evHybrid.id,
            gasPrice = 3.60f,
            baselineMpg = 28.0f,
            nowMs = nowJanMs,
            chargingSessions = sessions,
            defaultElectricityRate = 0.16f,
            gasPriceSnapshots = snapshots,
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true
        )
        val bentoState = VehicleInsightsBentoCalculator.compute(
            targetCar = evHybrid,
            allCars = listOf(evHybrid),
            allLogs = janWeekLogs,
            records = emptyList(),
            costHistory = VehicleCostHistory(0.0, null, emptyList(), 0.0),
            utilityBills = emptyList(),
            chargingSessions = sessions,
            gasPrice = 3.60f,
            baselineMpg = 28.0f,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false,
            nowMs = nowJanMs,
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true
        )

        assertEquals(31.2f, bentoState.weekly.baselineMpg, 0.01f)
        assertEquals(39.0f, bentoState.weekly.ratedBaselineMpg, 0.001f)
        assertEquals(20.0f, bentoState.weekly.winterMpgLossPct, 0.1f)
        assertTrue(bentoState.weekly.winterAdjustmentEnabled)
        assertEquals(ComparisonPowertrain.HYBRID, bentoState.weekly.comparisonPowertrain)
        assertEquals(engineWeekly.gasComparison.totalCost, bentoState.weekly.gasEquivalentCost, 0.001)
        assertEquals(engineWeekly.gasComparison.netFuelSavings!!, bentoState.weekly.netFuelSavings!!, 0.001)
    }

    @Test
    fun parseCustomWinterLossInput_handlesEmptyValidAndOutOfRangeValues() {
        assertEquals(CustomWinterLossParseResult.Empty, WinterMpgDegradationCalculator.parseCustomWinterLossInput(""))
        assertEquals(CustomWinterLossParseResult.Empty, WinterMpgDegradationCalculator.parseCustomWinterLossInput("   "))

        assertEquals(CustomWinterLossParseResult.Valid(0f), WinterMpgDegradationCalculator.parseCustomWinterLossInput("0"))
        assertEquals(CustomWinterLossParseResult.Valid(25.5f), WinterMpgDegradationCalculator.parseCustomWinterLossInput(" 25.5 "))
        assertEquals(CustomWinterLossParseResult.Valid(60f), WinterMpgDegradationCalculator.parseCustomWinterLossInput("60"))

        listOf("abc", "-1", "60.1", "NaN", "Infinity").forEach { raw ->
            val parsed = WinterMpgDegradationCalculator.parseCustomWinterLossInput(raw)
            assertTrue("Expected Invalid for '$raw' but got $parsed", parsed is CustomWinterLossParseResult.Invalid)
            assertTrue((parsed as CustomWinterLossParseResult.Invalid).message.isNotBlank())
        }
    }

    @Test
    fun fleetSummary_ignoresZeroMileAutoHybridWhenActiveCarsUseZeroPercentOverride() {
        val carA = Car(
            id = "car_a",
            year = 2024,
            make = "Tesla",
            model = "Model 3",
            trim = "RWD",
            odometer = 1100,
            isArchived = false,
            comparisonVehicleName = "2025 Ford Escape HEV FWD",
            comparisonVehicleMpg = 39.0f,
            comparisonVehiclePowertrain = "HYBRID",
            comparisonVehicleWinterLossPct = 0f
        )
        val carB = Car(
            id = "car_b",
            year = 2024,
            make = "Tesla",
            model = "Model Y",
            trim = "AWD",
            odometer = 500,
            isArchived = false,
            comparisonVehicleName = "2025 Toyota RAV4 Hybrid",
            comparisonVehicleMpg = 39.0f,
            comparisonVehiclePowertrain = "HYBRID",
            comparisonVehicleWinterLossPct = null
        )
        val logs = listOf(
            OdometerLogEntity("z1", "car_a", 1000, tsAtHour("2026-01-12", 9), "TELEMETRY"),
            OdometerLogEntity("z2", "car_a", 1100, tsAtHour("2026-01-15", 17), "TELEMETRY")
        )
        val result = InsightsCalculationEngine.computeUiState(
            cars = listOf(carA, carB),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 3.50f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-01-16", 12),
            gasPriceStateCode = "MI",
            winterMpgAdjustmentEnabled = true
        )
        assertFalse(result.gasComparison.isWinterAdjustmentActive)
        assertEquals(0f, result.gasComparison.averageWinterLossPct, 0.001f)
        assertEquals(WinterClimateTier.SEVERE, result.gasComparison.winterClimateTier)
    }

    @Test
    fun formatSettingsSubtitle_coversAllClimateTiersNullFallbackAndDisabled() {
        assertEquals(
            "On (Nov–Mar) · MI · Cold winter · Hybrid -20% / Gas -12% peak",
            WinterMpgDegradationCalculator.formatSettingsSubtitle(enabled = true, stateCode = "MI")
        )
        assertEquals(
            "On (Nov–Mar) · VA · Moderate winter · Hybrid -13% / Gas -7.8% peak",
            WinterMpgDegradationCalculator.formatSettingsSubtitle(enabled = true, stateCode = "VA")
        )
        assertEquals(
            "On (Nov–Mar) · CA · Mild winter · Hybrid -6% / Gas -3.6% peak",
            WinterMpgDegradationCalculator.formatSettingsSubtitle(enabled = true, stateCode = "CA")
        )
        assertEquals(
            "On (Nov–Mar) · FL · No winter · 0% auto (custom per car)",
            WinterMpgDegradationCalculator.formatSettingsSubtitle(enabled = true, stateCode = "FL")
        )
        assertEquals(
            "On (Nov–Mar) · Standard winter · Hybrid -20% / Gas -12% peak",
            WinterMpgDegradationCalculator.formatSettingsSubtitle(enabled = true, stateCode = null)
        )
        assertEquals(
            "Off · Comparison cars use flat EPA rated MPG year-round",
            WinterMpgDegradationCalculator.formatSettingsSubtitle(enabled = false, stateCode = "MI")
        )
    }
}
