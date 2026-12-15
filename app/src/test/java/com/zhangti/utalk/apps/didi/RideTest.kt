package com.zhangti.utalk.apps.didi

import com.zhangti.utalk.attention.Observation
import com.zhangti.utalk.attention.Rule
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class RideTest {
    private fun response(text: String) = RideResult(CallToolResult(listOf(TextContent(text))))

    @Test fun sandboxTextAndEta() {
        val ride = response("系统已为您匹配到司机，正在快马加鞭来接您。\n• 车牌：京TEST2025\n师傅离上车点还有：2.5 公里，约需8分钟到达。")
            .update(Ride("a"))!!
        assertEquals(8, ride.eta)
        assertEquals("京TEST2025", ride.plate)
        assertEquals(Stage.ARRIVED, response("司机已经到达起点附近").update(ride)?.stage)
        val trip = response("行程进行中，请系好安全带，约需15分钟到达。").update(ride)!!
        assertEquals(Stage.RIDING, trip.stage)
        assertNull(trip.eta)
        assertNull(response("网络异常").update(ride))
        assertEquals(Stage.ENDED, response("行程已完成！").update(ride)?.stage)
    }

    @Test fun structuredAndCoordinateResponses() {
        val result = CallToolResult(emptyList(), structuredContent = Json.parseToJsonElement(
            """{"orderId":"a","statusCode":1,"map":{"eta":"3"},"driver":{"carPlate":"测试"}}"""
        ).jsonObject)
        val parser = RideResult(result)
        assertNull(parser.update(Ride("b")))
        assertEquals(3, parser.update(Ride("a"))?.eta)
        assertEquals(Point(39.88, 116.29), response("纬度：39.88\n经度：116.29").driverPoint())
    }

    @Test fun tripEndpointsAndDriverAreRefreshed() {
        val ride = response("""{"statusCode":1,"trip":{
            "pickup":{"name":"南门","latitude":"39.8","longitude":"116.2"},
            "dropoff":{"name":"北京站","latitude":39.91,"longitude":116.43}},
            "driver":{"name":"张师傅","carPlate":"测试一","phone":"12345"},
            "map":{"distanceKm":"1.2","eta":4}}""").update(Ride("a"))!!
        assertEquals(Point(39.8, 116.2), ride.start)
        assertEquals(Point(39.91, 116.43), ride.end)
        assertEquals("南门", ride.pickup)
        assertEquals("北京站", ride.destination)
        assertEquals(1.2, ride.distanceKm)
        assertEquals("12345", ride.phone)
        val changed = response("""{"statusCode":1,"driver":{"carPlate":"测试二"}}""").update(ride)!!
        assertEquals("", changed.phone)
        assertEquals("", changed.name)
        assertNull(changed.distanceKm)
        val trip = response("""{"statusCode":4,"map":{"eta":"15分钟"}}""").update(changed)!!
        assertEquals(15, trip.tripMinutes)
        assertNull(trip.eta)
        assertEquals(ride.end, trip.end)
    }

    @Test fun thresholdAndSkippedUpdates() {
        val rule = Rule("a", "pickup_eta", 3)
        assertFalse(rule.matches(Observation("b", "pickup_eta", 2)))
        assertFalse(rule.matches(Observation("a", "pickup_eta")))
        assertFalse(rule.matches(Observation("a", "pickup_eta", 4)))
        assertTrue(rule.matches(Observation("a", "pickup_eta", 3)))
        assertTrue(rule.matches(Observation("a", "pickup_eta", 2)))
        assertTrue(rule.matches(Observation("a", "arrived")))
    }
}
