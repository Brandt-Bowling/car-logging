package com.example.car_logger.insights

import com.example.car_logger.data.insights.BreakEvenResult
import com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.GasComparisonHeroAnchor
import com.example.car_logger.data.insights.PhevEvaluationBreakdown
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.ui.screens.home.tabs.insights.GasComparisonDisplayFormatter
import com.example.car_logger.ui.screens.home.tabs.insights.GasComparisonDisplayMode
import com.example.car_logger.ui.screens.home.tabs.insights.SavingsDirection
import com.example.car_logger.ui.screens.home.tabs.insights.SoftBurstTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GasComparisonDisplayFormatterTest {

    @Test
    fun formatGasPriceSubtitle_returnsDefaultCustomAndOverrideSubtitles() {
        assertEquals(
            "Default rate",
            GasComparisonDisplayFormatter.formatGasPriceSubtitle(PreferencesManager.DEFAULT_GAS_PRICE)
        )
        assertEquals(
            "Custom rate",
            GasComparisonDisplayFormatter.formatGasPriceSubtitle(4.25f)
        )
        assertEquals(
            "Ohio · Week · Cached",
            GasComparisonDisplayFormatter.formatGasPriceSubtitle(
                gasPrice = PreferencesManager.DEFAULT_GAS_PRICE,
                overrideSubtitle = "Ohio · Week · Cached"
            )
        )
        assertEquals(
            "$4.25/gal",
            GasComparisonDisplayFormatter.formatGasPriceChipValue(4.25f)
        )
        assertEquals(
            "OH · Week · as of Nov 20",
            GasComparisonDisplayFormatter.formatLocalGasPriceChipSubtitle(
                areaLabel = "OH · Week",
                isStale = true,
                asOfDateIso = "2026-11-20"
            )
        )
        assertEquals(
            "OH · Month",
            GasComparisonDisplayFormatter.formatLocalGasPriceChipSubtitle(
                areaLabel = "OH · Month",
                isStale = false,
                asOfDateIso = "2026-11-20"
            )
        )
        assertEquals(
            "OH · YTD · as of Nov 20",
            GasComparisonDisplayFormatter.formatLocalGasPriceChipSubtitle(
                areaLabel = "OH · YTD",
                isStale = true,
                asOfDateIso = "2026-11-20"
            )
        )
        assertEquals(
            "Default · Week",
            GasComparisonDisplayFormatter.formatLocalGasPriceChipSubtitle(
                areaLabel = "Default · Week",
                isStale = false,
                asOfDateIso = null
            )
        )
        assertEquals(
            "Custom fixed",
            GasComparisonDisplayFormatter.formatLocalGasPriceChipSubtitle(
                areaLabel = "Custom fixed",
                isStale = false,
                asOfDateIso = null
            )
        )
    }

    @Test
    fun formatVehicleComparisonStrings_handlesPaidEvFreeWorkEvNoChargingEvAndIce() {
        val paidEv = VehicleGasComparisonItem(
            carId = "ev1",
            carName = "Model 3",
            isEv = true,
            miles = 307,
            comparisonVehicleLabel = "2022 Toyota RAV4",
            hasAssignedComparisonVehicle = true,
            effectiveBaselineMpg = 22.0f,
            gasEquivalentCost = 40.00,
            gasGallons = 13.95,
            chargingCost = 12.62,
            chargingKwh = 85.25,
            hasChargingData = true
        )
        assertEquals("$12.62", GasComparisonDisplayFormatter.formatActualChargingCost(paidEv))
        assertEquals("$40.00", GasComparisonDisplayFormatter.formatCurrency(paidEv.gasEquivalentCost))
        assertEquals("vs. 2022 Toyota RAV4 · 22 MPG", GasComparisonDisplayFormatter.formatAllVehiclesComparisonLabel(paidEv))
        assertEquals("85.3 kWh", GasComparisonDisplayFormatter.formatSingleVehicleChargingSubtitle(paidEv))
        assertEquals("14.0 gal · 22 MPG", GasComparisonDisplayFormatter.formatSingleVehicleComparisonSubtitle(paidEv))

        val freeWorkEv = paidEv.copy(
            carId = "ev_work",
            chargingCost = 0.0,
            chargingKwh = 35.0,
            hasChargingData = true,
            hasAssignedComparisonVehicle = false,
            comparisonVehicleLabel = "28 MPG fallback",
            effectiveBaselineMpg = 28.0f
        )
        assertEquals("$0.00", GasComparisonDisplayFormatter.formatActualChargingCost(freeWorkEv))
        assertEquals("vs. 28 MPG fallback", GasComparisonDisplayFormatter.formatAllVehiclesComparisonLabel(freeWorkEv))
        assertEquals("35.0 kWh", GasComparisonDisplayFormatter.formatSingleVehicleChargingSubtitle(freeWorkEv))

        val noChargeEv = paidEv.copy(
            carId = "ev_empty",
            chargingCost = null,
            chargingKwh = 0.0,
            hasChargingData = false
        )
        assertEquals("—", GasComparisonDisplayFormatter.formatActualChargingCost(noChargeEv))
        assertEquals("No charging logged", GasComparisonDisplayFormatter.formatSingleVehicleChargingSubtitle(noChargeEv))

        val iceCar = paidEv.copy(
            carId = "ice1",
            carName = "Civic",
            isEv = false,
            comparisonVehicleLabel = "2020 Honda Civic",
            effectiveBaselineMpg = 32.5f,
            gasGallons = 10.0,
            chargingCost = null,
            chargingKwh = 0.0,
            hasChargingData = false
        )
        assertEquals("—", GasComparisonDisplayFormatter.formatActualChargingCost(iceCar))
        assertEquals("ICE · fuel not tracked", GasComparisonDisplayFormatter.formatSingleVehicleChargingSubtitle(iceCar))
        assertEquals("10.0 gal · 32.5 MPG", GasComparisonDisplayFormatter.formatSingleVehicleComparisonSubtitle(iceCar))
    }

    @Test
    fun formatWinterDisplayStrings_coverVehicleSuffixesAndPercentFormatting() {
        assertEquals("20%", GasComparisonDisplayFormatter.formatWinterLossPercent(20.0f))
        assertEquals("12%", GasComparisonDisplayFormatter.formatWinterLossPercent(12.4f))
        assertEquals("13%", GasComparisonDisplayFormatter.formatWinterLossPercent(12.6f))

        val hybridWinterItem = VehicleGasComparisonItem(
            carId = "ev1",
            carName = "Blazer EV",
            isEv = true,
            miles = 312,
            comparisonVehicleLabel = "2025 Ford Escape HEV FWD",
            hasAssignedComparisonVehicle = true,
            effectiveBaselineMpg = 31.2f,
            gasEquivalentCost = 36.00,
            gasGallons = 10.0,
            chargingCost = 9.20,
            chargingKwh = 60.0,
            hasChargingData = true,
            ratedBaselineMpg = 39.0f,
            comparisonPowertrain = ComparisonPowertrain.HYBRID,
            winterMpgLossPct = 20.0f
        )
        assertEquals(
            "vs. 2025 Ford Escape HEV FWD · 31.2 MPG (-20%)",
            GasComparisonDisplayFormatter.formatAllVehiclesComparisonLabel(hybridWinterItem)
        )
        assertEquals(
            "10.0 gal · 31.2 MPG (-20%)",
            GasComparisonDisplayFormatter.formatSingleVehicleComparisonSubtitle(hybridWinterItem)
        )

        val unadjustedItem = hybridWinterItem.copy(
            miles = 390,
            effectiveBaselineMpg = 39.0f,
            winterMpgLossPct = 0f
        )
        assertEquals(
            "vs. 2025 Ford Escape HEV FWD · 39 MPG",
            GasComparisonDisplayFormatter.formatAllVehiclesComparisonLabel(unadjustedItem)
        )
        assertEquals(
            "10.0 gal · 39 MPG",
            GasComparisonDisplayFormatter.formatSingleVehicleComparisonSubtitle(unadjustedItem)
        )
    }

    @Test
    fun segmentedCornersAndSplitPillMorph_matchExpressiveSpec() {
        // Single benchmark row: 18dp all around
        assertEquals(18f to 18f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 0, totalCount = 1, isPressed = false))

        // Three rows: 18/4, 4/4, 4/18 unpressed; morphs toward 18/18 when pressed
        assertEquals(18f to 4f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 0, totalCount = 3, isPressed = false))
        assertEquals(4f to 4f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 1, totalCount = 3, isPressed = false))
        assertEquals(4f to 18f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 2, totalCount = 3, isPressed = false))
        assertEquals(18f to 18f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 1, totalCount = 3, isPressed = true))

        // Split pill inner seam: 4dp unpressed -> 16dp pressed
        assertEquals(4f, GasComparisonDisplayFormatter.splitPillInnerRadiusDp(isPressed = false))
        assertEquals(16f, GasComparisonDisplayFormatter.splitPillInnerRadiusDp(isPressed = true))

        // Vehicle accent slot matches car1Id -> 0 (primary), car2Id -> 1 (tertiary), 3rd -> 2 (secondary)
        assertEquals(0, GasComparisonDisplayFormatter.resolveVehicleAccentSlot("c1", index = 0, car1Id = "c1", car2Id = "c2"))
        assertEquals(1, GasComparisonDisplayFormatter.resolveVehicleAccentSlot("c2", index = 0, car1Id = "c1", car2Id = "c2"))
        assertEquals(2, GasComparisonDisplayFormatter.resolveVehicleAccentSlot("c3", index = 2, car1Id = "c1", car2Id = "c2"))
    }

    @Test
    fun multiBenchmarkCardFormatters_coverHeaderChipsCentsSoftBurstAndTracks() {
        assertEquals("$3.65", GasComparisonDisplayFormatter.formatCompactGasPriceChip(3.65f))
        assertEquals("MI", GasComparisonDisplayFormatter.formatWinterChipLabel("mi"))
        assertEquals("OH", GasComparisonDisplayFormatter.formatWinterChipLabel(" OH "))
        assertEquals("STD", GasComparisonDisplayFormatter.formatWinterChipLabel(null))
        assertEquals("STD", GasComparisonDisplayFormatter.formatWinterChipLabel("invalid"))

        assertEquals("—", GasComparisonDisplayFormatter.formatCentsPerMile(null))
        assertEquals("4.1¢/mi", GasComparisonDisplayFormatter.formatCentsPerMile(0.041))
        assertEquals("14¢/mi", GasComparisonDisplayFormatter.formatCentsPerMile(0.142))

        assertEquals("ICE", GasComparisonDisplayFormatter.formatPowertrainBadge(ComparisonPowertrain.GAS))
        assertEquals("HEV", GasComparisonDisplayFormatter.formatPowertrainBadge(ComparisonPowertrain.HYBRID))

        assertEquals(
            "2025 Ford Explorer",
            GasComparisonDisplayFormatter.formatShortBenchmarkName("2025 Ford Explorer 2.3L EcoBoost AWD")
        )
        assertEquals(
            "My Commuter",
            GasComparisonDisplayFormatter.formatShortBenchmarkName("My Commuter")
        )

        assertEquals(
            "—" to "No charge",
            GasComparisonDisplayFormatter.formatSoftBurstSavings(null)
        )
        assertEquals(
            "+$244" to "max",
            GasComparisonDisplayFormatter.formatSoftBurstSavings(244.4)
        )
        assertEquals(
            "+$6.40" to "max",
            GasComparisonDisplayFormatter.formatSoftBurstSavings(6.4)
        )
        assertEquals(
            "-$18" to "over",
            GasComparisonDisplayFormatter.formatSoftBurstSavings(-18.2)
        )
        assertEquals(
            "-$4.50" to "over",
            GasComparisonDisplayFormatter.formatSoftBurstSavings(-4.5)
        )

        val (evMarker, benchmarkFrac) = GasComparisonDisplayFormatter.computeProportionalTrackFractions(
            evCost = 20.0,
            benchmarkCosts = listOf(80.0, 40.0),
            benchmarkCost = 40.0
        )
        assertEquals(0.25f, evMarker!!, 0.001f)
        assertEquals(0.50f, benchmarkFrac, 0.001f)

        val (noChargeMarker, noChargeBenchmark) = GasComparisonDisplayFormatter.computeProportionalTrackFractions(
            evCost = null,
            benchmarkCosts = listOf(40.0, 20.0),
            benchmarkCost = 40.0
        )
        assertEquals(null, noChargeMarker)
        assertEquals(1.0f, noChargeBenchmark, 0.001f)

        val (zeroMarker, zeroBenchmarkFrac) = GasComparisonDisplayFormatter.computeProportionalTrackFractions(
            evCost = 0.0,
            benchmarkCosts = listOf(0.0),
            benchmarkCost = 0.0
        )
        assertEquals(null, zeroMarker)
        assertEquals(0f, zeroBenchmarkFrac, 0.001f)
    }

    @Test
    fun expandedDrawerFormatters_coverBreakEvenGallonsRelativeSavingsAndWinterCaption() {
        assertEquals(
            "$0.94/gal",
            GasComparisonDisplayFormatter.formatBreakEven(BreakEvenResult.Price(0.944))
        )
        assertEquals(
            "—",
            GasComparisonDisplayFormatter.formatBreakEven(BreakEvenResult.NoCharging)
        )
        assertEquals(
            "EV only",
            GasComparisonDisplayFormatter.formatBreakEven(BreakEvenResult.EvOnly)
        )
        assertEquals(
            "Always EV",
            GasComparisonDisplayFormatter.formatBreakEven(BreakEvenResult.AlwaysEv)
        )

        assertEquals("24.3 gal", GasComparisonDisplayFormatter.formatGallonsSaved(24.34))
        assertEquals("0.0 gal", GasComparisonDisplayFormatter.formatGallonsSaved(0.0))
        assertEquals("—", GasComparisonDisplayFormatter.formatGallonsSaved(Double.NaN))
        assertEquals("—", GasComparisonDisplayFormatter.formatGallonsSaved(-1.0))

        // Positive savings (EV cheaper than benchmark)
        val positiveSavings = GasComparisonDisplayFormatter.formatRelativeSavings(
            evChargingCost = 22.94,
            benchmarkCost = 88.71
        )
        assertEquals("74% less", positiveSavings.label)
        assertEquals(SavingsDirection.SAVINGS, positiveSavings.direction)

        // Negative savings (EV costs more than benchmark)
        val overpay = GasComparisonDisplayFormatter.formatRelativeSavings(
            evChargingCost = 48.00,
            benchmarkCost = 40.00
        )
        assertEquals("20% more", overpay.label)
        assertEquals(SavingsDirection.OVERPAY, overpay.direction)

        // Exact tie and near-tie rounding to 0%
        val exactTie = GasComparisonDisplayFormatter.formatRelativeSavings(
            evChargingCost = 40.00,
            benchmarkCost = 40.00
        )
        assertEquals("Tie (0%)", exactTie.label)
        assertEquals(SavingsDirection.TIE, exactTie.direction)
        val nearTie = GasComparisonDisplayFormatter.formatRelativeSavings(
            evChargingCost = 40.00,
            benchmarkCost = 40.10
        )
        assertEquals("Tie (0%)", nearTie.label)
        assertEquals(SavingsDirection.TIE, nearTie.direction)

        // Unavailable when no charging or zero benchmark cost
        val noCharge = GasComparisonDisplayFormatter.formatRelativeSavings(
            evChargingCost = null,
            benchmarkCost = 40.00
        )
        assertEquals("—", noCharge.label)
        assertEquals(SavingsDirection.UNAVAILABLE, noCharge.direction)
        val freeEvCost = GasComparisonDisplayFormatter.formatRelativeSavings(
            evChargingCost = 0.0,
            benchmarkCost = 40.00
        )
        assertEquals("100% less", freeEvCost.label)
        assertEquals(SavingsDirection.SAVINGS, freeEvCost.direction)
        val zeroBenchmark = GasComparisonDisplayFormatter.formatRelativeSavings(
            evChargingCost = 12.00,
            benchmarkCost = 0.0
        )
        assertEquals("—", zeroBenchmark.label)
        assertEquals(SavingsDirection.UNAVAILABLE, zeroBenchmark.direction)

        // Winter summary caption
        val winterEval = ComparisonBenchmarkEvaluation(
            benchmark = ComparisonBenchmark(
                id = "b_ice",
                carId = "ev1",
                sortOrder = 0,
                name = "Ford Explorer 2.3L EcoBoost AWD",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.GAS,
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
        )
        assertEquals(
            "Winter: 23 → 20.2 MPG (-12%) · MI · Cold winter",
            GasComparisonDisplayFormatter.formatWinterSummaryCaption(winterEval, "MI · Cold winter")
        )
        assertEquals(
            "Winter: 23 → 20.2 MPG (-12%)",
            GasComparisonDisplayFormatter.formatWinterSummaryCaption(winterEval, null)
        )
        assertEquals(
            "Flat EPA rated MPG",
            GasComparisonDisplayFormatter.formatWinterSummaryCaption(
                winterEval.copy(isWinterAdjusted = false, winterMpgLossPct = 0f, effectiveMpg = 23f),
                "MI · Cold winter"
            )
        )

        // Expanded corner morph on middle row
        assertEquals(
            18f to 18f,
            GasComparisonDisplayFormatter.segmentedCornerRadiiDp(
                index = 1,
                totalCount = 3,
                isPressed = false,
                isExpanded = true
            )
        )
    }

    @Test
    fun resolveSoftBurstBadge_switchesToExpandedBenchmarkAndFallsBackToMax() {
        val iceEval = ComparisonBenchmarkEvaluation(
            benchmark = ComparisonBenchmark(
                id = "b_ice",
                carId = "ev1",
                sortOrder = 0,
                name = "Ford Explorer AWD",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.GAS,
                ratedMpg = 23f
            ),
            displayLabel = "2025 Ford Explorer AWD",
            effectiveMpg = 23f,
            ratedMpg = 23f,
            winterMpgLossPct = 0f,
            isWinterAdjusted = false,
            gasEquivalentCost = 266.94,
            gasGallons = 73.1,
            costPerMileDollars = 0.20,
            netFuelSavings = 244.0
        )
        val hevEval = ComparisonBenchmarkEvaluation(
            benchmark = ComparisonBenchmark(
                id = "b_hev",
                carId = "ev1",
                sortOrder = 1,
                name = "Toyota RAV4 Hybrid AWD",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.HYBRID,
                ratedMpg = 40f
            ),
            displayLabel = "2025 Toyota RAV4 Hybrid AWD",
            effectiveMpg = 40f,
            ratedMpg = 40f,
            winterMpgLossPct = 0f,
            isWinterAdjusted = false,
            gasEquivalentCost = 88.0,
            gasGallons = 24.1,
            costPerMileDollars = 0.10,
            netFuelSavings = 65.0
        )
        val anchor = GasComparisonHeroAnchor(
            title = "Model 3",
            miles = 500,
            chargingCost = 22.94,
            chargingKwh = 155.0,
            costPerMileDollars = 0.046,
            milesPerKwh = 3.2,
            hasChargingData = true,
            isFleetScope = false,
            maxNetFuelSavings = 244.0,
            maxSavingsBenchmarkId = "b_ice"
        )

        // Collapsed -> lineup max
        val collapsed = GasComparisonDisplayFormatter.resolveSoftBurstBadge(
            anchor = anchor,
            evaluations = listOf(iceEval, hevEval),
            expandedBenchmarkId = null
        )
        assertEquals("+$244", collapsed.valueText)
        assertEquals("max", collapsed.subtitleText)
        assertEquals(SoftBurstTone.SAVINGS, collapsed.tone)

        // Expanded HEV -> vs HEV
        val expandedHev = GasComparisonDisplayFormatter.resolveSoftBurstBadge(
            anchor = anchor,
            evaluations = listOf(iceEval, hevEval),
            expandedBenchmarkId = "b_hev"
        )
        assertEquals("+$65", expandedHev.valueText)
        assertEquals("vs HEV", expandedHev.subtitleText)
        assertEquals(SoftBurstTone.SAVINGS, expandedHev.tone)

        // Unknown expanded id -> fallback to lineup max
        val missingId = GasComparisonDisplayFormatter.resolveSoftBurstBadge(
            anchor = anchor,
            evaluations = listOf(iceEval, hevEval),
            expandedBenchmarkId = "deleted_id"
        )
        assertEquals("+$244", missingId.valueText)
        assertEquals("max", missingId.subtitleText)

        // Negative delta when expanded -> overpay tone with vs HEV
        val negativeHev = hevEval.copy(netFuelSavings = -18.2)
        val expandedNeg = GasComparisonDisplayFormatter.resolveSoftBurstBadge(
            anchor = anchor.copy(maxNetFuelSavings = -8.0),
            evaluations = listOf(iceEval.copy(netFuelSavings = -8.0), negativeHev),
            expandedBenchmarkId = "b_hev"
        )
        assertEquals("-$18", expandedNeg.valueText)
        assertEquals("vs HEV", expandedNeg.subtitleText)
        assertEquals(SoftBurstTone.OVERPAY, expandedNeg.tone)

        // No charging logged when expanded -> neutral "—" with vs ICE
        val expandedNoCharge = GasComparisonDisplayFormatter.resolveSoftBurstBadge(
            anchor = anchor.copy(hasChargingData = false, chargingCost = null, maxNetFuelSavings = null),
            evaluations = listOf(iceEval.copy(netFuelSavings = null), hevEval.copy(netFuelSavings = null)),
            expandedBenchmarkId = "b_ice"
        )
        assertEquals("—", expandedNoCharge.valueText)
        assertEquals("vs ICE", expandedNoCharge.subtitleText)
        assertEquals(SoftBurstTone.NEUTRAL, expandedNoCharge.tone)

        // Collapsed with no charging -> neutral "—" / "No charge"
        val collapsedNoCharge = GasComparisonDisplayFormatter.resolveSoftBurstBadge(
            anchor = anchor.copy(hasChargingData = false, chargingCost = null, maxNetFuelSavings = null),
            evaluations = listOf(iceEval.copy(netFuelSavings = null)),
            expandedBenchmarkId = null
        )
        assertEquals("—", collapsedNoCharge.valueText)
        assertEquals("No charge", collapsedNoCharge.subtitleText)
        assertEquals(SoftBurstTone.NEUTRAL, collapsedNoCharge.tone)
    }

    @Test
    fun resolveSoftBurstBadge_usesLiveEvaluationsMaxInsteadOfStaleAnchorMax() {
        val evalA = ComparisonBenchmarkEvaluation(
            benchmark = ComparisonBenchmark(
                id = "b_phev",
                carId = "ev1",
                sortOrder = 0,
                name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.PHEV,
                ratedMpg = 38f,
                electricMiPerKwh = 2.7f,
                evMileSharePct = 80
            ),
            displayLabel = "2025 Toyota RAV4 Plug-in Hybrid PHEV AWD",
            effectiveMpg = 38f,
            ratedMpg = 38f,
            winterMpgLossPct = 0f,
            isWinterAdjusted = false,
            gasEquivalentCost = 50.0,
            gasGallons = 3.0,
            costPerMileDollars = 0.10,
            netFuelSavings = 40.0
        )
        val evalB = evalA.copy(
            benchmark = evalA.benchmark.copy(id = "b_hev", powertrain = ComparisonPowertrain.HYBRID),
            netFuelSavings = 20.0
        )
        val staleAnchor = GasComparisonHeroAnchor(
            title = "Model 3",
            miles = 500,
            chargingCost = 10.0,
            chargingKwh = 60.0,
            costPerMileDollars = 0.02,
            milesPerKwh = 8.3,
            hasChargingData = true,
            isFleetScope = false,
            maxNetFuelSavings = 100.0,
            maxSavingsBenchmarkId = "b_phev"
        )

        val badge = GasComparisonDisplayFormatter.resolveSoftBurstBadge(
            anchor = staleAnchor,
            evaluations = listOf(evalA, evalB),
            expandedBenchmarkId = null
        )
        assertEquals("+$40", badge.valueText)
        assertEquals("max", badge.subtitleText)
        assertEquals(SoftBurstTone.SAVINGS, badge.tone)

        // Falls back to anchor max only when evaluations list is empty.
        val emptyFallback = GasComparisonDisplayFormatter.resolveSoftBurstBadge(
            anchor = staleAnchor,
            evaluations = emptyList(),
            expandedBenchmarkId = null
        )
        assertEquals("+$100", emptyFallback.valueText)
    }

    @Test
    fun negativeDeltaTrackCostsAndSubtitleHelpers_formatConsistently() {
        assertNull(
            GasComparisonDisplayFormatter.formatNegativeSavingsDelta(
                netSavings = 0.0,
                evChargingCost = 40.0,
                benchmarkCost = 40.0
            )
        )
        assertNull(
            GasComparisonDisplayFormatter.formatNegativeSavingsDelta(
                netSavings = 12.0,
                evChargingCost = 28.0,
                benchmarkCost = 40.0
            )
        )
        assertEquals(
            "-$8.00 · 20% more",
            GasComparisonDisplayFormatter.formatNegativeSavingsDelta(
                netSavings = -8.0,
                evChargingCost = 48.0,
                benchmarkCost = 40.0
            )
        )
        assertEquals(
            "-$10",
            GasComparisonDisplayFormatter.formatNegativeSavingsDelta(
                netSavings = -10.0,
                evChargingCost = 10.0,
                benchmarkCost = 0.0
            )
        )

        val phevEval = ComparisonBenchmarkEvaluation(
            benchmark = ComparisonBenchmark(
                id = "b_phev",
                carId = "ev1",
                sortOrder = 0,
                name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.PHEV,
                ratedMpg = 38f,
                electricMiPerKwh = 2.7f,
                evMileSharePct = 65
            ),
            displayLabel = "2025 Toyota RAV4 Plug-in Hybrid PHEV AWD",
            effectiveMpg = 30.4f,
            ratedMpg = 38f,
            winterMpgLossPct = 20f,
            isWinterAdjusted = true,
            gasEquivalentCost = 50.0,
            gasGallons = 4.0,
            costPerMileDollars = 0.25,
            netFuelSavings = 30.0,
            phevBreakdown = PhevEvaluationBreakdown(
                electricCost = 20.0,
                gasCost = 30.0,
                effectiveElectricMiPerKwh = 2.3f,
                evMileSharePct = 65
            )
        )
        assertEquals("30.4 MPG (-20%) · 65% EV", GasComparisonDisplayFormatter.formatBenchmarkMpgSubtitle(phevEval))
        assertEquals(50.0, GasComparisonDisplayFormatter.resolveTrackCost(phevEval, GasComparisonDisplayMode.TOTAL_COST), 0.001)
        assertEquals(0.25, GasComparisonDisplayFormatter.resolveTrackCost(phevEval, GasComparisonDisplayMode.COST_PER_MILE), 0.001)
        assertEquals(20.0 to 30.0, GasComparisonDisplayFormatter.resolvePhevTrackCosts(phevEval, GasComparisonDisplayMode.TOTAL_COST, 200))
        val perMileSplit = GasComparisonDisplayFormatter.resolvePhevTrackCosts(phevEval, GasComparisonDisplayMode.COST_PER_MILE, 200)!!
        assertEquals(0.10, perMileSplit.first, 0.001)
        assertEquals(0.15, perMileSplit.second, 0.001)
        assertEquals(0.0 to 0.0, GasComparisonDisplayFormatter.resolvePhevTrackCosts(phevEval, GasComparisonDisplayMode.COST_PER_MILE, 0))
        assertNull(
            GasComparisonDisplayFormatter.resolvePhevTrackCosts(
                phevEval.copy(benchmark = phevEval.benchmark.copy(powertrain = ComparisonPowertrain.GAS), phevBreakdown = null),
                GasComparisonDisplayMode.TOTAL_COST,
                200
            )
        )
    }

    @Test
    fun phevFormattersAndDualTrack_coverBadgeSplitSliderSnapAndSoftBurst() {
        assertEquals("PHEV", GasComparisonDisplayFormatter.formatPowertrainBadge(ComparisonPowertrain.PHEV))
        assertEquals("$12.34 elec + $23.45 gas", GasComparisonDisplayFormatter.formatPhevSplitSummary(12.34, 23.45))

        assertEquals(
            "38 MPG · 65% EV",
            GasComparisonDisplayFormatter.formatPhevSubtitle(
                effectiveMpg = 38f,
                evMileSharePct = 65,
                isWinterAdjusted = false,
                winterLossPct = 0f
            )
        )
        assertEquals(
            "30.4 MPG (-20%) · 65% EV",
            GasComparisonDisplayFormatter.formatPhevSubtitle(
                effectiveMpg = 30.4f,
                evMileSharePct = 65,
                isWinterAdjusted = true,
                winterLossPct = 20f
            )
        )

        assertEquals(0, GasComparisonDisplayFormatter.snapEvSharePct(-3f))
        assertEquals(65, GasComparisonDisplayFormatter.snapEvSharePct(63.2f))
        assertEquals(70, GasComparisonDisplayFormatter.snapEvSharePct(67.8f))
        assertEquals(100, GasComparisonDisplayFormatter.snapEvSharePct(104f))

        // Normal dual-color split: max = 100.0 (ICE), EV marker = 20.0, PHEV elec = 15.0, gas = 25.0
        val dual = GasComparisonDisplayFormatter.computeDualTrackFractions(
            evCost = 20.0,
            benchmarkCosts = listOf(100.0, 50.0, 40.0),
            phevElectricCost = 15.0,
            phevGasCost = 25.0
        )
        assertEquals(0.20f, dual.evMarkerFraction!!, 0.001f)
        assertEquals(0.15f, dual.electricFraction, 0.001f)
        assertEquals(0.25f, dual.gasFraction, 0.001f)

        // 100% EV PHEV
        val allEvDual = GasComparisonDisplayFormatter.computeDualTrackFractions(
            evCost = 20.0,
            benchmarkCosts = listOf(50.0, 30.0),
            phevElectricCost = 30.0,
            phevGasCost = 0.0
        )
        assertEquals(0.40f, allEvDual.evMarkerFraction!!, 0.001f)
        assertEquals(0.60f, allEvDual.electricFraction, 0.001f)
        assertEquals(0.0f, allEvDual.gasFraction, 0.001f)

        // 0% EV PHEV with no charging logged
        val allGasNoCharge = GasComparisonDisplayFormatter.computeDualTrackFractions(
            evCost = null,
            benchmarkCosts = listOf(80.0),
            phevElectricCost = 0.0,
            phevGasCost = 80.0
        )
        assertEquals(null, allGasNoCharge.evMarkerFraction)
        assertEquals(0.0f, allGasNoCharge.electricFraction, 0.001f)
        assertEquals(1.0f, allGasNoCharge.gasFraction, 0.001f)

        // All zero defensive
        val zeroDual = GasComparisonDisplayFormatter.computeDualTrackFractions(
            evCost = 0.0,
            benchmarkCosts = listOf(0.0),
            phevElectricCost = 0.0,
            phevGasCost = 0.0
        )
        assertEquals(null, zeroDual.evMarkerFraction)
        assertEquals(0f, zeroDual.electricFraction, 0.001f)
        assertEquals(0f, zeroDual.gasFraction, 0.001f)

        // SoftBurst expanded on PHEV shows "vs PHEV"
        val phevEval = ComparisonBenchmarkEvaluation(
            benchmark = ComparisonBenchmark(
                id = "b_phev",
                carId = "ev1",
                sortOrder = 2,
                name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.PHEV,
                ratedMpg = 38f,
                electricMiPerKwh = 2.7f,
                evMileSharePct = 65
            ),
            displayLabel = "2025 Toyota RAV4 Plug-in Hybrid PHEV AWD",
            effectiveMpg = 30.4f,
            ratedMpg = 38f,
            winterMpgLossPct = 20f,
            isWinterAdjusted = true,
            gasEquivalentCost = 70.94,
            gasGallons = 6.4,
            costPerMileDollars = 70.94 / 559.0,
            netFuelSavings = 48.0,
            phevBreakdown = PhevEvaluationBreakdown(
                electricCost = 22.94,
                gasCost = 48.00,
                effectiveElectricMiPerKwh = 2.3f,
                evMileSharePct = 65
            )
        )
        assertEquals(
            "Winter: 38 → 30.4 MPG (-20%) · 2.3 mi/kWh · MI · Cold winter",
            GasComparisonDisplayFormatter.formatWinterSummaryCaption(phevEval, "MI · Cold winter")
        )
        val anchor = GasComparisonHeroAnchor(
            title = "Model 3",
            miles = 559,
            chargingCost = 22.94,
            chargingKwh = 155.0,
            costPerMileDollars = 22.94 / 559.0,
            milesPerKwh = 3.6,
            hasChargingData = true,
            isFleetScope = false,
            maxNetFuelSavings = 84.0,
            maxSavingsBenchmarkId = "b_ice"
        )
        val burst = GasComparisonDisplayFormatter.resolveSoftBurstBadge(
            anchor = anchor,
            evaluations = listOf(phevEval),
            expandedBenchmarkId = "b_phev"
        )
        assertEquals("+$48", burst.valueText)
        assertEquals("vs PHEV", burst.subtitleText)
        assertEquals(SoftBurstTone.SAVINGS, burst.tone)
        assertEquals("Net fuel savings +$48 vs 2025 Toyota RAV4 Plug-in Hybrid", burst.contentDescription)
    }

    @Test
    fun formatShortBenchmarkName_keepsYearMakeModelAndStripsSpecs() {
        val cases = listOf(
            // Engine displacement + trim/drivetrain stripping
            "2025 Ford Explorer 2.3L EcoBoost AWD" to "2025 Ford Explorer",
            "2025 Chevrolet Silverado 1500 5.3L V8 4WD" to "2025 Chevrolet Silverado 1500",
            "2025 Ford F-150 3.5L PowerBoost Hybrid 4WD" to "2025 Ford F-150",
            "2025 Honda Civic 1.5L Turbo Sedan" to "2025 Honda Civic",
            "2025 Subaru Outback 2.4L Turbo XT AWD" to "2025 Subaru Outback",
            // Hybrid / PHEV / body-style / BMW / Lexus trims
            "2025 Toyota RAV4 Hybrid AWD" to "2025 Toyota RAV4 Hybrid",
            "2025 Toyota RAV4 Plug-in Hybrid PHEV AWD" to "2025 Toyota RAV4 Plug-in Hybrid",
            "2025 Ford Escape HEV FWD" to "2025 Ford Escape",
            "2025 Ford Escape FWD HEV" to "2025 Ford Escape",
            "2025 Toyota RAV4 AWD Hybrid" to "2025 Toyota RAV4 Hybrid",
            "2025 Toyota Camry Hybrid LE FWD" to "2025 Toyota Camry Hybrid",
            "2025 Jeep Wrangler 4xe PHEV 4WD" to "2025 Jeep Wrangler 4xe",
            "2025 BMW X3 xDrive30i AWD" to "2025 BMW X3",
            "2025 BMW 330i Sedan" to "2025 BMW 330i",
            "2025 Lexus ES 300h Hybrid" to "2025 Lexus ES 300h",
            "2025 Lexus NX 350h Hybrid AWD" to "2025 Lexus NX 350h",
            // Yearless Quick Add labels
            "Honda Odyssey 3.5L V6 FWD" to "Honda Odyssey",
            "Toyota Prius FWD" to "Toyota Prius",
            // Custom & edge cases preserved
            "My Commuter" to "My Commuter",
            "2022 BMW 330i" to "2022 BMW 330i",
            "2025 Lexus LS 500" to "2025 Lexus LS 500",
            "2025 2.0L" to "2025 2.0L",
            "28 MPG fallback" to "28 MPG fallback",
            "   " to ""
        )
        cases.forEach { (input, expected) ->
            assertEquals("input='$input'", expected, GasComparisonDisplayFormatter.formatShortBenchmarkName(input))
            assertEquals("model input='$input'", expected, ComparisonBenchmark.formatShortDisplayName(input))
        }

        val benchmark = ComparisonBenchmark(
            id = "b_short",
            carId = "car-1",
            sortOrder = 0,
            name = "Ford Explorer 2.3L EcoBoost AWD",
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.GAS,
            ratedMpg = 23f
        )
        assertEquals("2025 Ford Explorer 2.3L EcoBoost AWD", benchmark.displayName)
        assertEquals("2025 Ford Explorer", benchmark.shortDisplayName)
    }
}
