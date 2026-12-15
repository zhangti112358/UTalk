package com.zhangti.utalk.apps.didi

import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import org.json.JSONObject

typealias Point = com.zhangti.utalk.location.Point

enum class Stage(val label: String) {
    MATCHING("正在匹配司机"), PICKUP("司机接驾中"), ARRIVED("司机已到达"),
    RIDING("行程中"), ENDED("行程结束")
}

data class Ride(
    val id: String,
    val pickup: String = "",
    val destination: String = "",
    val start: Point? = null,
    val stage: Stage = Stage.MATCHING,
    val plate: String = "",
    val car: String = "",
    val driver: Point? = null,
    val eta: Int? = null,
    val stale: Boolean = false,
    val end: Point? = null,
    val name: String = "",
    val phone: String = "",
    val distanceKm: Double? = null,
    val tripMinutes: Int? = null,
    val updatedAt: Long = 0,
    val driverAt: Long = 0,
) {
    val title: String get() = when {
        stale -> "正在重新获取订单"
        stage == Stage.PICKUP && eta != null -> "约 $eta 分钟到上车点"
        stage == Stage.RIDING && tripMinutes != null -> "约 $tripMinutes 分钟到目的地"
        else -> stage.label
    }
}

/** 沙盒查询可能仅返回中文。无法识别的响应不推断为完单，也不沿用旧 ETA。 */
class RideResult(result: CallToolResult) {
    private val text = result.content.filterIsInstance<TextContent>().joinToString("\n") { it.text }
    private val data = result.structuredContent?.let { JSONObject(it.toString()) }
        ?: runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
    val orderId = data.string("orderId") ?: field("订单号") ?: field("订单ID")
    val cancelled = if (data.has("success")) data.optBoolean("success")
        else Regex("取消成功|成功取消|订单已取消|订单已被取消").containsMatchIn(text)

    private fun field(key: String) = Regex("$key[：:] *([^\\n]+)").find(text)?.groupValues?.get(1)?.trim()
    private fun JSONObject.string(key: String) = optString(key).takeUnless { it.isBlank() || it == "null" }

    private fun point(obj: JSONObject?, fallback: Boolean = false): Point? {
        val lat = (obj?.string("latitude") ?: if (fallback) field("纬度") else null)?.toDoubleOrNull()
        val lng = (obj?.string("longitude") ?: if (fallback) field("经度") else null)?.toDoubleOrNull()
        if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return Point(lat, lng)
    }

    fun driverPoint() = point(data, true)

    fun created(id: String): Ride {
        val trip = data.optJSONObject("trip")
        val from = trip?.optJSONObject("pickup") ?: data.optJSONObject("from")
        val to = trip?.optJSONObject("dropoff") ?: data.optJSONObject("to")
        return Ride(id, from?.string("name").orEmpty(), to?.string("name").orEmpty(), point(from),
            end = point(to), updatedAt = System.currentTimeMillis())
    }

    fun update(old: Ride): Ride? {
        if (orderId != null && orderId != old.id) return null
        val status = data.string("statusText") ?: text
        val stage = when (data.string("statusCode")) {
            "0" -> Stage.MATCHING
            "1" -> Stage.PICKUP
            "2" -> Stage.ARRIVED
            "4" -> Stage.RIDING
            "5" -> Stage.ENDED
            else -> when {
                Regex("订单已取消|订单已被取消|行程已?完成|行程已?结束|订单已?完成|订单已?关闭|已取消订单|订单已终止|订单已过期|暂无进行中的订单").containsMatchIn(status) -> Stage.ENDED
                Regex("行程(?:进行)?中|已上车|开始计费|已出发前往目的地").containsMatchIn(status) -> Stage.RIDING
                Regex("司机已(经)?到达|司机已到上车点").containsMatchIn(status) -> Stage.ARRIVED
                Regex("匹配到司机|司机已接单|接驾中|师傅离上车点").containsMatchIn(status) -> Stage.PICKUP
                status.contains("匹配") || status.contains("等待接单") -> Stage.MATCHING
                else -> return null
            }
        }
        val driver = data.optJSONObject("driver")
        val minutes = data.optJSONObject("map")?.string("eta")?.removeSuffix("分钟")?.trim()?.toDoubleOrNull()
            ?: Regex("([0-9]+(?:[.][0-9]+)?) *分钟").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val distance = data.optJSONObject("map")?.string("distanceKm")?.removeSuffix("公里")?.trim()?.toDoubleOrNull()
            ?: Regex("""([0-9]+(?:[.][0-9]+)?) *公里""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val fresh = created(old.id)
        val plate = driver?.string("carPlate") ?: field("车牌")
        val reset = stage == Stage.MATCHING || (plate != null && plate != old.plate)
        return old.copy(
            stage = stage, stale = false,
            pickup = fresh.pickup.ifBlank { old.pickup },
            destination = fresh.destination.ifBlank { old.destination },
            start = fresh.start ?: old.start, end = fresh.end ?: old.end,
            updatedAt = fresh.updatedAt,
            name = driver?.string("name") ?: field("司机称呼") ?: if (reset) "" else old.name,
            phone = driver?.string("phone") ?: field("联系电话") ?: if (reset) "" else old.phone,
            distanceKm = distance?.takeIf { it.isFinite() && it >= 0 && stage in listOf(Stage.PICKUP, Stage.RIDING) },
            tripMinutes = minutes?.takeIf { stage == Stage.RIDING && it in 0.0..1440.0 }?.let { kotlin.math.ceil(it).toInt() },
            eta = minutes?.takeIf { stage == Stage.PICKUP && it in 0.0..1440.0 }?.let { kotlin.math.ceil(it).toInt() },
            car = driver?.string("carModel") ?: field("车型") ?: if (reset) "" else old.car,
            plate = plate ?: if (reset) "" else old.plate,
            driver = if (reset || stage == Stage.RIDING) null else old.driver,
        )
    }
}
