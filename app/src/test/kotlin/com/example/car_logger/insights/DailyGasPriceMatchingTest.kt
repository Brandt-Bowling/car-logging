package com.example.car_logger.insights

import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.insights.InsightsTestFixtures.startMs
import com.example.car_logger.insights.InsightsTestFixtures.tsAtHour
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DailyGasPriceMatchingTest {

    private val model3 = Car(
        id = "car_1",
        year = 2024,
        make = "Tesla",
        model = "Model 3",
        isEv = true,
        isArchived = false
    )

    private val blazer = Car(
        id = "car_2",
        year = 2025,
        make = "Chevrolet",
        model = "Blazer EV",
        isEv = true,
        isArchived = false
    )

    private fun snapshot(dateIso: String, price: Double, stateCode: String = "OH"): GasPriceSnapshotEntity {
        val day = LocalDate.parse(dateIso)
        return GasPriceSnapshotEntity(
            dateIso = dateIso,
            epochDay = day.toEpochDay(),
            stateCode = stateCode,
            pricePerGallon = price,
            fetchedAtMs = 1_000L
        )
    }

    @Test
    fun weeklyAndMonthly_matchDailyGasPricesChronologically_andComputeMileWeightedAverage() {
        // Week of Mon Nov 16 .. Sun Nov 22, 2026
        // Mon Nov 16 (23:00 -> closed): start 10,000 mi
        // Tue Nov 17 (23:00): 10,100 mi -> 100 mi driven on Tue @ $3.00/gal
        // Wed Nov 18 (23:00): 10,400 mi -> 300 mi driven on Wed @ $4.00/gal
        val logs = listOf(
            OdometerLogEntity("l1", "car_1", 10_000, tsAtHour("2026-11-16", 23), "TESLA_FLEET"),
            OdometerLogEntity("l2", "car_1", 10_100, tsAtHour("2026-11-17", 23), "TESLA_FLEET"),
            OdometerLogEntity("l3", "car_1", 10_400, tsAtHour("2026-11-18", 23), "TESLA_FLEET")
        )
        val snapshots = listOf(
            snapshot("2026-11-17", 3.00),
            snapshot("2026-11-18", 4.00)
        )

        val state = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "car_1",
            gasPrice = 3.65f,
            baselineMpg = 25.0f,
            nowMs = tsAtHour("2026-11-18", 23),
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )

        // Mile-weighted effective price: (100 * 3.00 + 300 * 4.00) / 400 = 1500 / 400 = $3.75/gal
        assertEquals(3.75, state.effectiveGasPrice, 0.001)
        // 400 mi / 25 MPG = 16.0 gal; 16.0 gal * $3.75 = $60.00
        assertEquals(16.0, state.gasComparison.totalGallons, 0.001)
        assertEquals(60.00, state.gasComparison.totalCost, 0.01)
        assertEquals("OH · Week", state.gasPriceAreaLabel)
        assertFalse(state.gasPriceIsStale)
        assertEquals("2026-11-18", state.gasPriceAsOfDateIso)

        // Same logs in Month view match identically
        val monthState = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.MONTHLY,
            selectedCarId = "car_1",
            gasPrice = 3.65f,
            baselineMpg = 25.0f,
            nowMs = tsAtHour("2026-11-18", 23),
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )
        assertEquals(3.75, monthState.effectiveGasPrice, 0.001)
        assertEquals(60.00, monthState.gasComparison.totalCost, 0.01)
        assertEquals("OH · Month", monthState.gasPriceAreaLabel)
    }

    @Test
    fun ytd_usesPreHistoryEarliestSnapshotFallback_forDaysBeforeFirstSnapshot() {
        // Jan 15 (23:00): 10,000 mi -> Jan 16 (23:00): 10,100 mi (100 mi before earliest snapshot)
        // Nov 17 (23:00): 10,100 mi -> Nov 18 (23:00): 10,200 mi (100 mi on Nov 18)
        val logs = listOf(
            OdometerLogEntity("l1", "car_1", 10_000, tsAtHour("2026-01-15", 23), "TESLA_FLEET"),
            OdometerLogEntity("l2", "car_1", 10_100, tsAtHour("2026-01-16", 23), "TESLA_FLEET"),
            OdometerLogEntity("l3", "car_1", 10_100, tsAtHour("2026-11-17", 23), "TESLA_FLEET"),
            OdometerLogEntity("l4", "car_1", 10_200, tsAtHour("2026-11-18", 23), "TESLA_FLEET")
        )
        val snapshots = listOf(
            snapshot("2026-11-10", 3.10), // Earliest recorded snapshot -> Jan 16 falls back to $3.10
            snapshot("2026-11-18", 3.50)
        )

        val ytdState = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.YTD,
            selectedCarId = "car_1",
            gasPrice = 4.99f,
            baselineMpg = 25.0f,
            nowMs = tsAtHour("2026-11-18", 23),
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )

        // 100 mi @ $3.10 + 100 mi @ $3.50 -> effective average $3.30/gal
        assertEquals(3.30, ytdState.effectiveGasPrice, 0.001)
        // 200 mi / 25 MPG = 8.0 gal; 8.0 * $3.30 = $26.40
        assertEquals(26.40, ytdState.gasComparison.totalCost, 0.01)
        assertEquals("OH · YTD", ytdState.gasPriceAreaLabel)
    }

    @Test
    fun allVehicles_mileWeightsAcrossIncludedCars_andCustomFixedTogglesOverridesSnapshots() {
        // Mon Nov 16 (23:00) -> Tue Nov 17 (23:00): Car 1 drives 50 mi @ $3.00
        // Tue Nov 17 (23:00) -> Wed Nov 18 (23:00): Car 2 drives 150 mi @ $3.80
        val logs = listOf(
            OdometerLogEntity("a1", "car_1", 10_000, tsAtHour("2026-11-16", 23), "TESLA_FLEET"),
            OdometerLogEntity("a2", "car_1", 10_050, tsAtHour("2026-11-17", 23), "TESLA_FLEET"),
            OdometerLogEntity("b1", "car_2", 20_000, tsAtHour("2026-11-17", 23), "SMARTCAR"),
            OdometerLogEntity("b2", "car_2", 20_150, tsAtHour("2026-11-18", 23), "SMARTCAR")
        )
        val snapshots = listOf(
            snapshot("2026-11-17", 3.00),
            snapshot("2026-11-18", 3.80)
        )

        // Auto mode, stale because nowMs is Nov 21 while latest snapshot is Nov 18
        val autoState = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3, blazer),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.25f,
            baselineMpg = 25.0f,
            nowMs = tsAtHour("2026-11-21", 12),
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )

        // Overall mile-weighted price = (50 * 3.00 + 150 * 3.80) / 200 = (150 + 570) / 200 = $3.60/gal
        assertEquals(3.60, autoState.effectiveGasPrice, 0.001)
        // Car 1: 50 / 25 * 3.00 = $6.00; Car 2: 150 / 25 * 3.80 = $22.80; Total = $28.80
        assertEquals(6.00, autoState.gasComparison.car1Cost, 0.01)
        assertEquals(22.80, autoState.gasComparison.car2Cost, 0.01)
        assertEquals(28.80, autoState.gasComparison.totalCost, 0.01)
        assertTrue(autoState.gasPriceIsStale)
        assertEquals("2026-11-18", autoState.gasPriceAsOfDateIso)
        assertEquals("OH · Week", autoState.gasPriceAreaLabel)

        // Custom Fixed mode: overrides snapshots across all calculations and suppresses stale flag
        val customState = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3, blazer),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 4.25f,
            baselineMpg = 25.0f,
            nowMs = tsAtHour("2026-11-21", 12),
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = true,
            gasPriceStateCode = "OH"
        )
        assertEquals(4.25, customState.effectiveGasPrice, 0.001)
        assertTrue(customState.useCustomGasPrice)
        assertEquals("Custom fixed", customState.gasPriceAreaLabel)
        assertFalse(customState.gasPriceIsStale)
        assertNull(customState.gasPriceAsOfDateIso)
        // 200 mi / 25 MPG = 8 gal * $4.25 = $34.00
        assertEquals(34.00, customState.gasComparison.totalCost, 0.01)
    }

    @Test
    fun recentSnapshots_areSortedChronologicallyMaxSeven_andEmptyLogsSurfaceSnapshotMetadata() {
        val snapshots = (10..19).map { day ->
            snapshot("2026-11-$day", 3.00 + (day - 10) * 0.05)
        }.reversed() // Pass unsorted/descending to verify chronological sorting

        val emptyLogsState = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = emptyList(),
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 3.65f,
            baselineMpg = 28.0f,
            nowMs = startMs("2026-11-21"),
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )

        assertFalse(emptyLogsState.hasOdometerData)
        assertEquals(7, emptyLogsState.recentGasPriceSnapshots.size)
        assertEquals("2026-11-13", emptyLogsState.recentGasPriceSnapshots.first().dateIso)
        assertEquals("2026-11-19", emptyLogsState.recentGasPriceSnapshots.last().dateIso)
        assertEquals(3.45, emptyLogsState.effectiveGasPrice, 0.001)
        assertEquals("OH · Week", emptyLogsState.gasPriceAreaLabel)
        assertTrue(emptyLogsState.gasPriceIsStale)
        assertEquals("2026-11-19", emptyLogsState.gasPriceAsOfDateIso)
    }

    @Test
    fun switchingStateBeforeSyncing_preservesCachedSnapshotState_andMultiStatePeriodUsesMultiStateLabel() {
        val logs = listOf(
            OdometerLogEntity("l1", "car_1", 10_000, tsAtHour("2026-11-16", 23), "TESLA_FLEET"),
            OdometerLogEntity("l2", "car_1", 10_100, tsAtHour("2026-11-17", 23), "TESLA_FLEET"),
            OdometerLogEntity("l3", "car_1", 10_200, tsAtHour("2026-11-18", 23), "TESLA_FLEET")
        )
        val ohOnlySnapshots = listOf(snapshot("2026-11-17", 3.10, stateCode = "OH"))

        // User switched preferred state to CA, but has not synced CA yet
        val beforeSyncState = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "car_1",
            gasPrice = 3.65f,
            baselineMpg = 25.0f,
            nowMs = tsAtHour("2026-11-18", 23),
            gasPriceSnapshots = ohOnlySnapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "CA"
        )
        assertEquals(3.10, beforeSyncState.effectiveGasPrice, 0.001)
        assertEquals("OH · Week", beforeSyncState.gasPriceAreaLabel)

        // Once CA syncs on Nov 18, this week spans OH (Nov 17) and CA (Nov 18) -> Multi-state · Week
        val multiStateSnapshots = ohOnlySnapshots + snapshot("2026-11-18", 4.50, stateCode = "CA")
        val afterSyncState = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "car_1",
            gasPrice = 3.65f,
            baselineMpg = 25.0f,
            nowMs = tsAtHour("2026-11-18", 23),
            gasPriceSnapshots = multiStateSnapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "CA"
        )
        assertEquals(3.80, afterSyncState.effectiveGasPrice, 0.001)
        assertEquals("Multi-state · Week", afterSyncState.gasPriceAreaLabel)
    }

    @Test
    fun periodHistory_matchesCurrentGranularityAndPeriodOffset_acrossLogsAndEmptyState() {
        val logs = listOf(
            OdometerLogEntity("l1", "car_1", 10_000, tsAtHour("2026-10-05", 23), "TESLA_FLEET"),
            OdometerLogEntity("l2", "car_1", 10_100, tsAtHour("2026-11-18", 23), "TESLA_FLEET")
        )
        val snapshots = listOf(
            snapshot("2026-09-15", 2.95),
            snapshot("2026-10-10", 3.12),
            snapshot("2026-10-25", 3.18),
            snapshot("2026-11-17", 3.40),
            snapshot("2026-11-19", 3.44)
        )
        val nowMs = tsAtHour("2026-11-20", 12)

        val currentMonth = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.MONTHLY,
            selectedCarId = "car_1",
            gasPrice = 3.65f,
            baselineMpg = 25.0f,
            periodOffset = 0,
            nowMs = nowMs,
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )
        assertEquals("November", currentMonth.gasPricePeriodHistory.windowLabel)
        assertEquals(listOf("2026-11-17", "2026-11-19"), currentMonth.gasPricePeriodHistory.points.map { it.dateIso })

        val previousMonth = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.MONTHLY,
            selectedCarId = "car_1",
            gasPrice = 3.65f,
            baselineMpg = 25.0f,
            periodOffset = -1,
            nowMs = nowMs,
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )
        assertEquals("October", previousMonth.gasPricePeriodHistory.windowLabel)
        assertEquals(listOf("2026-10-10", "2026-10-25"), previousMonth.gasPricePeriodHistory.points.map { it.dateIso })

        val ytdEmptyLogs = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = emptyList(),
            granularity = InsightsTimeGranularity.YTD,
            selectedCarId = null,
            gasPrice = 3.65f,
            baselineMpg = 25.0f,
            periodOffset = 0,
            nowMs = nowMs,
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )
        assertEquals("2026", ytdEmptyLogs.gasPricePeriodHistory.windowLabel)
        assertEquals(5, ytdEmptyLogs.gasPricePeriodHistory.points.size)
        assertEquals(12, ytdEmptyLogs.gasPricePeriodHistory.buckets.size)
    }

    @Test
    fun gasPriceSnapshots_retainsAllValidChronologicalSnapshots_whileRecentCapsAtSeven() {
        val tenDaySnapshots = (10..19).map { day ->
            snapshot("2026-11-$day", 3.00 + (day - 10) * 0.05)
        }
        val duplicateLaterFetch = GasPriceSnapshotEntity(
            dateIso = "2026-11-12",
            epochDay = LocalDate.parse("2026-11-12").toEpochDay(),
            stateCode = "OH",
            pricePerGallon = 3.99,
            fetchedAtMs = 9_999L
        )
        val invalidZero = snapshot("2026-11-09", 0.0)
        val inputSnapshots = (tenDaySnapshots + duplicateLaterFetch + invalidZero).reversed()

        val logs = listOf(
            OdometerLogEntity("l1", "car_1", 10_000, tsAtHour("2026-11-16", 23), "TESLA_FLEET"),
            OdometerLogEntity("l2", "car_1", 10_100, tsAtHour("2026-11-18", 23), "TESLA_FLEET")
        )
        val nowMs = startMs("2026-11-21")

        val withLogsState = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = logs,
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = "car_1",
            gasPrice = 3.65f,
            baselineMpg = 28.0f,
            nowMs = nowMs,
            gasPriceSnapshots = inputSnapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )
        assertEquals(7, withLogsState.recentGasPriceSnapshots.size)
        assertEquals(10, withLogsState.gasPriceSnapshots.size)
        assertEquals("2026-11-10", withLogsState.gasPriceSnapshots.first().dateIso)
        assertEquals("2026-11-19", withLogsState.gasPriceSnapshots.last().dateIso)
        assertEquals(3.99, withLogsState.gasPriceSnapshots[2].pricePerGallon, 0.001)

        val emptyLogsState = InsightsCalculationEngine.computeUiState(
            cars = listOf(model3),
            allLogs = emptyList(),
            granularity = InsightsTimeGranularity.WEEKLY,
            selectedCarId = null,
            gasPrice = 3.65f,
            baselineMpg = 28.0f,
            nowMs = nowMs,
            gasPriceSnapshots = inputSnapshots,
            useCustomGasPrice = false,
            gasPriceStateCode = "OH"
        )
        assertFalse(emptyLogsState.hasOdometerData)
        assertEquals(7, emptyLogsState.recentGasPriceSnapshots.size)
        assertEquals(10, emptyLogsState.gasPriceSnapshots.size)
        assertEquals("2026-11-10", emptyLogsState.gasPriceSnapshots.first().dateIso)
        assertEquals("2026-11-19", emptyLogsState.gasPriceSnapshots.last().dateIso)
        assertEquals(3.99, emptyLogsState.gasPriceSnapshots[2].pricePerGallon, 0.001)
    }
}
