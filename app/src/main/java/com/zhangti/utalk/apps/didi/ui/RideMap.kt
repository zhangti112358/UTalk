package com.zhangti.utalk.apps.didi.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import com.zhangti.utalk.apps.didi.Ride
import com.zhangti.utalk.apps.didi.Stage
import com.zhangti.utalk.location.DeviceLocation
import com.zhangti.utalk.location.phonePoint
import com.zhangti.utalk.map.MapPin
import com.zhangti.utalk.map.TripMap
import com.zhangti.utalk.map.ViewportMode

fun ridePins(ride: Ride, valid: DeviceLocation?, now: Long): List<MapPin> {
    val phone = valid?.let { phonePoint(it.latitude, it.longitude) }
    val riding = ride.stage == Stage.RIDING
    return buildList {
        if (riding) {
            phone?.let { add(MapPin("车辆", it, 0xFF2761CF.toInt(), valid.accuracyMeters,
                vehicle = true, bearing = valid.bearingDegrees)) }
            ride.end?.let { add(MapPin("终", it, 0xFFA74139.toInt())) }
        } else {
            phone?.let { add(MapPin("我", it, 0xFF2761CF.toInt(), valid.accuracyMeters)) }
            ride.start?.let { add(MapPin("上", it, 0xFF05765B.toInt())) }
            ride.driver?.takeIf { now - ride.driverAt < 30_000 }?.let {
                add(MapPin("车", it, 0xFFE46313.toInt()))
            }
        }
    }
}

@Composable
fun RideMap(ride: Ride, pins: List<MapPin>, full: Boolean, foreground: Boolean,
            modifier: Modifier, enlarge: () -> Unit) {
    val riding = ride.stage == Stage.RIDING
    key(ride.id, riding) {
        TripMap(pins, full, foreground, modifier, viewport = ViewportMode.SMART_FIT,
            followLabel = if (riding) "车辆" else null, enlarge = if (full) null else enlarge)
    }
}
