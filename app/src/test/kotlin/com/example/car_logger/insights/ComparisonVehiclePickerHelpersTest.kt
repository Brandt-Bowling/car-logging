package com.example.car_logger.insights

import com.example.car_logger.data.model.Car
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.data.vehicle.EpaCatalogVehicle
import com.example.car_logger.ui.screens.home.tabs.insights.comparisonSourceBadgeLabel
import com.example.car_logger.ui.screens.home.tabs.insights.formatEditableMpg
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
}
