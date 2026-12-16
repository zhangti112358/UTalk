package com.zhangti.utalk.agent.tool.places

import com.zhangti.utalk.agent.context.asPlaceData
import com.zhangti.utalk.agent.tool.AgentTool
import com.zhangti.utalk.location.Point
import com.zhangti.utalk.personal.places.Place
import com.zhangti.utalk.personal.places.PlaceRepository
import com.zhangti.utalk.agent.tool.local.LocalTool
import kotlinx.serialization.json.*

private fun fields(id: Boolean, editable: Boolean) = buildJsonObject {
    if (id) putJsonObject("id") { put("type", "string") }
    if (editable) {
        putJsonObject("name") { put("type", "string") }
        putJsonObject("location") { put("type", "string"); put("description", "已核实的高德经度,纬度") }
        putJsonObject("aliases") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
        putJsonObject("address") { put("type", "string") }
        putJsonObject("description") { put("type", "string") }
        putJsonObject("pinned") { put("type", "boolean"); put("description", "置顶后每次请求都会发给模型") }
    }
}

private fun Map<String, Any?>.text(key: String) = this[key] as? String ?: error("需要字符串 $key")

internal fun placeFrom(args: Map<String, Any?>, old: Place? = null): Place {
    val point = if ("location" in args || old == null) {
        val pair = args.text("location").split(',')
        require(pair.size == 2) { "请提供经度,纬度" }
        Point(pair[1].trim().toDouble(), pair[0].trim().toDouble())
    } else old.point
    val base = old ?: Place(args.text("name"), point)
    fun field(key: String, previous: String) = if (key in args) args.text(key) else previous
    return base.copy(point = point, name = field("name", base.name), address = field("address", base.address),
        description = field("description", base.description),
        aliases = if ("aliases" !in args) base.aliases else
            (args["aliases"] as? List<*>)?.map { it as? String ?: error("别名应为文字") } ?: error("别名应为数组"),
        pinned = if ("pinned" !in args) base.pinned else args["pinned"] as? Boolean ?: error("置顶应为布尔值"))
}

fun placeTools(repo: PlaceRepository, readOnly: Boolean): List<AgentTool> = buildList {
    add(LocalTool("place_search", "在本机收藏中按ID、名称、别名、地址或描述查询。留空列出全部，每页10项。",
        buildJsonObject {
            putJsonObject("id") { put("type", "string") }
            putJsonObject("query") { put("type", "string") }
            putJsonObject("page") { put("type", "integer"); put("minimum", 1) }
        }, emptyList()) { args ->
        val results = repo.places.value.filter { ("id" !in args || it.id == args["id"]) && it.matches(args["query"] as? String ?: "") }
        val page = (args["page"] as? Number)?.toInt() ?: 1
        require(page in 1..maxOf(1, (results.size + 9) / 10)) { "页码超出范围" }
        "共 ${results.size} 项，第 $page 页。" + JsonArray(results.drop((page-1)*10).take(10).map { it.asPlaceData() })
    })
    if (readOnly) return@buildList
    add(LocalTool("place_save", "按用户要求新增收藏，默认不置顶。已有地点请用 place_update。",
        fields(false, true), listOf("name", "location")) { args ->
        "已收藏 " + repo.add(placeFrom(args)).asPlaceData()
    })
    add(LocalTool("place_update", "用收藏ID修改地点，只传变化的字段。描述和别名整项替换，保留无关内容。",
        fields(true, true), listOf("id")) { args ->
        require(args.size > 1) { "请指定要修改的字段" }
        "已更新 " + repo.update(args.text("id")) { placeFrom(args, it) }.asPlaceData()
    })
    add(LocalTool("place_delete", "仅在用户明确要求删除某个收藏时，按收藏ID删除。取消置顶请用 place_update。",
        fields(true, false), listOf("id")) { args ->
        "已删除收藏 " + repo.delete(args.text("id")).name
    })
}
