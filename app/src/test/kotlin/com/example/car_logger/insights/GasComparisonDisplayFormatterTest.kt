package com.example.car_logger.insights

import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.ui.screens.home.tabs.insights.GasComparisonDisplayFormatter
import org.junit.Assert.assertEquals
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
        // Single opponent row: 18dp all around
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
    fun multiOpponentCardFormatters_coverHeaderChipsCentsSoftBurstAndTracks() {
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
            "Ford Explorer 2.3L EcoBoost AWD",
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

        val (evMarker, oppFrac) = GasComparisonDisplayFormatter.computeProportionalTrackFractions(
            evCost = 20.0,
            opponentCosts = listOf(80.0, 40.0),
            opponentCost = 40.0
        )
        assertEquals(0.25f, evMarker!!, 0.001f)
        assertEquals(0.50f, oppFrac, 0.001f)

        val (noChargeMarker, noChargeOpp) = GasComparisonDisplayFormatter.computeProportionalTrackFractions(
            evCost = null,
            opponentCosts = listOf(40.0, 20.0),
            opponentCost = 40.0
        )
        assertEquals(null, noChargeMarker)
        assertEquals(1.0f, noChargeOpp, 0.001f)

        val (zeroMarker, zeroOpp) = GasComparisonDisplayFormatter.computeProportionalTrackFractions(
            evCost = 0.0,
            opponentCosts = listOf(0.0),
            opponentCost = 0.0
        )
        assertEquals(null, zeroMarker)
        assertEquals(0f, zeroOpp, 0.001f)
    }
}
