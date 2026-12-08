package com.example.car_logger.insights

import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.GasComparisonData
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.data.insights.WinterClimateTier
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
    fun formatWinterDisplayStrings_coverEnabledDisabledActiveStatesAndVehicleSuffixes() {
        assertEquals("28%", GasComparisonDisplayFormatter.formatWinterLossPercent(28.0f))
        assertEquals("12%", GasComparisonDisplayFormatter.formatWinterLossPercent(12.4f))
        assertEquals("13%", GasComparisonDisplayFormatter.formatWinterLossPercent(12.6f))

        val hybridWinterItem = VehicleGasComparisonItem(
            carId = "ev1",
            carName = "Blazer EV",
            isEv = true,
            miles = 281,
            comparisonVehicleLabel = "2025 Ford Escape HEV FWD",
            hasAssignedComparisonVehicle = true,
            effectiveBaselineMpg = 28.1f,
            gasEquivalentCost = 36.00,
            gasGallons = 10.0,
            chargingCost = 9.20,
            chargingKwh = 60.0,
            hasChargingData = true,
            ratedBaselineMpg = 39.0f,
            comparisonPowertrain = ComparisonPowertrain.HYBRID,
            winterMpgLossPct = 28.0f
        )
        assertEquals(
            "vs. 2025 Ford Escape HEV FWD · 28.1 MPG (-28%)",
            GasComparisonDisplayFormatter.formatAllVehiclesComparisonLabel(hybridWinterItem)
        )
        assertEquals(
            "10.0 gal · 28.1 MPG (-28%)",
            GasComparisonDisplayFormatter.formatSingleVehicleComparisonSubtitle(hybridWinterItem)
        )

        val activeComparison = GasComparisonData(
            totalCost = 57.60,
            totalGallons = 16.0,
            co2Lbs = 314,
            car1Cost = 36.00,
            car1Gallons = 10.0,
            car2Cost = 21.60,
            car2Gallons = 6.0,
            winterAdjustmentEnabled = true,
            isWinterAdjustmentActive = true,
            winterClimateLabel = "MI · Cold winter",
            averageWinterLossPct = 22.0f,
            vehicleItems = listOf(hybridWinterItem)
        )
        assertEquals("Winter MPG active", GasComparisonDisplayFormatter.formatWinterChipTitle(activeComparison))
        assertEquals(
            "Hybrid · -28% · MI · Cold winter",
            GasComparisonDisplayFormatter.formatWinterChipSubtitle(activeComparison, hybridWinterItem)
        )
        assertEquals(
            "MI · Cold winter · -22% avg",
            GasComparisonDisplayFormatter.formatWinterChipSubtitle(activeComparison, null)
        )

        val disabledComparison = activeComparison.copy(
            winterAdjustmentEnabled = false,
            isWinterAdjustmentActive = false
        )
        assertEquals("Winter MPG", GasComparisonDisplayFormatter.formatWinterChipTitle(disabledComparison))
        assertEquals(
            "Off · Using rated EPA MPG",
            GasComparisonDisplayFormatter.formatWinterChipSubtitle(disabledComparison, hybridWinterItem)
        )

        val tropicalComparison = activeComparison.copy(
            winterAdjustmentEnabled = true,
            isWinterAdjustmentActive = false,
            winterClimateLabel = "FL · No winter",
            winterClimateTier = WinterClimateTier.TROPICAL,
            averageWinterLossPct = 0f
        )
        assertEquals(
            "FL · No winter · 0% adjustment",
            GasComparisonDisplayFormatter.formatWinterChipSubtitle(tropicalComparison, null)
        )

        val summerComparison = activeComparison.copy(
            winterAdjustmentEnabled = true,
            isWinterAdjustmentActive = false,
            winterClimateLabel = "MI · Cold winter",
            averageWinterLossPct = 0f
        )
        assertEquals(
            "Auto (Nov–Mar) · 0% this period",
            GasComparisonDisplayFormatter.formatWinterChipSubtitle(summerComparison, null)
        )

        val customZeroSingle = activeComparison.copy(
            winterAdjustmentEnabled = true,
            isWinterAdjustmentActive = false,
            winterClimateLabel = "MI · Cold winter",
            winterClimateTier = WinterClimateTier.SEVERE,
            averageWinterLossPct = 0f,
            vehicleItems = listOf(hybridWinterItem.copy(customWinterLossPct = 0f, winterMpgLossPct = 0f))
        )
        assertEquals(
            "Custom 0% override · Using rated MPG",
            GasComparisonDisplayFormatter.formatWinterChipSubtitle(
                customZeroSingle,
                customZeroSingle.vehicleItems.single()
            )
        )

        val customZeroFleet = customZeroSingle.copy(
            vehicleItems = listOf(
                hybridWinterItem.copy(carId = "c1", customWinterLossPct = 0f, winterMpgLossPct = 0f),
                hybridWinterItem.copy(carId = "c2", customWinterLossPct = 0f, winterMpgLossPct = 0f)
            )
        )
        assertEquals(
            "Custom 0% override · Using rated MPG",
            GasComparisonDisplayFormatter.formatWinterChipSubtitle(customZeroFleet, null)
        )

        val tinyActiveAvgComparison = activeComparison.copy(
            winterAdjustmentEnabled = true,
            isWinterAdjustmentActive = true,
            winterClimateLabel = "MI · Cold winter",
            winterClimateTier = WinterClimateTier.SEVERE,
            averageWinterLossPct = 0.2f
        )
        assertEquals(
            "MI · Cold winter · <1% avg",
            GasComparisonDisplayFormatter.formatWinterChipSubtitle(tinyActiveAvgComparison, null)
        )
    }

    @Test
    fun segmentedCornersAndSplitPillMorph_matchExpressiveSpec() {
        // Single item in All Vehicles mode: 20dp all around
        assertEquals(20f to 20f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 0, totalCount = 1, isPressed = false))

        // Three items: 20/6, 6/6, 6/20 unpressed; morphs toward 20/20 when pressed
        assertEquals(20f to 6f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 0, totalCount = 3, isPressed = false))
        assertEquals(6f to 6f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 1, totalCount = 3, isPressed = false))
        assertEquals(6f to 20f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 2, totalCount = 3, isPressed = false))
        assertEquals(20f to 20f, GasComparisonDisplayFormatter.segmentedCornerRadiiDp(index = 1, totalCount = 3, isPressed = true))

        // B3 split pill inner seam: 4dp unpressed -> 16dp pressed
        assertEquals(4f, GasComparisonDisplayFormatter.splitPillInnerRadiusDp(isPressed = false))
        assertEquals(16f, GasComparisonDisplayFormatter.splitPillInnerRadiusDp(isPressed = true))

        // Vehicle accent slot matches car1Id -> 0 (primary), car2Id -> 1 (tertiary), 3rd -> 2 (secondary)
        assertEquals(0, GasComparisonDisplayFormatter.resolveVehicleAccentSlot("c1", index = 0, car1Id = "c1", car2Id = "c2"))
        assertEquals(1, GasComparisonDisplayFormatter.resolveVehicleAccentSlot("c2", index = 0, car1Id = "c1", car2Id = "c2"))
        assertEquals(2, GasComparisonDisplayFormatter.resolveVehicleAccentSlot("c3", index = 2, car1Id = "c1", car2Id = "c2"))
    }
}
