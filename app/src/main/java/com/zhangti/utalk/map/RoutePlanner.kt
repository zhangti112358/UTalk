package com.zhangti.utalk.map

import android.content.Context
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.core.ServiceSettings
import com.amap.api.services.route.RouteSearchV2
import com.zhangti.utalk.KeyNames
import com.zhangti.utalk.location.Point
import com.zhangti.utalk.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Route(val line: List<Point>, val meters: Int, val seconds: Int) {
    val compact get() = (if (meters < 1000) "${meters}m" else
        java.lang.String.format(java.util.Locale.CHINA, "%.1fkm", meters / 1000.0)) +
        if (seconds > 0) " · ${(seconds + 59) / 60}分" else ""
    val description get() = (if (meters < 1000) "$meters 米" else
        java.lang.String.format(java.util.Locale.CHINA, "%.1f 公里", meters / 1000.0)) +
        if (seconds > 0) " · 约 ${(seconds + 59) / 60} 分钟" else ""
}

fun interface RoutePlanner {
    suspend fun plan(from: Point, to: Point, walking: Boolean): Route
}

/** 仅在用户已授权地图 SDK 后按需获取线路，折线不写入模型上下文。 */
class AmapRoutePlanner(private val context: Context) : RoutePlanner {
    override suspend fun plan(from: Point, to: Point, walking: Boolean): Route = withContext(Dispatchers.IO) {
        prepareMapServices(context)
        try {
            query(from, to, walking)
        } catch (e: com.amap.api.services.core.AMapException) {
            error("路线查询失败（高德 ${e.errorCode}）")
        }
    }

    private fun query(from: Point, to: Point, walking: Boolean): Route {
        val search = RouteSearchV2(context)
        val pair = RouteSearchV2.FromAndTo(LatLonPoint(from.lat, from.lng), LatLonPoint(to.lat, to.lng))
        val fields = RouteSearchV2.ShowFields.COST or RouteSearchV2.ShowFields.POLINE
        val route = if (walking) {
            val path = search.calculateWalkRoute(RouteSearchV2.WalkRouteQuery(pair).apply {
                showFields = fields
            })?.paths?.firstOrNull() ?: error("没有可用步行路线")
            Route(path.steps.orEmpty().flatMap { it.polyline.orEmpty() }.points(),
                path.distance.toInt(), path.duration.toInt())
        } else {
            val path = search.calculateDriveRoute(RouteSearchV2.DriveRouteQuery(pair,
                RouteSearchV2.DrivingStrategy.DEFAULT, null, null, null).apply {
                showFields = fields
            })?.paths?.firstOrNull() ?: error("没有可用驾车路线")
            Route(path.steps.orEmpty().flatMap { it.polyline.orEmpty() }.points(),
                path.distance.toInt(), path.cost?.duration?.toInt() ?: path.duration.toInt())
        }
        check(route.line.size >= 2) { "高德未返回路线坐标" }
        return route
    }

    private fun List<LatLonPoint>.points() = map { Point(it.latitude, it.longitude) }
}

internal fun prepareMapServices(context: Context) {
    val key = SettingsRepository.resolvedKey(KeyNames.AMAP_ANDROID)
    check(key.isNotBlank()) { "请在设置中填写高德 Android 地图 Key" }
    check(context.getSharedPreferences("map_privacy", Context.MODE_PRIVATE).getBoolean("accepted_v1", false)) {
        "请先在地图卡片启用高德地图，再点重试"
    }
    ServiceSettings.updatePrivacyShow(context, true, true)
    ServiceSettings.updatePrivacyAgree(context, true)
    ServiceSettings.getInstance().setApiKey(key)
}
