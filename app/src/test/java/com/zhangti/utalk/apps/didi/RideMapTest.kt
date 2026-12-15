package com.zhangti.utalk.apps.didi

import com.zhangti.utalk.apps.didi.ui.ridePins
import com.zhangti.utalk.location.DeviceLocation
import com.zhangti.utalk.location.phonePoint
import org.junit.Assert.*
import org.junit.Test

class RideMapTest {
    private val fix = DeviceLocation(39.91, 116.41, 12f, "gps", 1, 90f)
    private val ride = Ride("a", stage = Stage.PICKUP, start = Point(39.9,116.4),
        end = Point(40.0,116.5), driver = Point(39.95,116.45), driverAt = 1)

    @Test fun pickupAndArrivalKeepThreePins() {
        for (stage in listOf(Stage.PICKUP, Stage.ARRIVED)) {
            assertEquals(listOf("我","上","车"), ridePins(ride.copy(stage = stage), fix, 100).map { it.label })
        }
        assertEquals(2, ridePins(ride, fix, 31_000).size)
    }

    @Test fun ridingUsesOnlyPhoneForVehicle() {
        val riding = ride.copy(stage = Stage.RIDING)
        val pins = ridePins(riding, fix, 100)
        assertEquals(listOf("车辆","终"), pins.map { it.label })
        assertEquals(phonePoint(fix.latitude, fix.longitude), pins.single { it.vehicle }.point)
        assertEquals(90f, pins.first().bearing)
        assertEquals("终", ridePins(riding,null,100).single().label)
    }
}
