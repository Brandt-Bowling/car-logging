package com.example.car_logger.insights

import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.ElectricEfficiencyParseResult
import com.example.car_logger.data.insights.EvMileShareParseResult
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.data.vehicle.EpaCatalogVehicle
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonPickerTarget
import com.example.car_logger.ui.screens.home.tabs.insights.comparisonSourceBadgeLabel
import com.example.car_logger.ui.screens.home.tabs.insights.formatEditableMpg
import com.example.car_logger.ui.screens.home.tabs.insights.formatEpaCatalogSubtitle
import com.example.car_logger.ui.screens.home.tabs.insights.formatJanPreviewMpg
import com.example.car_logger.ui.screens.home.tabs.insights.formatWinterSettingsSummary
import com.example.car_logger.ui.screens.home.tabs.insights.isCatalogVehicleSelected
import com.example.car_logger.ui.screens.home.tabs.insights.isCatalogVehicleSelectedForTarget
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

    @Test
    fun parseElectricMiPerKwhInput_validatesPositiveFiniteFloatAndBlankDefault() {
        assertEquals(
            ElectricEfficiencyParseResult.Empty,
            WinterMpgDegradationCalculator.parseElectricMiPerKwhInput("   ")
        )
        assertEquals(
            ElectricEfficiencyParseResult.Valid(3.2f),
            WinterMpgDegradationCalculator.parseElectricMiPerKwhInput("3.2")
        )
        assertEquals(
            ElectricEfficiencyParseResult.Valid(4f),
            WinterMpgDegradationCalculator.parseElectricMiPerKwhInput(" 4 ")
        )
        assertTrue(
            WinterMpgDegradationCalculator.parseElectricMiPerKwhInput("0")
                is ElectricEfficiencyParseResult.Invalid
        )
        assertTrue(
            WinterMpgDegradationCalculator.parseElectricMiPerKwhInput("-2.5")
                is ElectricEfficiencyParseResult.Invalid
        )
        assertTrue(
            WinterMpgDegradationCalculator.parseElectricMiPerKwhInput("abc")
                is ElectricEfficiencyParseResult.Invalid
        )
        assertTrue(
            WinterMpgDegradationCalculator.parseElectricMiPerKwhInput("NaN")
                is ElectricEfficiencyParseResult.Invalid
        )
        assertTrue(
            WinterMpgDegradationCalculator.parseElectricMiPerKwhInput("Infinity")
                is ElectricEfficiencyParseResult.Invalid
        )
    }

    @Test
    fun parseEvMileSharePctInput_validatesIntegerBoundsAndBlankDefault() {
        assertEquals(
            EvMileShareParseResult.Empty,
            WinterMpgDegradationCalculator.parseEvMileSharePctInput("")
        )
        assertEquals(
            EvMileShareParseResult.Empty,
            WinterMpgDegradationCalculator.parseEvMileSharePctInput("   ")
        )
        assertEquals(
            EvMileShareParseResult.Valid(0),
            WinterMpgDegradationCalculator.parseEvMileSharePctInput("0")
        )
        assertEquals(
            EvMileShareParseResult.Valid(65),
            WinterMpgDegradationCalculator.parseEvMileSharePctInput(" 65 ")
        )
        assertEquals(
            EvMileShareParseResult.Valid(100),
            WinterMpgDegradationCalculator.parseEvMileSharePctInput("100")
        )
        assertTrue(
            WinterMpgDegradationCalculator.parseEvMileSharePctInput("-1")
                is EvMileShareParseResult.Invalid
        )
        assertTrue(
            WinterMpgDegradationCalculator.parseEvMileSharePctInput("101")
                is EvMileShareParseResult.Invalid
        )
        assertTrue(
            WinterMpgDegradationCalculator.parseEvMileSharePctInput("50.5")
                is EvMileShareParseResult.Invalid
        )
        assertTrue(
            WinterMpgDegradationCalculator.parseEvMileSharePctInput("abc")
                is EvMileShareParseResult.Invalid
        )
    }

    @Test
    fun isCatalogVehicleSelectedForTarget_distinguishesAddAndReplaceModes() {
        val carWithEscape = baseCar(
            name = escapeHybrid.displayName,
            year = 2025,
            mpg = 39f,
            source = ComparisonVehicleSource.EPA_CATALOG.storageValue
        )
        val addTarget = ComparisonPickerTarget.Add(carWithEscape.id)
        assertFalse(
            isCatalogVehicleSelectedForTarget(
                car = carWithEscape,
                pickerTarget = addTarget,
                vehicle = escapeHybrid
            )
        )

        val rav4 = EpaCatalogVehicle(
            year = 2025,
            make = "Toyota",
            model = "RAV4 Hybrid",
            trim = "AWD",
            combinedMpg = 40f
        )
        val replaceTarget = ComparisonPickerTarget.Replace(
            carId = carWithEscape.id,
            targetBenchmarkId = "slot_1",
            currentBenchmark = ComparisonBenchmark(
                id = "slot_1",
                carId = carWithEscape.id,
                sortOrder = 1,
                name = rav4.displayName,
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.HYBRID,
                ratedMpg = 40f
            )
        )
        assertTrue(
            isCatalogVehicleSelectedForTarget(
                car = carWithEscape,
                pickerTarget = replaceTarget,
                vehicle = rav4
            )
        )
        assertFalse(
            isCatalogVehicleSelectedForTarget(
                car = carWithEscape,
                pickerTarget = replaceTarget,
                vehicle = escapeHybrid
            )
        )
    }
}
