package com.example.car_logger.insights

import com.example.car_logger.data.insights.GasPriceResolver
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GasPriceResolverTest {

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
    fun resolvePriceForDate_followsPrecedence_customThenSnapshotsThenEarliestThenFallback() {
        val snapshots = listOf(
            snapshot("2026-11-10", 3.10),
            snapshot("2026-11-12", 3.25),
            snapshot("2026-11-15", 3.40)
        )

        // 1. Custom Fixed override wins over all snapshots
        val custom = GasPriceResolver.resolvePriceForDate(
            date = LocalDate.parse("2026-11-12"),
            snapshots = snapshots,
            fallbackGasPrice = 3.99f,
            useCustomGasPrice = true
        )
        assertEquals(3.99, custom.pricePerGallon, 0.001)
        assertTrue(custom.isCustom)
        assertFalse(custom.isFallback)
        assertFalse(custom.isPreHistoryFallback)

        // 2. Empty snapshots falls back to fallbackGasPrice
        val empty = GasPriceResolver.resolvePriceForDate(
            date = LocalDate.parse("2026-11-12"),
            snapshots = emptyList(),
            fallbackGasPrice = 3.65f,
            useCustomGasPrice = false
        )
        assertEquals(3.65, empty.pricePerGallon, 0.001)
        assertTrue(empty.isFallback)
        assertFalse(empty.isCustom)

        // 3. Exact day match
        val exact = GasPriceResolver.resolvePriceForDate(
            date = LocalDate.parse("2026-11-12"),
            snapshots = snapshots,
            fallbackGasPrice = 3.65f,
            useCustomGasPrice = false
        )
        assertEquals(3.25, exact.pricePerGallon, 0.001)
        assertFalse(exact.isCustom)
        assertFalse(exact.isFallback)
        assertFalse(exact.isPreHistoryFallback)

        // 4. Gap day uses nearest prior snapshot (Nov 14 -> Nov 12)
        val prior = GasPriceResolver.resolvePriceForDate(
            date = LocalDate.parse("2026-11-14"),
            snapshots = snapshots,
            fallbackGasPrice = 3.65f,
            useCustomGasPrice = false
        )
        assertEquals(3.25, prior.pricePerGallon, 0.001)
        assertFalse(prior.isPreHistoryFallback)

        // 5. Date before earliest snapshot falls back to earliest recorded snapshot
        val preHistory = GasPriceResolver.resolvePriceForDate(
            date = LocalDate.parse("2026-11-05"),
            snapshots = snapshots,
            fallbackGasPrice = 3.65f,
            useCustomGasPrice = false
        )
        assertEquals(3.10, preHistory.pricePerGallon, 0.001)
        assertTrue(preHistory.isPreHistoryFallback)
    }

    @Test
    fun resolveStaleStatus_detectsOldLatestSnapshotAndSuppressesWhenCustomOrToday() {
        val snapshots = listOf(
            snapshot("2026-11-18", 3.10),
            snapshot("2026-11-20", 3.15)
        )

        val stale = GasPriceResolver.resolveStaleStatus(
            snapshots = snapshots,
            today = LocalDate.parse("2026-11-24"),
            useCustomGasPrice = false
        )
        assertTrue(stale.isStale)
        assertEquals("2026-11-20", stale.asOfDateIso)
        assertEquals("as of Nov 20", stale.formattedAsOf)

        val fresh = GasPriceResolver.resolveStaleStatus(
            snapshots = snapshots,
            today = LocalDate.parse("2026-11-20"),
            useCustomGasPrice = false
        )
        assertFalse(fresh.isStale)
        assertEquals("2026-11-20", fresh.asOfDateIso)

        val custom = GasPriceResolver.resolveStaleStatus(
            snapshots = snapshots,
            today = LocalDate.parse("2026-11-24"),
            useCustomGasPrice = true
        )
        assertFalse(custom.isStale)
        assertNull(custom.formattedAsOf)
    }

    @Test
    fun buildAreaLabel_prefersSnapshotState_supportsMultiStateAndPeriodLabels_andPreservesStateOnUnsyncedSwitch() {
        val ohSnapshot = listOf(snapshot("2026-11-20", 3.15, stateCode = "OH"))

        // 1. Period labels for Week, Month, YTD
        assertEquals(
            "OH · Week",
            GasPriceResolver.buildAreaLabel(
                validSnapshots = ohSnapshot,
                useCustomGasPrice = false,
                gasPriceStateCode = "OH",
                granularity = InsightsTimeGranularity.WEEKLY
            )
        )
        assertEquals(
            "OH · Month",
            GasPriceResolver.buildAreaLabel(
                validSnapshots = ohSnapshot,
                useCustomGasPrice = false,
                gasPriceStateCode = "OH",
                granularity = InsightsTimeGranularity.MONTHLY
            )
        )
        assertEquals(
            "OH · YTD",
            GasPriceResolver.buildAreaLabel(
                validSnapshots = ohSnapshot,
                useCustomGasPrice = false,
                gasPriceStateCode = "OH",
                granularity = InsightsTimeGranularity.YTD
            )
        )

        // 2. Switching state to CA before syncing preserves cached OH snapshot's state label
        assertEquals(
            "OH · Week",
            GasPriceResolver.buildAreaLabel(
                validSnapshots = ohSnapshot,
                useCustomGasPrice = false,
                gasPriceStateCode = "CA",
                granularity = InsightsTimeGranularity.WEEKLY
            )
        )

        // 3. Multi-state when distinct snapshot states were matched in the period
        assertEquals(
            "Multi-state · Month",
            GasPriceResolver.buildAreaLabel(
                validSnapshots = ohSnapshot + snapshot("2026-11-21", 4.45, stateCode = "CA"),
                useCustomGasPrice = false,
                gasPriceStateCode = "CA",
                granularity = InsightsTimeGranularity.MONTHLY,
                matchedStateCodes = setOf("OH", "CA")
            )
        )

        // 4. Empty snapshots fall back to configured state code, or Default when none configured
        assertEquals(
            "CA · Week",
            GasPriceResolver.buildAreaLabel(
                validSnapshots = emptyList(),
                useCustomGasPrice = false,
                gasPriceStateCode = "CA",
                granularity = InsightsTimeGranularity.WEEKLY
            )
        )
        assertEquals(
            "Default · Week",
            GasPriceResolver.buildAreaLabel(
                validSnapshots = emptyList(),
                useCustomGasPrice = false,
                gasPriceStateCode = null,
                granularity = InsightsTimeGranularity.WEEKLY
            )
        )

        // 5. Custom fixed always returns "Custom fixed"
        assertEquals(
            "Custom fixed",
            GasPriceResolver.buildAreaLabel(
                validSnapshots = ohSnapshot,
                useCustomGasPrice = true,
                gasPriceStateCode = "OH",
                granularity = InsightsTimeGranularity.YTD
            )
        )
    }

    @Test
    fun buildPeriodHistory_scopesSnapshotsAndBucketsToWeekMonthAndYear() {
        val zoneId = java.time.ZoneId.of("America/New_York")
        val nowMs = LocalDate.of(2026, 11, 20).atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
        val snapshots = listOf(
            snapshot("2026-01-10", 2.85),
            snapshot("2026-10-02", 3.10),
            snapshot("2026-10-05", 3.20),
            snapshot("2026-10-20", 3.40),
            snapshot("2026-11-16", 3.30),
            snapshot("2026-11-18", 3.50),
            snapshot("2026-11-18", 0.0), // invalid price ignored
            snapshot("2026-11-20", 3.60)
        )

        // 1. Current Week (Mon Nov 16 .. Sun Nov 22)
        val weekIntervals = com.example.car_logger.data.insights.InsightsDateIntervals.generateIntervals(
            granularity = InsightsTimeGranularity.WEEKLY,
            periodOffset = 0,
            nowMs = nowMs,
            zoneId = zoneId
        )
        val weekHistory = GasPriceResolver.buildPeriodHistory(
            snapshots = snapshots,
            intervals = weekIntervals,
            granularity = InsightsTimeGranularity.WEEKLY,
            windowLabel = "Nov 16 – Nov 22",
            zoneId = zoneId
        )
        assertEquals("Nov 16 – Nov 22", weekHistory.windowLabel)
        assertEquals(listOf("2026-11-16", "2026-11-18", "2026-11-20"), weekHistory.points.map { it.dateIso })
        assertEquals(7, weekHistory.buckets.size)
        assertEquals("11/16", weekHistory.buckets[0].shortLabel)
        assertEquals(3.30, weekHistory.buckets[0].avgPricePerGallon!!, 0.001)
        assertNull(weekHistory.buckets[1].avgPricePerGallon)
        assertEquals(3.50, weekHistory.buckets[2].avgPricePerGallon!!, 0.001)
        assertEquals(3.30, weekHistory.minPrice!!, 0.001)
        assertEquals(3.60, weekHistory.maxPrice!!, 0.001)

        // 2. Prior Month (October 2026)
        val octIntervals = com.example.car_logger.data.insights.InsightsDateIntervals.generateIntervals(
            granularity = InsightsTimeGranularity.MONTHLY,
            periodOffset = -1,
            nowMs = nowMs,
            zoneId = zoneId
        )
        val octHistory = GasPriceResolver.buildPeriodHistory(
            snapshots = snapshots,
            intervals = octIntervals,
            granularity = InsightsTimeGranularity.MONTHLY,
            windowLabel = "October",
            zoneId = zoneId
        )
        assertEquals(listOf("2026-10-02", "2026-10-05", "2026-10-20"), octHistory.points.map { it.dateIso })
        assertEquals(5, octHistory.buckets.size)
        // First week of October (Oct 1-7) averages 3.10 and 3.20 -> 3.15
        assertEquals(3.15, octHistory.buckets[0].avgPricePerGallon!!, 0.001)
        assertEquals(2, octHistory.buckets[0].snapshotCount)
        assertEquals("10/1", octHistory.buckets[0].shortLabel)
        assertEquals(3.40, octHistory.buckets[2].avgPricePerGallon!!, 0.001)

        // 3. Full Year (2026)
        val yearIntervals = com.example.car_logger.data.insights.InsightsDateIntervals.generateIntervals(
            granularity = InsightsTimeGranularity.YTD,
            periodOffset = 0,
            nowMs = nowMs,
            zoneId = zoneId
        )
        val yearHistory = GasPriceResolver.buildPeriodHistory(
            snapshots = snapshots,
            intervals = yearIntervals,
            granularity = InsightsTimeGranularity.YTD,
            windowLabel = "2026",
            zoneId = zoneId
        )
        assertEquals(7, yearHistory.points.size)
        assertEquals(12, yearHistory.buckets.size)
        assertEquals("J", yearHistory.buckets[0].shortLabel)
        assertEquals(2.85, yearHistory.buckets[0].avgPricePerGallon!!, 0.001)
        assertEquals("O", yearHistory.buckets[9].shortLabel)
        assertEquals((3.10 + 3.20 + 3.40) / 3.0, yearHistory.buckets[9].avgPricePerGallon!!, 0.001)
        assertEquals("N", yearHistory.buckets[10].shortLabel)
        assertEquals((3.30 + 3.50 + 3.60) / 3.0, yearHistory.buckets[10].avgPricePerGallon!!, 0.001)
        assertEquals(2.85, yearHistory.minPrice!!, 0.001)
        assertEquals(3.60, yearHistory.maxPrice!!, 0.001)
    }
}
