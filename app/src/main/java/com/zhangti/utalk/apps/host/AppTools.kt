package com.zhangti.utalk.apps.host

import com.zhangti.utalk.agent.tool.AgentTool
import com.zhangti.utalk.apps.maps.MapMode
import com.zhangti.utalk.apps.maps.Place
import com.zhangti.utalk.location.Point
import io.modelcontextprotocol.kotlin.sdk.types.*
import kotlinx.serialization.json.*

private fun options(vararg values: String) = buildJsonObject {
    put("type", "string")
    putJsonArray("enum") { values.forEach { add(it) } }
}

private class UiTool(
    name: String, description: String, schema: ToolSchema,
    private val execute: suspend (Map<String, Any?>) -> String,
) : AgentTool {
    override val definition = Tool(name = name, description = description, inputSchema = schema)
    override suspend fun call(arguments: Map<String, Any?>) =
        CallToolResult(content = listOf(TextContent(execute(arguments))))
}

fun appTools(apps: AppWorkspace): List<AgentTool> = listOf(
    UiTool("app_display", "控制程序界面。show 展开或恢复，collapse 收起，hide 关闭卡片（不取消订单），fullscreen 全屏。省略 app 操作当前展开的应用。",
        ToolSchema(properties = buildJsonObject {
            put("app", options("map", "didi", "contacts"))
            put("action", options("show", "collapse", "hide", "fullscreen"))
        }, required = listOf("action"))) { args ->
        val id = when (args["app"]) {
            "map" -> AppId.MAP
            "didi" -> AppId.DIDI
            "contacts" -> AppId.CONTACTS
            null -> requireNotNull(apps.host.state.value.active) { "请指定要控制的应用" }
            else -> error("未知应用")
        }
        val mode = when (args["action"]) {
            "show" -> Display.EXPANDED
            "fullscreen" -> Display.FULL
            "collapse" -> Display.COMPACT
            "hide" -> Display.HIDDEN
            else -> error("未知展示方式")
        }
        apps.display(id, mode)
        "${id.title}已${mode.title}"
    },
    UiTool("map_show", "显示独立高德地图。here 定位，places 标记1至10个已核实地点，walk/drive 按起终点规划并画路线，返回时长距离。focus 按序号聚焦，fit 看全图，zoom_in/out 缩放，east/west/north/south 向对应方向移动。",
        ToolSchema(properties = buildJsonObject {
            put("action", options("here", "places", "walk", "drive", "focus", "fit", "zoom_in", "zoom_out", "east", "west", "north", "south"))
            putJsonObject("number") { put("type", "integer"); put("minimum", 1) }
            putJsonObject("places") {
                put("type", "array")
                putJsonObject("items") {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("name") { put("type", "string") }
                        putJsonObject("location") { put("type", "string"); put("description", "高德经度,纬度") }
                    }
                    putJsonArray("required") { add("name"); add("location") }
                }
            }
        }, required = listOf("action"))) { args ->
        val action = args["action"] as? String ?: error("缺少地图操作")
        val mode = MapMode.entries.find { it.name.equals(action, true) }
        if (mode == null) {
            apps.map.camera(action, (args["number"] as? Number)?.toInt())
            apps.openMap()
            "已调整视野，${apps.map.state.value.title}"
        } else {
            val places = if (mode == MapMode.HERE) emptyList() else
                (args["places"] as? List<*>).orEmpty().map { parsePlace(it) }
            apps.showMap(mode, places)
        }
    }
)

private fun parsePlace(input: Any?): Place {
    val obj = input as? Map<*, *> ?: error("地点格式错误")
    val name = (obj["name"] as? String)?.trim().orEmpty()
    val pair = (obj["location"] as? String)?.split(',').orEmpty()
    val lon = pair.getOrNull(0)?.trim()?.toDoubleOrNull()
    val lat = pair.getOrNull(1)?.trim()?.toDoubleOrNull()
    require(name.isNotEmpty() && pair.size == 2 && lon != null && lat != null &&
        lon in -180.0..180.0 && lat in -90.0..90.0) { "地点需要名称和有效的经度,纬度" }
    return Place(name.take(60), Point(lat, lon))
}
