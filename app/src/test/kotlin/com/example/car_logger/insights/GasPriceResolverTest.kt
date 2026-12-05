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
}
