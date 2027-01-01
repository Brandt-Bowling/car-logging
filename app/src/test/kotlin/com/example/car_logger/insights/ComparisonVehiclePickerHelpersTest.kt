package com.example.car_logger.insights

import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.data.vehicle.EpaCatalogVehicle
import com.example.car_logger.ui.screens.home.tabs.insights.comparisonSourceBadgeLabel
import com.example.car_logger.ui.screens.home.tabs.insights.formatEditableMpg
import com.example.car_logger.ui.screens.home.tabs.insights.formatEpaCatalogSubtitle
import com.example.car_logger.ui.screens.home.tabs.insights.formatJanPreviewMpg
import com.example.car_logger.ui.screens.home.tabs.insights.formatWinterSettingsSummary
import com.example.car_logger.ui.screens.home.tabs.insights.isCatalogVehicleSelected
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComparisonVehiclePickerHelpersTest {

    private val escapeHybrid = EpaCatalogVehicle(
        year = 2025,
        make = "Ford",
        model = "Escape HEV FWD",
        trim = "Hybrid",
        combinedMpg = 39f
    )

    private fun baseCar(
        name: String? = null,
        year: Int? = null,
        mpg: Float? = null,
        source: String? = null
    ) = Car(
        id = "car_1",
        make = "Chevrolet",
        model = "Blazer EV",
        year = 2024,
        isEv = true,
        comparisonVehicleName = name,
        comparisonVehicleYear = year,
        comparisonVehicleMpg = mpg,
        comparisonVehicleSource = source
    )

    @Test
    fun isCatalogVehicleSelected_matchesExactAndCaseInsensitiveEpaVehicle() {
        val exact = baseCar(
            name = escapeHybrid.displayName,
            year = 2025,
            mpg = 39f,
            source = ComparisonVehicleSource.EPA_CATALOG.storageValue
        )
        assertTrue(isCatalogVehicleSelected(exact, escapeHybrid))

        val caseInsensitive = baseCar(
            name = "  ford escape hev fwd hybrid  ",
            year = 2025,
            mpg = 39.02f,
            source = null
        )
        assertTrue(isCatalogVehicleSelected(caseInsensitive, escapeHybrid))
    }

    @Test
    fun isCatalogVehicleSelected_rejectsMismatchesUnassignedAndNonCatalogSources() {
        assertFalse(isCatalogVehicleSelected(baseCar(), escapeHybrid))

        val wrongMpg = baseCar(
            name = escapeHybrid.displayName,
            year = 2025,
            mpg = 38f,
            source = ComparisonVehicleSource.EPA_CATALOG.storageValue
        )
        assertFalse(isCatalogVehicleSelected(wrongMpg, escapeHybrid))

        val wrongYear = baseCar(
            name = escapeHybrid.displayName,
            year = 2024,
            mpg = 39f,
            source = ComparisonVehicleSource.EPA_CATALOG.storageValue
        )
        assertFalse(isCatalogVehicleSelected(wrongYear, escapeHybrid))

        val customSource = baseCar(
            name = escapeHybrid.displayName,
            year = 2025,
            mpg = 39f,
            source = ComparisonVehicleSource.CUSTOM.storageValue
        )
        assertFalse(isCatalogVehicleSelected(customSource, escapeHybrid))

        val liveSource = baseCar(
            name = escapeHybrid.displayName,
            year = 2025,
            mpg = 39f,
            source = ComparisonVehicleSource.FUELECONOMY_LIVE.storageValue
        )
        assertFalse(isCatalogVehicleSelected(liveSource, escapeHybrid))
    }

    @Test
    fun comparisonSourceBadgeLabel_coversAllSourcesAndNull() {
        assertEquals("EPA CATALOG", comparisonSourceBadgeLabel(ComparisonVehicleSource.EPA_CATALOG))
        assertEquals("LIVE EPA", comparisonSourceBadgeLabel(ComparisonVehicleSource.FUELECONOMY_LIVE))
        assertEquals("CUSTOM BASELINE", comparisonSourceBadgeLabel(ComparisonVehicleSource.CUSTOM))
        assertEquals("ACTIVE BASELINE", comparisonSourceBadgeLabel(null))
    }

    @Test
    fun formatEditableMpg_formatsIntegersWithoutDecimalAndFractionsWithOneDecimal() {
        assertEquals("28", formatEditableMpg(28f))
        assertEquals("39", formatEditableMpg(39.0f))
        assertEquals("28.5", formatEditableMpg(28.5f))
        assertEquals("31.2", formatEditableMpg(31.24f))
    }

    @Test
    fun winterSettingsFormattingHelpers_formatSummaryPreviewAndEditableLoss() {
        assertEquals("28", WinterMpgDegradationCalculator.formatEditableLossPct(28f))
        assertEquals("29", WinterMpgDegradationCalculator.formatEditableLossPct(28.99f))
        assertEquals("18.3", WinterMpgDegradationCalculator.formatEditableLossPct(18.25f))
        assertEquals("24.5", WinterMpgDegradationCalculator.formatEditableLossPct(24.5f))

        assertEquals(
            "Hybrid (-20% peak)",
            formatWinterSettingsSummary(
                powertrain = ComparisonPowertrain.HYBRID,
                customPeakLossPct = null,
                gasPriceStateCode = "MI",
                winterAdjustmentEnabled = true
            )
        )
        assertEquals(
            "Gas · Custom (-20% peak)",
            formatWinterSettingsSummary(
                powertrain = ComparisonPowertrain.GAS,
                customPeakLossPct = 20f,
                gasPriceStateCode = "FL",
                winterAdjustmentEnabled = true
            )
        )
        assertEquals(
            "Off · Using rated EPA MPG",
            formatWinterSettingsSummary(
                powertrain = ComparisonPowertrain.HYBRID,
                customPeakLossPct = null,
                gasPriceStateCode = "MI",
                winterAdjustmentEnabled = false
            )
        )
        assertEquals(
            "Est. Jan MPG (MI · Cold winter): 31.2 MPG from 39 MPG",
            formatJanPreviewMpg(
                ratedMpg = 39f,
                powertrain = ComparisonPowertrain.HYBRID,
                gasPriceStateCode = "MI",
                customPeakLossPct = null
            )
        )
        assertEquals(
            "Est. Jan MPG (FL · No winter): 39 MPG from 39 MPG",
            formatJanPreviewMpg(
                ratedMpg = 39f,
                powertrain = ComparisonPowertrain.HYBRID,
                gasPriceStateCode = "FL",
                customPeakLossPct = null
            )
        )
    }

    @Test
    fun formatEpaCatalogSubtitle_reflectsStateClimateToggleAndPowertrain() {
        assertEquals(
            "Hybrid · -20% winter",
            formatEpaCatalogSubtitle(
                vehicle = escapeHybrid,
                gasPriceStateCode = "MI",
                winterAdjustmentEnabled = true
            )
        )
        assertEquals(
            "Hybrid · -13% winter",
            formatEpaCatalogSubtitle(
                vehicle = escapeHybrid,
                gasPriceStateCode = "VA",
                winterAdjustmentEnabled = true
            )
        )
        assertEquals(
            "Hybrid",
            formatEpaCatalogSubtitle(
                vehicle = escapeHybrid,
                gasPriceStateCode = "FL",
                winterAdjustmentEnabled = true
            )
        )
        assertEquals(
            "Hybrid",
            formatEpaCatalogSubtitle(
                vehicle = escapeHybrid,
                gasPriceStateCode = "MI",
                winterAdjustmentEnabled = false
            )
        )
        val priusHybrid = EpaCatalogVehicle(
            year = 2025,
            make = "Toyota",
            model = "Prius",
            trim = "AWD",
            combinedMpg = 49f
        )
        assertEquals(
            "AWD · Hybrid (-20% winter)",
            formatEpaCatalogSubtitle(
                vehicle = priusHybrid,
                gasPriceStateCode = "MI",
                winterAdjustmentEnabled = true
            )
        )
        assertEquals(
            "AWD · Hybrid",
            formatEpaCatalogSubtitle(
                vehicle = priusHybrid,
                gasPriceStateCode = "FL",
                winterAdjustmentEnabled = true
            )
        )
        val gasCar = EpaCatalogVehicle(
            year = 2025,
            make = "Toyota",
            model = "Camry",
            trim = "SE",
            combinedMpg = 32f
        )
        assertEquals(
            "SE",
            formatEpaCatalogSubtitle(
                vehicle = gasCar,
                gasPriceStateCode = "MI",
                winterAdjustmentEnabled = true
            )
        )
        val rav4Phev = EpaCatalogVehicle(
            year = 2025,
            make = "Toyota",
            model = "RAV4 Plug-in Hybrid",
            trim = "PHEV AWD",
            combinedMpg = 38f
        )
        assertEquals(
            "PHEV AWD · -20% winter",
            formatEpaCatalogSubtitle(
                vehicle = rav4Phev,
                gasPriceStateCode = "MI",
                winterAdjustmentEnabled = true
            )
        )
        val wrangler4xe = EpaCatalogVehicle(
            year = 2025,
            make = "Jeep",
            model = "Wrangler 4xe",
            trim = "4WD",
            combinedMpg = 20f
        )
        assertEquals(
            "4WD · PHEV (-20% winter)",
            formatEpaCatalogSubtitle(
                vehicle = wrangler4xe,
                gasPriceStateCode = "MI",
                winterAdjustmentEnabled = true
            )
        )
        assertEquals(
            "4WD · PHEV",
            formatEpaCatalogSubtitle(
                vehicle = wrangler4xe,
                gasPriceStateCode = "FL",
                winterAdjustmentEnabled = true
            )
        )
    }
}
