package com.zhangti.utalk.map

import com.zhangti.utalk.location.Point
import org.junit.Assert.*
import org.junit.Test

class ViewportControllerTest {
    private val origin = Point(39.9, 116.3)
    private val far = listOf(origin, origin.copy(lat = 39.91))
    private val near = listOf(origin, origin.copy(lat = 39.901))
    private val inside = listOf(ScreenPoint(.4, .4), ScreenPoint(.55, .55))
    private val control = ViewportController().apply { framed(0, far) }

    @Test fun smallStepsAccumulate() {
        val small = origin.copy(lat = 39.90003)
        val large = origin.copy(lat = 39.90006)
        val shown = stablePoint(origin, small)
        assertEquals(origin, shown)
        assertEquals(large, stablePoint(shown, large))
    }

    @Test fun normalProgressKeepsView() {
        for (i in 0..60) {
            val moving = listOf(origin, origin.copy(lat = 39.91 - i * .00002))
            assertFalse(control.shouldFit(i * 1000L, moving, inside))
        }
    }

    @Test fun edgeRequiresCooldown() {
        val edge = listOf(ScreenPoint(.1, .5), ScreenPoint(.7, .5))
        assertFalse(control.shouldFit(4999, far, edge))
        assertTrue(control.shouldFit(5000, far, edge))
    }

    @Test fun approachMustBeSustained() {
        assertFalse(control.shouldFit(5000, near, inside))
        assertFalse(control.shouldFit(14000, far, inside))
        assertFalse(control.shouldFit(15000, near, inside))
        assertFalse(control.shouldFit(24999, near, inside))
        assertTrue(control.shouldFit(25000, near, inside))
        control.framed(25000, near)
        assertFalse(control.shouldFit(45000, near, inside))
    }
}
