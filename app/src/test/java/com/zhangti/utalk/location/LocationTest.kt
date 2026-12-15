package com.zhangti.utalk.location

import org.junit.Assert.*
import org.junit.Test

class LocationTest {
    @Test fun chooseAccuracyAndExpireOldFix() {
        val net = DeviceLocation(39.9, 116.3, 80f, "network", 1000)
        val gps = net.copy(provider = "gps", accuracyMeters = 8f, timestampMillis = 2500)
        assertEquals(gps, preferredFix(net, gps))
        assertEquals(gps, preferredFix(gps, net.copy(timestampMillis = 3300)))
        val newer = net.copy(timestampMillis = 15000)
        assertEquals(newer, preferredFix(gps, newer))
        assertEquals(newer, preferredFix(newer, gps))
    }

    @Test fun mainlandAndOutside() {
        assertEquals(Point(51.5, -0.1), phonePoint(51.5, -0.1))
        val beijing = phonePoint(39.916527, 116.397128)
        assertEquals(116.40337, beijing.lng, .0001)
        assertEquals(39.91793, beijing.lat, .0001)
    }
}
