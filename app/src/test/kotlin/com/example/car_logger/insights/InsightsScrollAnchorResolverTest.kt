package com.example.car_logger.insights

import com.example.car_logger.ui.screens.home.tabs.insights.InsightsListKeys
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScrollAnchorResolver
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScrollAnchorTarget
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
    fun `resolveTarget returns null when item keys are unchanged`() {
        val allVehiclesKeys = InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = true,
            showMileageSplitCard = true
        )

        val target = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = allVehiclesKeys,
            firstVisibleIndex = 2,
            firstVisibleKey = InsightsListKeys.ELECTRICITY,
            firstVisibleScrollOffset = 140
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
            firstVisibleIndex = 0,
            firstVisibleKey = InsightsListKeys.ACTIVITY,
            firstVisibleScrollOffset = 0
        )
        assertEquals(InsightsScrollAnchorTarget(index = 0, scrollOffset = 0), addedTarget)

        val removedTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            firstVisibleIndex = 0,
            firstVisibleKey = InsightsListKeys.FLEET,
            firstVisibleScrollOffset = 0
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
            firstVisibleIndex = 0,
            firstVisibleKey = InsightsListKeys.FLEET,
            firstVisibleScrollOffset = 120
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
            firstVisibleIndex = 0,
            firstVisibleKey = InsightsListKeys.ACTIVITY,
            firstVisibleScrollOffset = 120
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
            firstVisibleIndex = 1,
            firstVisibleKey = InsightsListKeys.ACTIVITY,
            firstVisibleScrollOffset = 95
        )
        assertEquals(InsightsScrollAnchorTarget(index = 0, scrollOffset = 95), activityTarget)

        val electricityTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            firstVisibleIndex = 2,
            firstVisibleKey = InsightsListKeys.ELECTRICITY,
            firstVisibleScrollOffset = 240
        )
        assertEquals(InsightsScrollAnchorTarget(index = 1, scrollOffset = 240), electricityTarget)

        val gasTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            firstVisibleIndex = 3,
            firstVisibleKey = InsightsListKeys.GAS,
            firstVisibleScrollOffset = 64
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
            firstVisibleIndex = 0,
            firstVisibleKey = InsightsListKeys.ACTIVITY,
            firstVisibleScrollOffset = 95
        )
        assertEquals(InsightsScrollAnchorTarget(index = 1, scrollOffset = 95), activityTarget)

        val electricityTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleVehicleKeys,
            nextKeys = allVehiclesKeys,
            firstVisibleIndex = 1,
            firstVisibleKey = InsightsListKeys.ELECTRICITY,
            firstVisibleScrollOffset = 240
        )
        assertEquals(InsightsScrollAnchorTarget(index = 2, scrollOffset = 240), electricityTarget)

        val gasTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleVehicleKeys,
            nextKeys = allVehiclesKeys,
            firstVisibleIndex = 2,
            firstVisibleKey = InsightsListKeys.GAS,
            firstVisibleScrollOffset = 64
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
            firstVisibleIndex = 2,
            firstVisibleKey = null,
            firstVisibleScrollOffset = 150
        )
        assertEquals(InsightsScrollAnchorTarget(index = 1, scrollOffset = 150), removedTarget)

        val addedTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = singleVehicleKeys,
            nextKeys = allVehiclesKeys,
            firstVisibleIndex = 1,
            firstVisibleKey = null,
            firstVisibleScrollOffset = 80
        )
        assertEquals(InsightsScrollAnchorTarget(index = 2, scrollOffset = 80), addedTarget)

        val outOfBoundsTarget = InsightsScrollAnchorResolver.resolveTarget(
            previousKeys = allVehiclesKeys,
            nextKeys = singleVehicleKeys,
            firstVisibleIndex = 99,
            firstVisibleKey = null,
            firstVisibleScrollOffset = 150
        )
        assertEquals(InsightsScrollAnchorTarget(index = 0, scrollOffset = 0), outOfBoundsTarget)
    }
}
