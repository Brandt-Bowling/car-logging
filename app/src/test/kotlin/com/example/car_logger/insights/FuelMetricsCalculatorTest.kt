package com.example.car_logger.insights

import com.example.car_logger.data.insights.FuelFillUpCalculator
import com.example.car_logger.data.insights.FuelMetricsCalculator
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.services.ElectricityImportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FuelMetricsCalculatorTest {

    private val zoneId = ZoneId.systemDefault()

    private fun dayMs(dateIso: String): Long =
        LocalDate.parse(dateIso).atStartOfDay(zoneId).toInstant().toEpochMilli()

    private fun fill(
        id: String,
        carId: String = "gas-1",
        date: String,
        gallons: Double,
        totalCost: Double,
        odometer: Int?,
        isFullTank: Boolean = true
    ): FuelFillUp = FuelFillUp(
        id = id,
        carId = carId,
        date = date,
        timestampMs = dayMs(date),
        gallons = gallons,
        totalCost = totalCost,
        pricePerGallon = if (gallons > 0.0) totalCost / gallons else 0.0,
        odometer = odometer,
        isFullTank = isFullTank
    )

    @Test
    fun consecutiveFullTanksComputeExactTankToTankMpg() {
        val fillUps = listOf(
            fill("f1", date = "2026-10-01", gallons = 11.0, totalCost = 38.50, odometer = 10_000, isFullTank = true),
            fill("f2", date = "2026-10-10", gallons = 10.0, totalCost = 35.00, odometer = 10_300, isFullTank = true),
            fill("f3", date = "2026-10-20", gallons = 10.0, totalCost = 36.00, odometer = 10_640, isFullTank = true)
        )

        val result = FuelMetricsCalculator.calculateTankToTankMpg(fillUps)
        assertEquals(640, result.totalMiles)
        assertEquals(20.0, result.totalGallons, 1e-6)
        assertNotNull(result.mpg)
        assertEquals(32.0, result.mpg!!, 1e-6)
    }

    @Test
    fun partialFillUpsAccumulateGallonsUntilNextFullTank() {
        val fillUps = listOf(
            fill("f1", date = "2026-10-01", gallons = 12.0, totalCost = 40.00, odometer = 20_000, isFullTank = true),
            fill("f2", date = "2026-10-05", gallons = 4.0, totalCost = 14.00, odometer = 20_120, isFullTank = false),
            fill("f3", date = "2026-10-09", gallons = 3.0, totalCost = 10.50, odometer = 20_240, isFullTank = false),
            fill("f4", date = "2026-10-15", gallons = 5.0, totalCost = 17.50, odometer = 20_360, isFullTank = true)
        )

        val result = FuelMetricsCalculator.calculateTankToTankMpg(fillUps)
        // 20,360 - 20,000 = 360 miles over 4.0 + 3.0 + 5.0 = 12.0 gallons = 30.0 MPG
        assertEquals(360, result.totalMiles)
        assertEquals(12.0, result.totalGallons, 1e-6)
        assertEquals(30.0, result.mpg!!, 1e-6)
    }

    @Test
    fun edgeCasesSingleFillPartialOnlyAndNonIncreasingOdometerAvoidBadMpgWhileCountingSpend() {
        val gasCar = Car(id = "gas-1", make = "Honda", model = "Civic", year = 2022, isEv = false)

        // 1. Single full-tank fill-up -> null MPG, exact spend
        val single = FuelMetricsCalculator.computeFuelInsights(
            cars = listOf(gasCar),
            selectedCarId = null,
            fillUps = listOf(
                fill("f1", date = "2026-11-10", gallons = 10.0, totalCost = 34.00, odometer = 15_000, isFullTank = true)
            ),
            windowStartMs = dayMs("2026-11-01"),
            windowEndMs = dayMs("2026-11-30") + 86_399_999L
        )
        assertTrue(single.hasGasVehicles)
        assertTrue(single.hasAnyData)
        assertNull(single.realWorldMpg)
        assertEquals(34.0, single.periodTotalCost, 1e-6)
        assertEquals(10.0, single.periodTotalGallons, 1e-6)

        // 2. Partial fills only (no full anchor) -> null MPG, spend counted
        val partialOnly = FuelMetricsCalculator.computeFuelInsights(
            cars = listOf(gasCar),
            selectedCarId = null,
            fillUps = listOf(
                fill("p1", date = "2026-11-05", gallons = 4.0, totalCost = 14.00, odometer = 15_100, isFullTank = false),
                fill("p2", date = "2026-11-12", gallons = 5.0, totalCost = 18.00, odometer = 15_250, isFullTank = false)
            ),
            windowStartMs = dayMs("2026-11-01"),
            windowEndMs = dayMs("2026-11-30") + 86_399_999L
        )
        assertNull(partialOnly.realWorldMpg)
        assertEquals(32.0, partialOnly.periodTotalCost, 1e-6)
        assertEquals(9.0, partialOnly.periodTotalGallons, 1e-6)

        // 3. Non-increasing odometer anomaly ignored safely, subsequent valid segment still works
        val nonIncreasing = FuelMetricsCalculator.calculateTankToTankMpg(
            listOf(
                fill("a1", date = "2026-11-01", gallons = 10.0, totalCost = 30.0, odometer = 30_000, isFullTank = true),
                fill("a2", date = "2026-11-05", gallons = 8.0, totalCost = 24.0, odometer = 29_950, isFullTank = true), // bad lower odometer
                fill("a3", date = "2026-11-10", gallons = 10.0, totalCost = 30.0, odometer = 30_300, isFullTank = true)
            )
        )
        // Anchor remains 30,000 (or safely skips bad segment without negative miles); a3 gives 300 / 10 = 30.0 MPG
        assertEquals(300, nonIncreasing.totalMiles)
        assertEquals(30.0, nonIncreasing.mpg!!, 1e-6)
    }

    @Test
    fun mixedGarageFuelFillUpsDoNotAlterEvGasEquivalentCostOrNetFuelSavings() {
        val evCar = Car(
            id = "ev-1",
            make = "Tesla",
            model = "Model 3",
            year = 2024,
            odometer = 12_500,
            isEv = true,
            comparisonVehicleName = "Toyota Camry",
            comparisonVehicleMpg = 32.0f
        )
        val gasCar = Car(
            id = "gas-1",
            make = "Honda",
            model = "Civic",
            year = 2021,
            odometer = 45_500,
            isEv = false
        )
        val nowMs = dayMs("2026-11-18") + 12 * 3_600_000L
        val logs = listOf(
            OdometerLogEntity("l1", "ev-1", 12_000, dayMs("2026-11-16"), "TESLA_FLEET"),
            OdometerLogEntity("l2", "ev-1", 12_320, dayMs("2026-11-18"), "TESLA_FLEET"),
            OdometerLogEntity("l3", "gas-1", 45_000, dayMs("2026-11-16"), "MANUAL"),
            OdometerLogEntity("l4", "gas-1", 45_300, dayMs("2026-11-18"), "FUEL")
        )
        val sessions = listOf(
            ChargingSessionEntity(
                id = "c1",
                carId = "ev-1",
                startDateMs = dayMs("2026-11-16"),
                endDateMs = dayMs("2026-11-16"),
                kwh = 40.0,
                venue = ElectricityImportParser.VENUE_HOME,
                fingerprint = "fp-1"
            )
        )

        val baselineState = InsightsCalculationEngine.computeUiState(
            cars = listOf(evCar, gasCar),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 3.50f,
            baselineMpg = 28.0f,
            periodOffset = 0,
            nowMs = nowMs,
            chargingSessions = sessions,
            defaultElectricityRate = 0.15f,
            useCustomElectricityRate = true,
            fuelFillUps = emptyList()
        )

        val withFuelState = InsightsCalculationEngine.computeUiState(
            cars = listOf(evCar, gasCar),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 3.50f,
            baselineMpg = 28.0f,
            periodOffset = 0,
            nowMs = nowMs,
            chargingSessions = sessions,
            defaultElectricityRate = 0.15f,
            useCustomElectricityRate = true,
            fuelFillUps = listOf(
                FuelFillUpEntity(
                    id = "f1",
                    carId = "gas-1",
                    date = "2026-11-16",
                    timestampMs = dayMs("2026-11-16"),
                    gallons = 10.0,
                    totalCost = 59.90,
                    pricePerGallon = 5.99,
                    odometer = 45_000,
                    isFullTank = true
                ),
                FuelFillUpEntity(
                    id = "f2",
                    carId = "gas-1",
                    date = "2026-11-18",
                    timestampMs = dayMs("2026-11-18"),
                    gallons = 10.0,
                    totalCost = 59.90,
                    pricePerGallon = 5.99,
                    odometer = 45_300,
                    isFullTank = true
                )
            )
        )

        // EV baseline & savings strictly unchanged (ADR-0004)
        assertEquals(baselineState.gasPrice, withFuelState.gasPrice, 1e-6f)
        assertEquals(baselineState.baselineMpg, withFuelState.baselineMpg, 1e-6f)
        assertEquals(baselineState.effectiveGasPrice, withFuelState.effectiveGasPrice, 1e-6)
        assertEquals(baselineState.gasComparison.totalCost, withFuelState.gasComparison.totalCost, 1e-6)
        assertEquals(baselineState.gasComparison.netFuelSavings!!, withFuelState.gasComparison.netFuelSavings!!, 1e-6)
        assertEquals(baselineState.gasComparison.vehicleItems, withFuelState.gasComparison.vehicleItems)

        // Gas FuelInsights populated accurately
        assertTrue(withFuelState.fuelInsights.hasGasVehicles)
        assertTrue(withFuelState.fuelInsights.hasAnyData)
        assertEquals(119.80, withFuelState.fuelInsights.periodTotalCost, 1e-6)
        assertEquals(20.0, withFuelState.fuelInsights.periodTotalGallons, 1e-6)
        assertEquals(30.0, withFuelState.fuelInsights.realWorldMpg!!, 1e-6)
        assertFalse(withFuelState.fuelInsights.vehicleMetrics.any { it.carId == "ev-1" })
    }

    @Test
    fun fuelFillUpEntryCalculatorSynchronizesFieldsAndParsesDates() {
        val (ppgAfterGallons, totalAfterGallons) = FuelFillUpCalculator.recalculateFromGallons(
            gallonsText = "10.0",
            pricePerGallonText = "3.500",
            totalCostText = ""
        )
        assertEquals("3.500", ppgAfterGallons)
        assertEquals("35.00", totalAfterGallons)

        val (gallonsAfterPpg, totalAfterPpg) = FuelFillUpCalculator.recalculateFromPricePerGallon(
            gallonsText = "",
            pricePerGallonText = "4.000",
            totalCostText = "48.00"
        )
        assertEquals("12.000", gallonsAfterPpg)
        assertEquals("48.00", totalAfterPpg)

        val (gallonsAfterTotal, ppgAfterTotal) = FuelFillUpCalculator.recalculateFromTotalCost(
            gallonsText = "10.0",
            pricePerGallonText = "1.000",
            totalCostText = "34.50"
        )
        assertEquals("10.0", gallonsAfterTotal)
        assertEquals("3.450", ppgAfterTotal)

        assertEquals(dayMs("2026-11-20"), FuelFillUpCalculator.parseIsoDateToEpochMs("2026-11-20", zoneId))
        assertEquals(42L, FuelFillUpCalculator.parseIsoDateToEpochMs("not-a-date", zoneId, fallbackMs = 42L))
    }
}
