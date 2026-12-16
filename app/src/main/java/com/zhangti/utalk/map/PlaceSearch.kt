package com.zhangti.utalk.map

import android.content.Context
import com.amap.api.services.poisearch.PoiSearchV2
import com.zhangti.utalk.location.Point
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PlaceResult(val name: String, val point: Point, val address: String = "")

suspend fun searchMap(context: Context, text: String) = withContext(Dispatchers.IO) {
    prepareMapServices(context)
    val query = PoiSearchV2.Query(text.trim(), "").apply { pageSize = 10 }
    try {
        PoiSearchV2(context, query).searchPOI()?.pois.orEmpty().mapNotNull { poi ->
            val location = poi.latLonPoint ?: return@mapNotNull null
            PlaceResult(poi.title, Point(location.latitude, location.longitude),
                listOfNotNull(poi.cityName, poi.adName, poi.snippet).joinToString(""))
        }
    } catch (e: com.amap.api.services.core.AMapException) {
        error("地点查询失败（高德 ${e.errorCode}）")
    }
}
