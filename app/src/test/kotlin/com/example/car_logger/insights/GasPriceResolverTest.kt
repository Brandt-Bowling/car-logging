package com.example.car_logger.insights

import com.example.car_logger.data.insights.GasPriceResolver
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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

    @Test
    fun resolveHistoryOffsetBounds_handlesAllGranularitiesBoundariesAndMappings() {
        // 1. WEEKLY including cross-year boundary (2026-01-02 is Fri; its Monday is 2025-12-29)
        val jan2 = LocalDate.of(2026, 1, 2)
        val sameWeekCrossYear = GasPriceResolver.resolveHistoryOffsetBounds(
            snapshots = listOf(snapshot("2025-12-29", 3.10)),
            granularity = InsightsTimeGranularity.WEEKLY,
            initialPeriodOffset = 0,
            now = jan2
        )
        assertEquals(0, sameWeekCrossYear.minOffset)
        assertEquals(0, sameWeekCrossYear.maxOffset)
        assertEquals(1, sameWeekCrossYear.pageCount)
        assertFalse(sameWeekCrossYear.canGoPrevious(0))
        assertFalse(sameWeekCrossYear.canGoNext(0))

        val twoWeeksEarlierCrossYear = GasPriceResolver.resolveHistoryOffsetBounds(
            snapshots = listOf(snapshot("2025-12-21", 3.10)), // Sun of week starting 2025-12-15 (-2 weeks)
            granularity = InsightsTimeGranularity.WEEKLY,
            initialPeriodOffset = 0,
            now = jan2
        )
        assertEquals(-2, twoWeeksEarlierCrossYear.minOffset)
        assertEquals(0, twoWeeksEarlierCrossYear.maxOffset)
        assertEquals(3, twoWeeksEarlierCrossYear.pageCount)
        assertEquals(0, twoWeeksEarlierCrossYear.pageForOffset(-2))
        assertEquals(1, twoWeeksEarlierCrossYear.pageForOffset(-1))
        assertEquals(2, twoWeeksEarlierCrossYear.pageForOffset(0))
        assertEquals(-2, twoWeeksEarlierCrossYear.offsetForPage(0))
        assertEquals(-1, twoWeeksEarlierCrossYear.offsetForPage(1))
        assertEquals(0, twoWeeksEarlierCrossYear.offsetForPage(2))
        assertFalse(twoWeeksEarlierCrossYear.canGoPrevious(-2))
        assertTrue(twoWeeksEarlierCrossYear.canGoPrevious(-1))
        assertTrue(twoWeeksEarlierCrossYear.canGoNext(-1))
        assertFalse(twoWeeksEarlierCrossYear.canGoNext(0))

        // 2. MONTHLY
        val nov20 = LocalDate.of(2026, 11, 20)
        val monthlyBounds = GasPriceResolver.resolveHistoryOffsetBounds(
            snapshots = listOf(snapshot("2026-08-31", 3.25), snapshot("2026-11-15", 3.40)),
            granularity = InsightsTimeGranularity.MONTHLY,
            initialPeriodOffset = 0,
            now = nov20
        )
        assertEquals(-3, monthlyBounds.minOffset)
        assertEquals(0, monthlyBounds.maxOffset)

        // 3. THREE_MONTHS boundaries: monthsBack 0..2 -> 0, 3..5 -> -1, 6 -> -2
        val threeMonthExpected = listOf(
            "2026-11-01" to 0,
            "2026-09-01" to 0,
            "2026-08-31" to -1,
            "2026-06-01" to -1,
            "2026-05-31" to -2
        )
        threeMonthExpected.forEach { (dateIso, expectedMin) ->
            val bounds = GasPriceResolver.resolveHistoryOffsetBounds(
                snapshots = listOf(snapshot(dateIso, 3.30)),
                granularity = InsightsTimeGranularity.THREE_MONTHS,
                initialPeriodOffset = 0,
                now = nov20
            )
            assertEquals("THREE_MONTHS minOffset for $dateIso", expectedMin, bounds.minOffset)
        }

        // 4. YTD
        val ytdBounds = GasPriceResolver.resolveHistoryOffsetBounds(
            snapshots = listOf(snapshot("2024-03-10", 2.95)),
            granularity = InsightsTimeGranularity.YTD,
            initialPeriodOffset = 0,
            now = nov20
        )
        assertEquals(-2, ytdBounds.minOffset)
        assertEquals(0, ytdBounds.maxOffset)

        // 5. initialPeriodOffset earlier than earliest snapshot extends minOffset
        val earlierInitial = GasPriceResolver.resolveHistoryOffsetBounds(
            snapshots = listOf(snapshot("2026-10-15", 3.30)),
            granularity = InsightsTimeGranularity.MONTHLY,
            initialPeriodOffset = -4,
            now = nov20
        )
        assertEquals(-4, earlierInitial.minOffset)
        assertEquals(0, earlierInitial.maxOffset)
        assertEquals(5, earlierInitial.pageCount)

        // 6. Empty snapshots at offset 0 and offset < 0
        val emptyAtZero = GasPriceResolver.resolveHistoryOffsetBounds(
            snapshots = emptyList(),
            granularity = InsightsTimeGranularity.WEEKLY,
            initialPeriodOffset = 0,
            now = nov20
        )
        assertEquals(0, emptyAtZero.minOffset)
        assertEquals(0, emptyAtZero.maxOffset)
        assertEquals(1, emptyAtZero.pageCount)

        val emptyAtPast = GasPriceResolver.resolveHistoryOffsetBounds(
            snapshots = emptyList(),
            granularity = InsightsTimeGranularity.WEEKLY,
            initialPeriodOffset = -2,
            now = nov20
        )
        assertEquals(-2, emptyAtPast.minOffset)
        assertEquals(0, emptyAtPast.maxOffset)
        assertEquals(3, emptyAtPast.pageCount)

        // 7. Future-dated snapshot clamps to 0 and invalid snapshots are ignored
        val futureAndInvalid = GasPriceResolver.resolveHistoryOffsetBounds(
            snapshots = listOf(
                snapshot("2020-01-01", 0.0),
                snapshot("2020-01-02", Double.NaN),
                snapshot("2026-12-10", 3.75)
            ),
            granularity = InsightsTimeGranularity.MONTHLY,
            initialPeriodOffset = 0,
            now = nov20
        )
        assertEquals(0, futureAndInvalid.minOffset)
        assertEquals(0, futureAndInvalid.maxOffset)
    }

    @Test
    fun buildPeriodHistoryForOffset_resolvesOffsetsAcrossGranularitiesAndEmptyGapWindows() {
        val zoneId = java.time.ZoneId.of("America/New_York")
        val nowMs = LocalDate.of(2026, 11, 20).atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
        val snapshots = listOf(
            snapshot("2025-11-10", 2.90),
            snapshot("2026-04-12", 3.05),
            snapshot("2026-09-15", 3.15),
            snapshot("2026-11-02", 3.35),
            snapshot("2026-11-18", 3.55)
        )

        // WEEKLY: offset 0 (Nov 16-22), -1 (Nov 9-15 empty gap), -2 (Nov 2-8)
        val week0 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.WEEKLY, 0, nowMs, zoneId)
        assertEquals("Nov 16 – Nov 22", week0.windowLabel)
        assertEquals(listOf("2026-11-18"), week0.points.map { it.dateIso })

        val weekMinus1 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.WEEKLY, -1, nowMs, zoneId)
        assertEquals("Nov 9 – Nov 15", weekMinus1.windowLabel)
        assertTrue(weekMinus1.points.isEmpty())
        assertEquals(7, weekMinus1.buckets.size)

        val weekMinus2 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.WEEKLY, -2, nowMs, zoneId)
        assertEquals("Nov 2 – Nov 8", weekMinus2.windowLabel)
        assertEquals(listOf("2026-11-02"), weekMinus2.points.map { it.dateIso })

        // MONTHLY: offset 0 (November), -1 (October empty gap), -2 (September)
        val month0 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.MONTHLY, 0, nowMs, zoneId)
        assertEquals("November", month0.windowLabel)
        assertEquals(listOf("2026-11-02", "2026-11-18"), month0.points.map { it.dateIso })

        val monthMinus1 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.MONTHLY, -1, nowMs, zoneId)
        assertEquals("October", monthMinus1.windowLabel)
        assertTrue(monthMinus1.points.isEmpty())

        val monthMinus2 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.MONTHLY, -2, nowMs, zoneId)
        assertEquals("September", monthMinus2.windowLabel)
        assertEquals(listOf("2026-09-15"), monthMinus2.points.map { it.dateIso })

        // THREE_MONTHS: offset 0 (Sep - Nov), -1 (Jun - Aug empty gap), -2 (Mar - May)
        val threeM0 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.THREE_MONTHS, 0, nowMs, zoneId)
        assertEquals("Sep – Nov", threeM0.windowLabel)
        assertEquals(listOf("2026-09-15", "2026-11-02", "2026-11-18"), threeM0.points.map { it.dateIso })

        val threeMMinus1 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.THREE_MONTHS, -1, nowMs, zoneId)
        assertEquals("Jun – Aug", threeMMinus1.windowLabel)
        assertTrue(threeMMinus1.points.isEmpty())

        val threeMMinus2 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.THREE_MONTHS, -2, nowMs, zoneId)
        assertEquals("Mar – May", threeMMinus2.windowLabel)
        assertEquals(listOf("2026-04-12"), threeMMinus2.points.map { it.dateIso })

        // YTD: offset 0 (2026), -1 (2025)
        val ytd0 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.YTD, 0, nowMs, zoneId)
        assertEquals("2026", ytd0.windowLabel)
        assertEquals(4, ytd0.points.size)

        val ytdMinus1 = GasPriceResolver.buildPeriodHistoryForOffset(snapshots, InsightsTimeGranularity.YTD, -1, nowMs, zoneId)
        assertEquals("2025", ytdMinus1.windowLabel)
        assertEquals(listOf("2025-11-10"), ytdMinus1.points.map { it.dateIso })
    }
}
