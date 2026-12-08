package com.example.car_logger.insights

import com.example.car_logger.ui.screens.home.tabs.insights.InsightsListKeys
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScrollAnchorResolver
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScrollAnchorTarget
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsVisibleAnchorSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InsightsScrollAnchorResolverTest {

    @Test
    fun `buildItemKeys reflects odometer availability and Mileage Split visibility`() {
        assertEquals(
            listOf(
                InsightsListKeys.FLEET,
                InsightsListKeys.ACTIVITY,
                InsightsListKeys.ELECTRICITY,
                InsightsListKeys.GAS,
                InsightsListKeys.BOTTOM_SPACER
            ),
            InsightsScrollAnchorResolver.buildItemKeys(
                hasOdometerData = true,
                showMileageSplitCard = true
            )
        )

        assertEquals(
            listOf(
                InsightsListKeys.ACTIVITY,
                InsightsListKeys.ELECTRICITY,
                InsightsListKeys.GAS,
                InsightsListKeys.BOTTOM_SPACER
            ),
            InsightsScrollAnchorResolver.buildItemKeys(
                hasOdometerData = true,
                showMileageSplitCard = false
            )
        )

        assertEquals(
            listOf(
                InsightsListKeys.ELECTRICITY,
                InsightsListKeys.WAITING,
                InsightsListKeys.BOTTOM_SPACER
            ),
            InsightsScrollAnchorResolver.buildItemKeys(
                hasOdometerData = false,
                showMileageSplitCard = false
            )
        )

        assertEquals(
            listOf(
                InsightsListKeys.ELECTRICITY,
                InsightsListKeys.WAITING,
                InsightsListKeys.BOTTOM_SPACER
            ),
            InsightsScrollAnchorResolver.buildItemKeys(
                hasOdometerData = false,
                showMileageSplitCard = true
            )
        )
    }

    @Test
    fun `resolveVisibleAnchorKey selects firstVisibleIndex item when beforeContentPadding includes previous item`() {
        val visibleWithFleetInTopPadding = listOf(
            0 to InsightsListKeys.FLEET,
            1 to InsightsListKeys.ACTIVITY,
            2 to InsightsListKeys.ELECTRICITY
        )
        assertEquals(
            InsightsListKeys.ACTIVITY,
            InsightsScrollAnchorResolver.resolveVisibleAnchorKey(
                visibleItems = visibleWithFleetInTopPadding,
                firstVisibleIndex = 1
            )
        )

        val visibleWithActivityInTopPadding = listOf(
            1 to InsightsListKeys.ACTIVITY,
            2 to InsightsListKeys.ELECTRICITY,
            3 to InsightsListKeys.GAS
        )
        val resolvedElectricityKey = InsightsScrollAnchorResolver.resolveVisibleAnchorKey(
            visibleItems = visibleWithActivityInTopPadding,
            firstVisibleIndex = 2
        )
        assertEquals(InsightsListKeys.ELECTRICITY, resolvedElectricityKey)

        // End-to-end check: toggling Mileage Split off preserves Electricity without jumping up 1 card
        val allVehiclesKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true
        )
        val singleVehicleKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = false
        )
        val target = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 2,
                key = resolvedElectricityKey,
                scrollOffset = 48
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 1, scrollOffset = 48), target)

        assertNull(
            InsightsScrollAnchorResolver.resolveVisibleAnchorKey(
                visibleItems = emptyList(),
                firstVisibleIndex = 1
            )
        )
        assertNull(
            InsightsScrollAnchorResolver.resolveVisibleAnchorKey(
                visibleItems = listOf(0 to InsightsListKeys.FLEET),
                firstVisibleIndex = 1
            )
        )
    }

    @Test
    fun `resolveTarget returns null when item keys are unchanged`() {
        val allVehiclesKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true
        )

        val target = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = allVehiclesKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 2,
                key = InsightsListKeys.ELECTRICITY,
                scrollOffset = 140
            )
        )

        assertNull(target)
    }

    @Test
    fun `resolveTarget keeps top at (0, 0) when Mileage Split card is added or removed`() {
        val allVehiclesKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true
        )
        val singleVehicleKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = false
        )

        val addedTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleVehicleKeys,
            nextKeys = allVehiclesKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 0,
                key = InsightsListKeys.ACTIVITY,
                scrollOffset = 0
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 0, scrollOffset = 0), addedTarget)

        val removedTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 0,
                key = InsightsListKeys.FLEET,
                scrollOffset = 0
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 0, scrollOffset = 0), removedTarget)
    }

    @Test
    fun `resolveTarget resets to (0, 0) when partially scrolled into removed fleet card`() {
        val allVehiclesKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true
        )
        val singleVehicleKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = false
        )

        val target = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 0,
                key = InsightsListKeys.FLEET,
                scrollOffset = 120
            )
        )

        assertEquals(InsightsScrollAnchorTarget(index = 0, scrollOffset = 0), target)
    }

    @Test
    fun `resolveTarget preserves activity anchor when partially scrolled at (0, 120) and fleet is added`() {
        val allVehiclesKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true
        )
        val singleVehicleKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = false
        )

        val target = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleVehicleKeys,
            nextKeys = allVehiclesKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 0,
                key = InsightsListKeys.ACTIVITY,
                scrollOffset = 120
            )
        )

        assertEquals(InsightsScrollAnchorTarget(index = 1, scrollOffset = 120), target)
    }

    @Test
    fun `resolveTarget preserves activity, electricity, and gas scroll offsets when Mileage Split card is removed`() {
        val allVehiclesKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true
        )
        val singleVehicleKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = false
        )

        val activityTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 1,
                key = InsightsListKeys.ACTIVITY,
                scrollOffset = 95
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 0, scrollOffset = 95), activityTarget)

        val electricityTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 2,
                key = InsightsListKeys.ELECTRICITY,
                scrollOffset = 240
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 1, scrollOffset = 240), electricityTarget)

        val gasTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 3,
                key = InsightsListKeys.GAS,
                scrollOffset = 64
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 2, scrollOffset = 64), gasTarget)
    }

    @Test
    fun `resolveTarget preserves activity, electricity, and gas scroll offsets when Mileage Split card is added`() {
        val allVehiclesKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true
        )
        val singleVehicleKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = false
        )

        val activityTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleVehicleKeys,
            nextKeys = allVehiclesKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 0,
                key = InsightsListKeys.ACTIVITY,
                scrollOffset = 95
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 1, scrollOffset = 95), activityTarget)

        val electricityTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleVehicleKeys,
            nextKeys = allVehiclesKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 1,
                key = InsightsListKeys.ELECTRICITY,
                scrollOffset = 240
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 2, scrollOffset = 240), electricityTarget)

        val gasTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleVehicleKeys,
            nextKeys = allVehiclesKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 2,
                key = InsightsListKeys.GAS,
                scrollOffset = 64
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 3, scrollOffset = 64), gasTarget)
    }

    @Test
    fun `resolveTarget falls back to previousKeys at firstVisibleIndex when firstVisibleKey is null`() {
        val allVehiclesKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true
        )
        val singleVehicleKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = false
        )

        val removedTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 2,
                key = null,
                scrollOffset = 150
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 1, scrollOffset = 150), removedTarget)

        val addedTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleVehicleKeys,
            nextKeys = allVehiclesKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 1,
                key = null,
                scrollOffset = 80
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 2, scrollOffset = 80), addedTarget)

        val outOfBoundsTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 99,
                key = null,
                scrollOffset = 150
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 0, scrollOffset = 0), outOfBoundsTarget)
    }

    @Test
    fun `buildItemKeys and resolveTarget preserve FUEL_ECONOMY anchor across Mileage Split toggle`() {
        val allWithFuel = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true,
            showFuelEconomyCard = true
        )
        assertEquals(
            listOf(
                InsightsListKeys.FLEET,
                InsightsListKeys.ACTIVITY,
                InsightsListKeys.ELECTRICITY,
                InsightsListKeys.GAS,
                InsightsListKeys.FUEL_ECONOMY,
                InsightsListKeys.BOTTOM_SPACER
            ),
            allWithFuel
        )

        val singleWithFuel = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = false,
            showFuelEconomyCard = true
        )
        assertEquals(
            listOf(
                InsightsListKeys.ACTIVITY,
                InsightsListKeys.ELECTRICITY,
                InsightsListKeys.GAS,
                InsightsListKeys.FUEL_ECONOMY,
                InsightsListKeys.BOTTOM_SPACER
            ),
            singleWithFuel
        )

        val noOdoWithFuel = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = false,
            showMileageSplitCard = false,
            showFuelEconomyCard = true
        )
        assertEquals(
            listOf(
                InsightsListKeys.FUEL_ECONOMY,
                InsightsListKeys.ELECTRICITY,
                InsightsListKeys.WAITING,
                InsightsListKeys.BOTTOM_SPACER
            ),
            noOdoWithFuel
        )

        val removedTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allWithFuel,
            nextKeys = singleWithFuel,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 4,
                key = InsightsListKeys.FUEL_ECONOMY,
                scrollOffset = 72
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 3, scrollOffset = 72), removedTarget)

        val addedTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleWithFuel,
            nextKeys = allWithFuel,
            anchor = InsightsVisibleAnchorSnapshot(
                index = 3,
                key = InsightsListKeys.FUEL_ECONOMY,
                scrollOffset = 72
            )
        )
        assertEquals(InsightsScrollAnchorTarget(index = 4, scrollOffset = 72), addedTarget)
    }
}
