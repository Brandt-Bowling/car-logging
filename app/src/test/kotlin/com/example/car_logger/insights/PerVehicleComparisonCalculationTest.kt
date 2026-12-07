package com.example.car_logger.insights

import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.insights.InsightsTestFixtures.tsAtHour
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerVehicleComparisonCalculationTest {

    @Test
    fun allVehicles_usesPerVehicleAssignedMpgAndFallbackMpg_andPopulatesVehicleItems() {
        val ev1 = Car(
            id = "ev1",
            year = 2024,
            make = "Rivian",
            model = "R1S",
            isEv = true,
            comparisonVehicleName = "Toyota RAV4",
            comparisonVehicleMpg = 22.0f,
            comparisonVehicleYear = 2022,
            comparisonVehicleSource = "CUSTOM"
        )
        val ev2 = Car(
            id = "ev2",
            year = 2024,
            make = "Tesla",
            model = "Model 3",
            isEv = true
        )

        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10220, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l3", "ev2", 5000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l4", "ev2", 5280, tsAtHour("2026-11-14", 16), "TELEMETRY")
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1, ev2),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-11-14", 12)
        )

        // ev1: 220 mi / 22 MPG = 10.0 gal -> $40.00
        // ev2: 280 mi / 28 MPG (fallback) = 10.0 gal -> $40.00
        // total: 20.0 gal -> $80.00, CO2 = round(20 * 19.64) = 393 lbs
        assertEquals(20.0, state.gasComparison.totalGallons, 0.001)
        assertEquals(80.0, state.gasComparison.totalCost, 0.001)
        assertEquals(393, state.gasComparison.co2Lbs)
        assertEquals(40.0, state.gasComparison.car1Cost, 0.001)
        assertEquals(10.0, state.gasComparison.car1Gallons, 0.001)
        assertEquals(40.0, state.gasComparison.car2Cost, 0.001)
        assertEquals(10.0, state.gasComparison.car2Gallons, 0.001)

        val items = state.gasComparison.vehicleItems
        assertEquals(2, items.size)

        val item1 = items[0]
        assertEquals("ev1", item1.carId)
        assertEquals("R1S", item1.carName)
        assertTrue(item1.isEv)
        assertEquals(220, item1.miles)
        assertTrue(item1.hasAssignedComparisonVehicle)
        assertEquals("2022 Toyota RAV4", item1.comparisonVehicleLabel)
        assertEquals(22.0f, item1.effectiveBaselineMpg, 0.001f)
        assertEquals(10.0, item1.gasGallons, 0.001)
        assertEquals(40.0, item1.gasEquivalentCost, 0.001)
        assertFalse(item1.hasChargingData)
        assertNull(item1.chargingCost)

        val item2 = items[1]
        assertEquals("ev2", item2.carId)
        assertEquals("Model 3", item2.carName)
        assertTrue(item2.isEv)
        assertEquals(280, item2.miles)
        assertFalse(item2.hasAssignedComparisonVehicle)
        assertEquals(28.0f, item2.effectiveBaselineMpg, 0.001f)
        assertEquals(10.0, item2.gasGallons, 0.001)
        assertEquals(40.0, item2.gasEquivalentCost, 0.001)
        assertFalse(item2.hasChargingData)
        assertNull(item2.chargingCost)
    }

    @Test
    fun threeVehicles_twoEvsAndOneIce_computesPerVehicleGasAndChargingAndEvOnlySavings() {
        val ev1 = Car(
            id = "ev1",
            year = 2024,
            make = "Tesla",
            model = "Model 3",
            isEv = true,
            comparisonVehicleName = "BMW 330i",
            comparisonVehicleMpg = 25.0f,
            comparisonVehicleYear = 2021,
            comparisonVehicleSource = "CUSTOM"
        )
        val ev2 = Car(
            id = "ev2",
            year = 2024,
            make = "Chevrolet",
            model = "Bolt EUV",
            isEv = true
        )
        val ice3 = Car(
            id = "ice3",
            year = 2020,
            make = "Honda",
            model = "Civic",
            isEv = false,
            comparisonVehicleName = "Honda Civic",
            comparisonVehicleMpg = 32.0f,
            comparisonVehicleYear = 2020,
            comparisonVehicleSource = "CUSTOM"
        )

        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10250, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l3", "ev2", 5000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l4", "ev2", 5150, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l5", "ice3", 30000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l6", "ice3", 30320, tsAtHour("2026-11-14", 16), "TELEMETRY")
        )
        val sessions = listOf(
            ChargingSessionEntity(
                id = "s_home_ev1",
                carId = "ev1",
                startDateMs = tsAtHour("2026-11-10", 12),
                endDateMs = tsAtHour("2026-11-10", 14),
                kwh = 50.0,
                venue = "HOME",
                fingerprint = "fp_s_home_ev1"
            ),
            ChargingSessionEntity(
                id = "s_work_ev2",
                carId = "ev2",
                startDateMs = tsAtHour("2026-11-11", 12),
                endDateMs = tsAtHour("2026-11-11", 15),
                kwh = 40.0,
                venue = "WORK",
                fingerprint = "fp_s_work_ev2"
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1, ev2, ice3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 30.0f,
            nowMs = tsAtHour("2026-11-14", 12),
            chargingSessions = sessions,
            defaultElectricityRate = 0.20f
        )

        // All 3 vehicles represented:
        // ev1: 250 / 25 = 10 gal ($40.00), charging $10.00 (50 kWh)
        // ev2: 150 / 30 = 5 gal ($20.00), free work charging $0.00 (40 kWh, hasChargingData = true)
        // ice3: 320 / 32 = 10 gal ($40.00), no charging (null, hasChargingData = false)
        assertEquals(25.0, state.gasComparison.totalGallons, 0.001)
        assertEquals(100.0, state.gasComparison.totalCost, 0.001)
        assertEquals(491, state.gasComparison.co2Lbs)
        assertEquals(10.0, state.gasComparison.electricityTotalCost, 0.001)
        // Net savings only over EVs ($40 + $20 - $10 = $50), excluding ICE's $40
        assertEquals(50.0, state.gasComparison.netFuelSavings ?: -1.0, 0.001)

        val byId = state.gasComparison.vehicleItems.associateBy { it.carId }
        assertEquals(3, byId.size)

        val ev1Item = byId.getValue("ev1")
        assertTrue(ev1Item.hasChargingData)
        assertEquals(10.0, ev1Item.chargingCost ?: -1.0, 0.001)
        assertEquals(50.0, ev1Item.chargingKwh, 0.001)

        val ev2Item = byId.getValue("ev2")
        assertTrue(ev2Item.hasChargingData)
        assertEquals(0.0, ev2Item.chargingCost ?: -1.0, 0.001)
        assertEquals(40.0, ev2Item.chargingKwh, 0.001)

        val ice3Item = byId.getValue("ice3")
        assertFalse(ice3Item.isEv)
        assertFalse(ice3Item.hasChargingData)
        assertNull(ice3Item.chargingCost)
        assertEquals(0.0, ice3Item.chargingKwh, 0.001)
    }

    @Test
    fun threeVehicles_sharedHomeSession_splitsAcrossActiveEvsEvenWhenThirdCarInOrder() {
        val ev1 = Car(id = "ev1", year = 2024, make = "Tesla", model = "Model 3", isEv = true, telemetryProvider = "TESLA_FLEET")
        val ice2 = Car(id = "ice2", year = 2021, make = "Honda", model = "Civic", isEv = false, telemetryProvider = "SMARTCAR")
        val ev3 = Car(id = "ev3", year = 2023, make = "Chevy", model = "Bolt EUV", isEv = true)

        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10300, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l3", "ice2", 20000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l4", "ice2", 20200, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l5", "ev3", 5000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l6", "ev3", 5100, tsAtHour("2026-11-14", 16), "TELEMETRY")
        )
        val sharedHome = listOf(
            ChargingSessionEntity(
                id = "shared_1",
                carId = null,
                startDateMs = tsAtHour("2026-11-11", 10),
                endDateMs = tsAtHour("2026-11-11", 14),
                kwh = 100.0,
                venue = "HOME",
                fingerprint = "fp_shared_3car"
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1, ice2, ev3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 25.0f,
            nowMs = tsAtHour("2026-11-14", 12),
            chargingSessions = sharedHome,
            defaultElectricityRate = 0.20f
        )

        val byId = state.gasComparison.vehicleItems.associateBy { it.carId }
        assertEquals(3, byId.size)
        // Shared 100 kWh ($20) split by EV miles: ev1=300, ev3=100 -> 75% / 25%
        assertTrue(byId.getValue("ev1").hasChargingData)
        assertEquals(75.0, byId.getValue("ev1").chargingKwh, 0.01)
        assertEquals(15.0, byId.getValue("ev1").chargingCost ?: -1.0, 0.01)

        assertFalse(byId.getValue("ice2").hasChargingData)
        assertNull(byId.getValue("ice2").chargingCost)
        assertEquals(0.0, byId.getValue("ice2").chargingKwh, 0.01)

        assertTrue(byId.getValue("ev3").hasChargingData)
        assertEquals(25.0, byId.getValue("ev3").chargingKwh, 0.01)
        assertEquals(5.0, byId.getValue("ev3").chargingCost ?: -1.0, 0.01)

        // EV gas equiv: (300 + 100) / 25 * $4 = $64.00; charging = $20.00 -> net savings $44.00
        assertEquals(44.0, state.gasComparison.netFuelSavings ?: -1.0, 0.01)
    }

    @Test
    fun singleCarIce_withFleetEvSessionsAndSharedHome_yieldsNullNetSavingsAndNoChargingData() {
        val ev1 = Car(id = "ev1", year = 2024, make = "Tesla", model = "Model 3", isEv = true)
        val ice1 = Car(
            id = "ice1",
            year = 2020,
            make = "Honda",
            model = "Civic",
            isEv = false,
            comparisonVehicleName = "Honda Civic",
            comparisonVehicleMpg = 32.0f,
            comparisonVehicleYear = 2020,
            comparisonVehicleSource = "CUSTOM"
        )
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10200, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l3", "ice1", 20000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l4", "ice1", 20320, tsAtHour("2026-11-14", 16), "TELEMETRY")
        )
        val sessions = listOf(
            ChargingSessionEntity(
                id = "s_ev1",
                carId = "ev1",
                startDateMs = tsAtHour("2026-11-10", 12),
                endDateMs = tsAtHour("2026-11-10", 14),
                kwh = 40.0,
                venue = "HOME",
                fingerprint = "fp_s_ev1"
            ),
            ChargingSessionEntity(
                id = "s_shared",
                carId = null,
                startDateMs = tsAtHour("2026-11-11", 12),
                endDateMs = tsAtHour("2026-11-11", 14),
                kwh = 60.0,
                venue = "HOME",
                fingerprint = "fp_s_shared"
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1, ice1),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ice1",
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-11-14", 12),
            chargingSessions = sessions,
            defaultElectricityRate = 0.20f
        )

        assertEquals(320, state.totalMiles)
        assertEquals(10.0, state.gasComparison.totalGallons, 0.001)
        assertEquals(40.0, state.gasComparison.totalCost, 0.001)
        assertNull(state.gasComparison.netFuelSavings)
        assertFalse(state.electricityCost.hasHomeData)
        assertEquals(0.0, state.electricityCost.combinedTotalCost, 0.001)
        assertEquals(0.0, state.electricityCost.combinedTotalKwh, 0.001)

        assertEquals(1, state.gasComparison.vehicleItems.size)
        val item = state.gasComparison.vehicleItems.first()
        assertEquals("ice1", item.carId)
        assertFalse(item.isEv)
        assertFalse(item.hasChargingData)
        assertNull(item.chargingCost)
        assertEquals(0.0, item.chargingKwh, 0.001)
    }

    @Test
    fun singleCarEvWithZeroSessions_yieldsNullNetFuelSavingsAndNoChargingData() {
        val ev1 = Car(
            id = "ev1",
            year = 2024,
            make = "Tesla",
            model = "Model 3",
            isEv = true,
            comparisonVehicleName = "Toyota Corolla",
            comparisonVehicleMpg = 30.0f,
            comparisonVehicleYear = 2023,
            comparisonVehicleSource = "CUSTOM"
        )
        val ev2 = Car(id = "ev2", year = 2023, make = "Chevy", model = "Bolt EUV", isEv = true)
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10300, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l3", "ev2", 5000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l4", "ev2", 5100, tsAtHour("2026-11-14", 16), "TELEMETRY")
        )
        val sessionsOnlyForEv2 = listOf(
            ChargingSessionEntity(
                id = "s_ev2",
                carId = "ev2",
                startDateMs = tsAtHour("2026-11-10", 12),
                endDateMs = tsAtHour("2026-11-10", 14),
                kwh = 25.0,
                venue = "HOME",
                fingerprint = "fp_only_ev2"
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1, ev2),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-11-14", 12),
            chargingSessions = sessionsOnlyForEv2,
            defaultElectricityRate = 0.20f
        )

        assertEquals(1, state.gasComparison.vehicleItems.size)
        val item = state.gasComparison.vehicleItems.first()
        assertFalse(item.hasChargingData)
        assertNull(item.chargingCost)
        assertNull(state.gasComparison.netFuelSavings)
    }

    @Test
    fun singleCarEvWithOnlyFreeWorkCharging_hasChargingDataTrueCostZeroAndNetSavings() {
        val ev1 = Car(
            id = "ev1",
            year = 2024,
            make = "Tesla",
            model = "Model 3",
            isEv = true,
            comparisonVehicleName = "BMW 330i",
            comparisonVehicleMpg = 25.0f,
            comparisonVehicleYear = 2021,
            comparisonVehicleSource = "CUSTOM"
        )
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10250, tsAtHour("2026-11-14", 16), "TELEMETRY")
        )
        val workOnly = listOf(
            ChargingSessionEntity(
                id = "w_free",
                carId = "ev1",
                startDateMs = tsAtHour("2026-11-11", 9),
                endDateMs = tsAtHour("2026-11-11", 16),
                kwh = 35.0,
                venue = "WORK",
                directCost = 0.0,
                fingerprint = "fp_w_free"
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev1",
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-11-14", 12),
            chargingSessions = workOnly,
            defaultElectricityRate = 0.20f
        )

        val item = state.gasComparison.vehicleItems.single()
        assertTrue(item.hasChargingData)
        assertEquals(0.0, item.chargingCost ?: -1.0, 0.001)
        assertEquals(35.0, item.chargingKwh, 0.001)
        assertEquals(40.0, item.gasEquivalentCost, 0.001)
        assertEquals(40.0, state.gasComparison.netFuelSavings ?: -1.0, 0.001)
    }

    @Test
    fun singleCarThirdVehicle_usesAssignedMpgAndSharedHomeAttribution() {
        val ev1 = Car(id = "ev1", year = 2024, make = "Tesla", model = "Model 3", isEv = true, telemetryProvider = "TESLA_FLEET")
        val ice2 = Car(id = "ice2", year = 2021, make = "Honda", model = "Civic", isEv = false, telemetryProvider = "SMARTCAR")
        val ev3 = Car(
            id = "ev3",
            year = 2023,
            make = "Chevy",
            model = "Bolt EUV",
            isEv = true,
            comparisonVehicleName = "Mazda CX-5",
            comparisonVehicleMpg = 24.0f,
            comparisonVehicleYear = 2022,
            comparisonVehicleSource = "CUSTOM"
        )

        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10300, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l3", "ice2", 20000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l4", "ice2", 20200, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l5", "ev3", 5000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l6", "ev3", 5100, tsAtHour("2026-11-14", 16), "TELEMETRY")
        )
        val sharedHome = listOf(
            ChargingSessionEntity(
                id = "shared_1",
                carId = null,
                startDateMs = tsAtHour("2026-11-11", 10),
                endDateMs = tsAtHour("2026-11-11", 14),
                kwh = 100.0,
                venue = "HOME",
                fingerprint = "fp_shared_3car_single"
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1, ice2, ev3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "ev3",
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-11-14", 12),
            chargingSessions = sharedHome,
            defaultElectricityRate = 0.20f
        )

        assertEquals(100, state.totalMiles)
        val item = state.gasComparison.vehicleItems.single()
        assertEquals("ev3", item.carId)
        assertEquals(24.0f, item.effectiveBaselineMpg, 0.001f)
        assertEquals("2022 Mazda CX-5", item.comparisonVehicleLabel)
        // 100 / 24.0 * 4.0 = 16.6666... -> 16.67
        assertEquals(16.67, item.gasEquivalentCost, 0.001)
        assertEquals(25.0, item.chargingKwh, 0.01)
        assertEquals(5.0, item.chargingCost ?: -1.0, 0.01)
        assertEquals(11.67, state.gasComparison.netFuelSavings ?: -1.0, 0.01)
    }

    @Test
    fun allVehicles_twoEvsOneWithoutCharging_excludesUnchargedEvFromNetFuelSavings() {
        val ev1 = Car(
            id = "ev1",
            year = 2024,
            make = "Tesla",
            model = "Model 3",
            isEv = true,
            comparisonVehicleName = "BMW 330i",
            comparisonVehicleMpg = 25.0f,
            comparisonVehicleYear = 2021,
            comparisonVehicleSource = "CUSTOM"
        )
        val ev2 = Car(
            id = "ev2",
            year = 2025,
            make = "Chevrolet",
            model = "Blazer EV",
            isEv = true,
            comparisonVehicleName = "Honda CR-V",
            comparisonVehicleMpg = 28.0f,
            comparisonVehicleYear = 2024,
            comparisonVehicleSource = "CUSTOM"
        )
        val logs = listOf(
            OdometerLogEntity("l1", "ev1", 10_000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l2", "ev1", 10_250, tsAtHour("2026-11-14", 16), "TELEMETRY"),
            OdometerLogEntity("l3", "ev2", 5_000, tsAtHour("2026-11-09", 16), "TELEMETRY"),
            OdometerLogEntity("l4", "ev2", 5_280, tsAtHour("2026-11-14", 16), "TELEMETRY")
        )
        // Only EV1 has charging logged (50 kWh @ $0.20 = $10.00); EV2 has 0 charging sessions.
        val sessions = listOf(
            ChargingSessionEntity(
                id = "s_ev1",
                carId = "ev1",
                startDateMs = tsAtHour("2026-11-10", 12),
                endDateMs = tsAtHour("2026-11-10", 14),
                kwh = 50.0,
                venue = "HOME",
                fingerprint = "fp_s_ev1_only"
            )
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(ev1, ev2),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.00f,
            baselineMpg = 28.0f,
            nowMs = tsAtHour("2026-11-14", 12),
            chargingSessions = sessions,
            defaultElectricityRate = 0.20f
        )

        // Fleet gas equiv: ev1 = 250/25*$4 = $40.00, ev2 = 280/28*$4 = $40.00 -> totalCost = $80.00
        assertEquals(80.0, state.gasComparison.totalCost, 0.001)
        val byId = state.gasComparison.vehicleItems.associateBy { it.carId }
        assertTrue(byId.getValue("ev1").hasChargingData)
        assertFalse(byId.getValue("ev2").hasChargingData)
        assertNull(byId.getValue("ev2").chargingCost)

        // Net fuel savings must ONLY credit EV1 ($40.00 - $10.00 = $30.00), NOT EV2's uncharged $40.00
        assertEquals(30.0, state.gasComparison.netFuelSavings ?: -1.0, 0.001)
    }
}
