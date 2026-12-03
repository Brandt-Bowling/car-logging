package com.example.car_logger

import com.example.car_logger.ui.components.FloatingToolbarTransitionMath
import com.example.car_logger.ui.components.VehicleSubView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingToolbarTransitionMathTest {

    @Test
    fun itemActiveWeight_tracksSwipeFractionSmoothlyAcrossEndpoints() {
        assertEquals(1f, FloatingToolbarTransitionMath.itemActiveWeight(0f, 0), 0.001f)
        assertEquals(0f, FloatingToolbarTransitionMath.itemActiveWeight(0f, 1), 0.001f)

        assertEquals(0.5f, FloatingToolbarTransitionMath.itemActiveWeight(0.5f, 0), 0.001f)
        assertEquals(0.5f, FloatingToolbarTransitionMath.itemActiveWeight(0.5f, 1), 0.001f)

        assertEquals(0f, FloatingToolbarTransitionMath.itemActiveWeight(1f, 0), 0.001f)
        assertEquals(1f, FloatingToolbarTransitionMath.itemActiveWeight(1f, 1), 0.001f)
    }

    @Test
    fun labelAlpha_fadesOutBeforeNarrowClippingAndClampsBounds() {
        assertEquals(0f, FloatingToolbarTransitionMath.labelAlpha(0f), 0.001f)
        assertEquals(0f, FloatingToolbarTransitionMath.labelAlpha(0.2f), 0.001f)
        assertTrue(FloatingToolbarTransitionMath.labelAlpha(0.6f) in 0.45f..0.55f)
        assertEquals(1f, FloatingToolbarTransitionMath.labelAlpha(1f), 0.001f)
    }

    @Test
    fun fabMorph_transitionsBetweenVehicleAndGloveboxAtMidpoint() {
        val atVehicle = FloatingToolbarTransitionMath.fabMorph(0f)
        assertEquals(VehicleSubView.VEHICLE, atVehicle.activeSubView)
        assertEquals(1f, atVehicle.scale, 0.001f)
        assertEquals(1f, atVehicle.alpha, 0.001f)
        assertEquals(0f, atVehicle.rotationDegrees, 0.001f)

        val quarter = FloatingToolbarTransitionMath.fabMorph(0.25f)
        assertEquals(VehicleSubView.VEHICLE, quarter.activeSubView)
        assertEquals(0.5f, quarter.alpha, 0.001f)
        assertTrue(quarter.scale in 0.45f..1f)

        val midpoint = FloatingToolbarTransitionMath.fabMorph(0.5f)
        assertEquals(VehicleSubView.GLOVEBOX, midpoint.activeSubView)
        assertEquals(0f, midpoint.alpha, 0.001f)

        val threeQuarters = FloatingToolbarTransitionMath.fabMorph(0.75f)
        assertEquals(VehicleSubView.GLOVEBOX, threeQuarters.activeSubView)
        assertEquals(0.5f, threeQuarters.alpha, 0.001f)
        assertTrue(threeQuarters.scale in 0.45f..1f)

        val atGlovebox = FloatingToolbarTransitionMath.fabMorph(1f)
        assertEquals(VehicleSubView.GLOVEBOX, atGlovebox.activeSubView)
        assertEquals(1f, atGlovebox.scale, 0.001f)
        assertEquals(1f, atGlovebox.alpha, 0.001f)
        assertEquals(0f, atGlovebox.rotationDegrees, 0.001f)
    }
}
