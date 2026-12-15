package com.zhangti.utalk.map

import com.zhangti.utalk.location.Point
import kotlin.math.*

enum class ViewportMode { FIT, SMART_FIT, FOLLOW, MANUAL }

data class ScreenPoint(val x: Double, val y: Double)

/** 屏幕坐标归一到 0..1。只决定取景时机，地图 SDK 负责具体投影。 */
class ViewportController {
    private var lastFrame = 0L
    private var clusteredSince: Long? = null
    private var frameSpan = 0.0

    fun resetApproach() { clusteredSince = null }

    fun framed(now: Long, points: List<Point>) {
        lastFrame = now
        clusteredSince = null
        frameSpan = span(points)
    }

    fun shouldFit(now: Long, points: List<Point>, screen: List<ScreenPoint>): Boolean {
        if (screen.isEmpty()) return false
        val outside = screen.any { it.x !in 0.15..0.85 || it.y !in 0.15..0.85 }
        // 以本次取景时的跨度为基准，避免等待接驾时定位噪声反复触发缩放。
        val compact = points.size > 1 && frameSpan > 100 && span(points) < frameSpan * .55
        if (!compact) clusteredSince = null
        else if (clusteredSince == null) clusteredSince = now
        return now - lastFrame >= 5_000 &&
            (outside || clusteredSince?.let { now - it >= 10_000 } == true)
    }

    private fun span(points: List<Point>): Double {
        if (points.size < 2) return 0.0
        return meters(Point(points.minOf { it.lat }, points.minOf { it.lng }),
            Point(points.maxOf { it.lat }, points.maxOf { it.lng }))
    }
}

private fun meters(a: Point, b: Point) = 111320 * hypot(a.lat - b.lat,
    (a.lng - b.lng) * cos(Math.toRadians((a.lat + b.lat) / 2)))

/** 始终与上次实际显示的位置比较，慢走的累计位移仍会显示。 */
internal fun stablePoint(previous: Point?, next: Point): Point =
    if (previous != null && meters(previous, next) < 5) previous else next
