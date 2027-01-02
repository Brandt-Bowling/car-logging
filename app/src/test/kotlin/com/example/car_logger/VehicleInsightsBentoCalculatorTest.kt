package com.example.car_logger

import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.VehicleCostHistory
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoCalculator
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoState
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleInsightsBentoCalculatorTest {

    private val zoneId = ZoneId.systemDefault()

    private val model3 = Car(
        id = "car_m3",
        year = 2024,
        make = "Tesla",
        model = "Model 3",
        odometer = 20000,
        isEv = true,
        isArchived = false
    )

    private val blazer = Car(
        id = "car_blazer",
        year = 2024,
        make = "Chevrolet",
        model = "Blazer EV",
        odometer = 15000,
        isEv = true,
        isArchived = false
    )

    @Test
    fun compute_calculatesWeeklyAndMonthlyPaceFleetShareAndTco() {
        val nov1Ms = LocalDate.of(2026, 11, 1).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov15NightMs = LocalDate.of(2026, 11, 15).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov18Ms = LocalDate.of(2026, 11, 18).atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()

        // Model 3 drove 600 mi over Nov 1..18 (and 120 mi in the current week Nov 16..18)
        // Blazer drove 300 mi over Nov 1..18 (and 60 mi in the current week Nov 16..18)
        val logs = listOf(
            OdometerLogEntity("l1", "car_m3", 19400, nov1Ms, "TESLA_FLEET"),
            OdometerLogEntity("l2", "car_m3", 19880, nov15NightMs, "TESLA_FLEET"),
            OdometerLogEntity("l3", "car_m3", 20000, nov18Ms, "TESLA_FLEET"),
            OdometerLogEntity("l4", "car_blazer", 14700, nov1Ms, "SMARTCAR"),
            OdometerLogEntity("l5", "car_blazer", 14940, nov15NightMs, "SMARTCAR"),
            OdometerLogEntity("l6", "car_blazer", 15000, nov18Ms, "SMARTCAR")
        )

        val records = listOf(
            MaintenanceRecord(
                id = "r1",
                carId = "car_m3",
                title = "Cabin Air Filter",
                date = "2026-05-10",
                odometer = 10000,
                cost = 200.0
            )
        )
        val costHistory = VehicleCostHistory(
            lifetimeTotalCost = 200.0,
            lifetimeCostPerMile = 0.02, // $200 over 10,000 tracked miles (10,000 -> 20,000)
            yearlyBreakdowns = emptyList(),
            averageAnnualSpend = 200.0
        )

        val bill = UtilityBillEntity(
            id = "b1",
            providerName = "DTE Energy",
            startDateMs = nov1Ms,
            endDateMs = nov18Ms,
            totalKwh = 1000.0,
            totalAmount = 160.0,
            fixedCharges = 0.0,
            calculatedRate = 0.16,
            effectiveRate = 0.16,
            uploadedAtMs = nov18Ms
        )

        val nov16Ms = LocalDate.of(2026, 11, 16).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val homeSession = ChargingSessionEntity(
            id = "s1",
            startDateMs = nov16Ms,
            endDateMs = nov16Ms + 3600_000L,
            kwh = 30.0,
            carId = "car_m3",
            fingerprint = "fp1",
            uploadedAtMs = nov18Ms,
            venue = "HOME"
        )
        val publicSession = ChargingSessionEntity(
            id = "s2",
            startDateMs = nov16Ms + 7200_000L,
            endDateMs = nov16Ms + 10_800_000L,
            kwh = 10.0,
            carId = "car_m3",
            fingerprint = "fp2",
            uploadedAtMs = nov18Ms,
            venue = "PUBLIC",
            directCost = 4.00
        )

        val bentoState = VehicleInsightsBentoCalculator.compute(
            targetCar = model3,
            allCars = listOf(model3, blazer),
            allLogs = logs,
            records = records,
            costHistory = costHistory,
            utilityBills = listOf(bill),
            chargingSessions = listOf(homeSession, publicSession),
            gasPrice = 3.50f,
            baselineMpg = 28.0f,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false,
            nowMs = nov18Ms
        )

        // Weekly metrics (7D)
        val weekly = bentoState.metricsFor(InsightsTimeGranularity.WEEKLY)
        assertTrue(weekly.hasOdometerData)
        assertEquals(120, weekly.totalMiles)
        // Model 3 drove 120 mi out of 180 fleet mi in week -> 67% share
        assertEquals(67, weekly.fleetSharePct)
        assertEquals(40.0, weekly.totalKwh, 0.01)
        // Home 30 kWh @ $0.16 = $4.80; Public 10 kWh = $4.00 -> Total $8.80
        assertEquals(8.80, weekly.totalElectricityCost, 0.01)
        assertEquals(75, weekly.homePct)
        assertEquals(25, weekly.publicPct)
        // Efficiency: 120 mi / 40 kWh = 3.0 mi/kWh
        assertNotNull(weekly.milesPerKwh)
        assertEquals(3.0, weekly.milesPerKwh!!, 0.01)

        // Monthly metrics (30D)
        val monthly = bentoState.metricsFor(InsightsTimeGranularity.MONTHLY)
        assertTrue(monthly.hasOdometerData)
        assertEquals(600, monthly.totalMiles)
        assertEquals(67, monthly.fleetSharePct)

        // Lifetime TCO metrics
        assertEquals(200.0, bentoState.lifetimeMaintenanceCost, 0.01)
        assertEquals(8.80, bentoState.lifetimeChargingCost, 0.01)
        assertEquals(208.80, bentoState.lifetimeTotalCost, 0.01)
        assertNotNull(bentoState.lifetimeAllInCostPerMile)
        // $208.80 over 10,000 tracked miles = $0.02088/mi
        assertEquals(0.02088, bentoState.lifetimeAllInCostPerMile!!, 0.0005)
    }

    @Test
    fun compute_handlesWorkVenueThreeWaySplit_avoidedCost_andZeroLifetimeTco() {
        val nov1Ms = LocalDate.of(2026, 11, 1).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov15NightMs = LocalDate.of(2026, 11, 15).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov18Ms = LocalDate.of(2026, 11, 18).atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()

        val logs = listOf(
            OdometerLogEntity("l1", "car_m3", 19790, nov15NightMs, "TESLA_FLEET"),
            OdometerLogEntity("l2", "car_m3", 20000, nov18Ms, "TESLA_FLEET") // 210 mi in current week (70 mi/day)
        )
        val costHistory = VehicleCostHistory(
            lifetimeTotalCost = 100.0,
            lifetimeCostPerMile = 0.01,
            yearlyBreakdowns = emptyList(),
            averageAnnualSpend = 100.0
        )
        val bill = UtilityBillEntity(
            id = "b1",
            providerName = "DTE Energy",
            startDateMs = nov1Ms,
            endDateMs = nov18Ms,
            totalKwh = 1000.0,
            totalAmount = 200.0,
            fixedCharges = 0.0,
            calculatedRate = 0.20,
            effectiveRate = 0.20,
            uploadedAtMs = nov18Ms
        )

        val nov16Ms = LocalDate.of(2026, 11, 16).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val sessions = listOf(
            ChargingSessionEntity(
                id = "h1",
                startDateMs = nov16Ms,
                endDateMs = nov16Ms + 3_600_000L,
                kwh = 25.0, // 50% -> $5.00 @ $0.20
                carId = "car_m3",
                fingerprint = "fp_h1",
                uploadedAtMs = nov18Ms,
                venue = "HOME"
            ),
            ChargingSessionEntity(
                id = "w1",
                startDateMs = nov16Ms + 7_200_000L,
                endDateMs = nov16Ms + 10_800_000L,
                kwh = 15.0, // 30% -> $0.00 actual, $3.00 avoided @ $0.20
                carId = "car_m3",
                fingerprint = "fp_w1",
                uploadedAtMs = nov18Ms,
                venue = "WORK",
                directCost = 0.0
            ),
            ChargingSessionEntity(
                id = "p1",
                startDateMs = nov16Ms + 14_400_000L,
                endDateMs = nov16Ms + 18_000_000L,
                kwh = 10.0, // 20% -> $4.50 paid
                carId = "car_m3",
                fingerprint = "fp_p1",
                uploadedAtMs = nov18Ms,
                venue = "PUBLIC",
                directCost = 4.50
            )
        )

        val bentoState = VehicleInsightsBentoCalculator.compute(
            targetCar = model3,
            allCars = listOf(model3),
            allLogs = logs,
            records = emptyList(),
            costHistory = costHistory,
            utilityBills = listOf(bill),
            chargingSessions = sessions,
            gasPrice = 3.60f,
            baselineMpg = 28.0f,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false,
            nowMs = nov18Ms
        )

        val weekly = bentoState.metricsFor(InsightsTimeGranularity.WEEKLY)
        assertTrue(weekly.hasChargingData)
        assertEquals(50.0, weekly.totalKwh, 0.01)
        assertEquals(25.0, weekly.homeKwh, 0.01)
        assertEquals(15.0, weekly.workKwh, 0.01)
        assertEquals(10.0, weekly.publicKwh, 0.01)
        assertEquals(50, weekly.homePct)
        assertEquals(30, weekly.workPct)
        assertEquals(20, weekly.publicPct)
        assertEquals(100, weekly.homePct + weekly.workPct + weekly.publicPct)
        assertEquals(3.00, weekly.workAvoidedCost, 0.01)
        // Actual spend = $5.00 Home + $0.00 Work + $4.50 Public = $9.50
        assertEquals(9.50, weekly.totalElectricityCost, 0.01)
        // Combined efficiency = 210 mi / 50 kWh = 4.2 mi/kWh
        assertEquals(4.2, weekly.milesPerKwh!!, 0.01)
        // Lifetime TCO charging cost MUST exclude free work kWh ($5.00 + $4.50 = $9.50, NOT $12.50)
        assertEquals(9.50, bentoState.lifetimeChargingCost, 0.01)
        assertEquals(109.50, bentoState.lifetimeTotalCost, 0.01)
    }

    @Test
    fun compute_usesAssignedComparisonVehicleMpgAndLabel_andFallsBackWhenUnassigned() {
        val nov15NightMs = LocalDate.of(2026, 11, 15).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov18Ms = LocalDate.of(2026, 11, 18).atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()
        val nov16Ms = LocalDate.of(2026, 11, 16).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()

        val assignedCar = model3.copy(
            comparisonVehicleName = "Honda CR-V",
            comparisonVehicleMpg = 30.0f,
            comparisonVehicleYear = 2021,
            comparisonVehicleSource = "CUSTOM"
        )
        val logs = listOf(
            OdometerLogEntity("l1", "car_m3", 19700, nov15NightMs, "TESLA_FLEET"),
            OdometerLogEntity("l2", "car_m3", 20000, nov18Ms, "TESLA_FLEET") // 300 mi
        )
        val session = ChargingSessionEntity(
            id = "h1",
            startDateMs = nov16Ms,
            endDateMs = nov16Ms + 3_600_000L,
            kwh = 50.0,
            carId = "car_m3",
            fingerprint = "fp_bento_h1",
            uploadedAtMs = nov18Ms,
            venue = "HOME"
        )

        val assignedState = VehicleInsightsBentoCalculator.compute(
            targetCar = assignedCar,
            allCars = listOf(assignedCar),
            allLogs = logs,
            records = emptyList(),
            costHistory = VehicleCostHistory(0.0, null, emptyList(), 0.0),
            utilityBills = emptyList(),
            chargingSessions = listOf(session),
            gasPrice = 4.00f,
            baselineMpg = 25.0f,
            defaultElectricityRate = 0.20f,
            useCustomElectricityRate = false,
            nowMs = nov18Ms
        )

        val assignedWeekly = assignedState.metricsFor(InsightsTimeGranularity.WEEKLY)
        assertEquals(30.0f, assignedWeekly.baselineMpg, 0.001f)
        assertEquals("2021 Honda CR-V", assignedWeekly.comparisonVehicleLabel)
        // 300 mi / 30 MPG = 10.0 gal -> $40.00; charging = 50 * 0.20 = $10.00 -> net $30.00
        assertEquals(10.0, assignedWeekly.gasGallonsSaved, 0.001)
        assertEquals(40.0, assignedWeekly.gasEquivalentCost, 0.001)
        assertEquals(30.0, assignedWeekly.netFuelSavings ?: -1.0, 0.001)

        val unassignedState = VehicleInsightsBentoCalculator.compute(
            targetCar = model3,
            allCars = listOf(model3),
            allLogs = logs,
            records = emptyList(),
            costHistory = VehicleCostHistory(0.0, null, emptyList(), 0.0),
            utilityBills = emptyList(),
            chargingSessions = listOf(session),
            gasPrice = 4.00f,
            baselineMpg = 25.0f,
            defaultElectricityRate = 0.20f,
            useCustomElectricityRate = false,
            nowMs = nov18Ms
        )

        val unassignedWeekly = unassignedState.metricsFor(InsightsTimeGranularity.WEEKLY)
        assertEquals(25.0f, unassignedWeekly.baselineMpg, 0.001f)
        assertNull(unassignedWeekly.comparisonVehicleLabel)
        // 300 mi / 25 MPG = 12.0 gal -> $48.00; charging = $10.00 -> net $38.00
        assertEquals(12.0, unassignedWeekly.gasGallonsSaved, 0.001)
        assertEquals(48.0, unassignedWeekly.gasEquivalentCost, 0.001)
        assertEquals(38.0, unassignedWeekly.netFuelSavings ?: -1.0, 0.001)
    }

    @Test
    fun compute_matchesInsightsEngineDateMatchedGasPricesAndStaleMetadata() {
        val nov15NightMs = LocalDate.of(2026, 11, 15).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov16NightMs = LocalDate.of(2026, 11, 16).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov17NightMs = LocalDate.of(2026, 11, 17).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov19NoonMs = LocalDate.of(2026, 11, 19).atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()

        // Mon Nov 16: 100 mi @ $3.00/gal; Tue Nov 17: 200 mi @ $3.60/gal -> weighted $3.40/gal
        val logs = listOf(
            OdometerLogEntity("l1", "car_m3", 19000, nov15NightMs, "TESLA_FLEET"),
            OdometerLogEntity("l2", "car_m3", 19100, nov16NightMs, "TESLA_FLEET"),
            OdometerLogEntity("l3", "car_m3", 19300, nov17NightMs, "TESLA_FLEET")
        )
        val snapshots = listOf(
            GasPriceSnapshotEntity("2026-11-16", LocalDate.of(2026, 11, 16).toEpochDay(), "OH", 3.00, 1_000L),
            GasPriceSnapshotEntity("2026-11-17", LocalDate.of(2026, 11, 17).toEpochDay(), "OH", 3.60, 1_000L)
        )

        val expectedInsightsWeekly = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = model3.id,
            gasPrice = 4.20f,
            baselineMpg = 30.0f,
            nowMs = nov19NoonMs,
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )

        val autoBento = VehicleInsightsBentoCalculator.compute(
            targetCar = model3,
            allCars = listOf(model3),
            allLogs = logs,
            records = emptyList(),
            costHistory = VehicleCostHistory(0.0, null, emptyList(), 0.0),
            utilityBills = emptyList(),
            chargingSessions = emptyList(),
            gasPrice = 4.20f,
            baselineMpg = 30.0f,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false,
            nowMs = nov19NoonMs,
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )

        val autoWeekly = autoBento.metricsFor(InsightsTimeGranularity.WEEKLY)
        assertEquals(expectedInsightsWeekly.gasComparison.totalCost, autoWeekly.gasEquivalentCost, 0.001)
        assertEquals(expectedInsightsWeekly.effectiveGasPrice, autoWeekly.effectiveGasPrice, 0.001)
        assertEquals(3.40, autoWeekly.effectiveGasPrice, 0.001)
        assertEquals("OH · Week", autoWeekly.gasPriceSourceLabel)
        assertTrue(autoWeekly.gasPriceIsStale)
        assertEquals("2026-11-17", autoWeekly.gasPriceAsOfDateIso)

        val customBento = VehicleInsightsBentoCalculator.compute(
            targetCar = model3,
            allCars = listOf(model3),
            allLogs = logs,
            records = emptyList(),
            costHistory = VehicleCostHistory(0.0, null, emptyList(), 0.0),
            utilityBills = emptyList(),
            chargingSessions = emptyList(),
            gasPrice = 4.20f,
            baselineMpg = 30.0f,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false,
            nowMs = nov19NoonMs,
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = true,
            gasPriceStateCode = "OH"
        )

        val customWeekly = customBento.metricsFor(InsightsTimeGranularity.WEEKLY)
        assertEquals(4.20, customWeekly.effectiveGasPrice, 0.001)
        assertEquals(42.00, customWeekly.gasEquivalentCost, 0.001)
        assertEquals("Custom fixed", customWeekly.gasPriceSourceLabel)
        assertFalse(customWeekly.gasPriceIsStale)
        assertNull(customWeekly.gasPriceAsOfDateIso)
    }

    @Test
    fun compute_calculatesYtdPeriodMetricsAndMatchesInsightsEngine() {
        val defaultYtd = VehicleInsightsBentoState().metricsFor(InsightsTimeGranularity.YTD)
        assertEquals(InsightsTimeGranularity.YTD, defaultYtd.granularity)
        assertEquals("YTD", defaultYtd.periodLabel)

        val jan1Ms = LocalDate.of(2026, 1, 1).atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
        val mar10Ms = LocalDate.of(2026, 3, 10).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val mar15Ms = LocalDate.of(2026, 3, 15).atTime(18, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov1Ms = LocalDate.of(2026, 11, 1).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov15NightMs = LocalDate.of(2026, 11, 15).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov16Ms = LocalDate.of(2026, 11, 16).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov18Ms = LocalDate.of(2026, 11, 18).atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()
        val dec31Ms = LocalDate.of(2026, 12, 31).atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()

        // Model 3: ~5,000 mi YTD (600 mi in Nov); Blazer: ~3,000 mi YTD (per-month rounding gives ~62% share vs 67% monthly)
        val logs = listOf(
            OdometerLogEntity("m1", "car_m3", 15000, jan1Ms, "TESLA_FLEET"),
            OdometerLogEntity("m2", "car_m3", 16500, mar15Ms, "TESLA_FLEET"),
            OdometerLogEntity("m3", "car_m3", 19400, nov1Ms, "TESLA_FLEET"),
            OdometerLogEntity("m4", "car_m3", 19880, nov15NightMs, "TESLA_FLEET"),
            OdometerLogEntity("m5", "car_m3", 20000, nov18Ms, "TESLA_FLEET"),
            OdometerLogEntity("b1", "car_blazer", 12000, jan1Ms, "SMARTCAR"),
            OdometerLogEntity("b2", "car_blazer", 13000, mar15Ms, "SMARTCAR"),
            OdometerLogEntity("b3", "car_blazer", 14700, nov1Ms, "SMARTCAR"),
            OdometerLogEntity("b4", "car_blazer", 14940, nov15NightMs, "SMARTCAR"),
            OdometerLogEntity("b5", "car_blazer", 15000, nov18Ms, "SMARTCAR")
        )
        val bill = UtilityBillEntity(
            id = "b_ytd",
            providerName = "DTE Energy",
            startDateMs = jan1Ms,
            endDateMs = dec31Ms,
            totalKwh = 1000.0,
            totalAmount = 160.0,
            fixedCharges = 0.0,
            calculatedRate = 0.16,
            effectiveRate = 0.16,
            uploadedAtMs = nov18Ms
        )
        val sessions = listOf(
            ChargingSessionEntity(
                id = "s_mar",
                startDateMs = mar10Ms,
                endDateMs = mar10Ms + 3_600_000L,
                kwh = 50.0,
                carId = "car_m3",
                fingerprint = "fp_ytd_mar",
                uploadedAtMs = nov18Ms,
                venue = "HOME"
            ),
            ChargingSessionEntity(
                id = "s_nov",
                startDateMs = nov16Ms,
                endDateMs = nov16Ms + 3_600_000L,
                kwh = 10.0,
                carId = "car_m3",
                fingerprint = "fp_ytd_nov",
                uploadedAtMs = nov18Ms,
                venue = "PUBLIC",
                directCost = 4.00
            )
        )

        val bentoState = VehicleInsightsBentoCalculator.compute(
            targetCar = model3,
            allCars = listOf(model3, blazer),
            allLogs = logs,
            records = emptyList(),
            costHistory = VehicleCostHistory(0.0, null, emptyList(), 0.0),
            utilityBills = listOf(bill),
            chargingSessions = sessions,
            gasPrice = 3.50f,
            baselineMpg = 28.0f,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false,
            nowMs = nov18Ms
        )
        val expectedInsightsYtd = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3, blazer),
            allLogs = logs,
            granularity = InsightsTimeGranularity.YTD,
            selectedCarId = model3.id,
            gasPrice = 3.50f,
            baselineMpg = 28.0f,
            periodOffset = 0,
            nowMs = nov18Ms,
            utilityBills = listOf(bill),
            chargingSessions = sessions,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false
        )

        val expectedBlazerYtd = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3, blazer),
            allLogs = logs,
            granularity = InsightsTimeGranularity.YTD,
            selectedCarId = blazer.id,
            gasPrice = 3.50f,
            baselineMpg = 28.0f,
            periodOffset = 0,
            nowMs = nov18Ms,
            utilityBills = listOf(bill),
            chargingSessions = sessions,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false
        )

        val ytd = bentoState.metricsFor(InsightsTimeGranularity.YTD)
        val monthly = bentoState.metricsFor(InsightsTimeGranularity.MONTHLY)
        assertEquals(bentoState.ytd, ytd)
        assertEquals(InsightsTimeGranularity.YTD, ytd.granularity)
        assertEquals("YTD", ytd.periodLabel)
        assertEquals("2026", ytd.windowText)
        assertTrue(ytd.hasOdometerData)
        assertEquals(12, ytd.activityBars.size)
        assertTrue(ytd.totalMiles > monthly.totalMiles)
        assertEquals(expectedInsightsYtd.totalMiles, ytd.totalMiles)
        val expectedFleetMiles = expectedInsightsYtd.totalMiles + expectedBlazerYtd.totalMiles
        val expectedFleetSharePct = ((expectedInsightsYtd.totalMiles.toDouble() / expectedFleetMiles.toDouble()) * 100.0).roundToInt()
        assertEquals(expectedFleetSharePct, ytd.fleetSharePct)
        assertTrue(ytd.fleetSharePct < monthly.fleetSharePct)
        assertEquals(expectedInsightsYtd.electricityCost.combinedTotalKwh, ytd.totalKwh, 0.001)
        assertEquals(expectedInsightsYtd.electricityCost.combinedTotalCost, ytd.totalElectricityCost, 0.001)
        assertEquals(expectedInsightsYtd.gasComparison.totalCost, ytd.gasEquivalentCost, 0.001)
        assertEquals(expectedInsightsYtd.gasComparison.netFuelSavings ?: Double.NaN, ytd.netFuelSavings ?: Double.NaN, 0.001)
    }

    @Test
    fun compute_overridesStaleCarLabelAndPowertrainWithExplicitSlotZeroBenchmark() {
        val nov15NightMs = LocalDate.of(2026, 11, 15).atTime(23, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov18Ms = LocalDate.of(2026, 11, 18).atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()
        val staleCar = model3.copy(
            comparisonVehicleName = "Stale Gas Sedan",
            comparisonVehicleMpg = 22.0f,
            comparisonVehicleYear = 2018,
            comparisonVehicleSource = "CUSTOM",
            comparisonVehiclePowertrain = "GAS"
        )
        val slotZeroPhev = com.example.car_logger.data.model.ComparisonBenchmark(
            id = "b_slot0",
            carId = staleCar.id,
            sortOrder = 0,
            name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
            year = 2025,
            source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
            powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.PHEV,
            ratedMpg = 38.0f,
            electricMiPerKwh = 2.7f,
            evMileSharePct = 65
        )
        val logs = listOf(
            OdometerLogEntity("l1", staleCar.id, 19700, nov15NightMs, "TESLA_FLEET"),
            OdometerLogEntity("l2", staleCar.id, 20000, nov18Ms, "TESLA_FLEET")
        )

        val bento = VehicleInsightsBentoCalculator.compute(
            targetCar = staleCar,
            allCars = listOf(staleCar),
            allLogs = logs,
            records = emptyList(),
            costHistory = VehicleCostHistory(0.0, null, emptyList(), 0.0),
            utilityBills = emptyList(),
            chargingSessions = emptyList(),
            gasPrice = 3.65f,
            baselineMpg = 28.0f,
            defaultElectricityRate = 0.16f,
            useCustomElectricityRate = false,
            nowMs = nov18Ms,
            comparisonBenchmarks = listOf(slotZeroPhev)
        )

        val weekly = bento.metricsFor(InsightsTimeGranularity.WEEKLY)
        assertEquals("2025 Toyota RAV4 Plug-in Hybrid PHEV AWD", weekly.comparisonVehicleLabel)
        assertEquals(com.example.car_logger.data.insights.ComparisonPowertrain.PHEV, weekly.comparisonPowertrain)
    }
}
