package com.zhangti.utalk.apps.didi.ui

import com.zhangti.utalk.apps.didi.Point
import kotlin.math.*

/** 手机系统坐标按 WGS84，滴滴按接入高德的 GCJ02 处理。仅作国内相对方位示意。 */
fun phonePoint(lat: Double, lng: Double): Point {
    if (lng !in 72.004..137.8347 || lat !in 0.8293..55.8271) return Point(lat, lng)
    val x = lng - 105
    val y = lat - 35
    val wave = 20 * (sin(6 * x * PI) + sin(2 * x * PI))
    val north = -100 + 2*x + 3*y + .2*y*y + .1*x*y + .2*sqrt(abs(x)) +
        (wave + 20*sin(y*PI) + 40*sin(y*PI/3) + 160*sin(y*PI/12) + 320*sin(y*PI/30)) * 2/3
    val east = 300 + x + 2*y + .1*x*x + .1*x*y + .1*sqrt(abs(x)) +
        (wave + 20*sin(x*PI) + 40*sin(x*PI/3) + 150*sin(x*PI/12) + 300*sin(x*PI/30)) * 2/3
    val radians = Math.toRadians(lat)
    val eccentricity = 0.006693421622965943
    val scale = 1 - eccentricity * sin(radians).pow(2)
    val radius = 6378245 / sqrt(scale)
    return Point(lat + Math.toDegrees(north * scale / (radius * (1 - eccentricity))),
        lng + Math.toDegrees(east / (radius * cos(radians))))
}

data class Displacement(val east: Double, val north: Double)

fun Point.relativeTo(origin: Point) = Displacement(
    (lng - origin.lng) * 111320 * cos(Math.toRadians(origin.lat)),
    (lat - origin.lat) * 111320
)
