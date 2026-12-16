package com.zhangti.utalk.agent.tool.contacts

import com.zhangti.utalk.agent.context.contactData
import com.zhangti.utalk.agent.tool.AgentTool
import com.zhangti.utalk.agent.tool.local.LocalTool
import com.zhangti.utalk.personal.contacts.*
import com.zhangti.utalk.personal.database.PersonalDatabase
import kotlinx.serialization.json.*

private typealias Args = Map<*, *>

private fun Args.text(key: String, fallback: String = "") =
    if (key in this) (get(key) as? String ?: error("$key 需要文字")).trim() else fallback

private fun Args.flag(key: String, fallback: Boolean = false) =
    if (key in this) get(key) as? Boolean ?: error("$key 需要布尔值") else fallback

private fun Args.list(key: String) = if (key in this) get(key) as? List<*> ?: error("$key 需要数组") else emptyList<Any>()

/** 数组逐项操作，缺省字段和未提及的联系方式不会丢失。 */
internal fun editPerson(args: Args, existing: Person? = null): Person {
    val p = existing ?: Person(args.text("name"), isSelf = args.flag("is_self"))
    val methods = p.methods.toMutableList()
    for (input in args.list("methods")) {
        val item = input as? Args ?: error("联系方式格式错误")
        val id = item.text("id")
        val old = if (id.isEmpty()) ContactMethod("", "") else
            methods.singleOrNull { it.id == id } ?: error("请先查询联系方式 ID")
        if (item.flag("remove")) {
            require(methods.remove(old)) { "移除时需要联系方式 ID" }
            continue
        }
        val next = old.copy(type = item.text("type", old.type).lowercase(), value = item.text("value", old.value),
            label = item.text("label", old.label), description = item.text("description", old.description),
            isDefault = item.flag("default", old.isDefault))
        if (next.isDefault) methods.indices.filter { methods[it].type == next.type }.forEach {
            methods[it] = methods[it].copy(isDefault = false)
        }
        if (id.isBlank()) methods.add(next) else methods[methods.indexOfFirst { it.id == id }] = next
    }
    val links = p.links.toMutableList()
    for (input in args.list("links")) {
        val item = input as? Args ?: error("地点关联格式错误")
        val placeId = item.text("place_id")
        val label = item.text("label")
        val index = links.indexOfFirst { it.placeId == placeId && it.label == label }
        if (item.flag("remove")) {
            require(index >= 0) { "请核对地点 ID 和关系标签" }
            links.removeAt(index)
        } else {
            val link = PersonPlace(placeId, label, item.text("description", links.getOrNull(index)?.description.orEmpty()))
            if (index >= 0) links[index] = link else links.add(link)
        }
    }
    return p.copy(name = args.text("name", p.name), description = args.text("description", p.description),
        aliases = if ("aliases" in args) args.list("aliases").map { it as? String ?: error("别名需为文字") } else p.aliases,
        pinned = args.flag("pinned", p.pinned), methods = methods, links = links)
}

private fun JsonObjectBuilder.field(key: String, type: String = "string", hint: String = "") {
    putJsonObject(key) {
        put("type", type)
        if (hint.isNotEmpty()) put("description", hint)
    }
}

private fun fields(edit: Boolean) = buildJsonObject {
    if (edit) field("id") else field("is_self", "boolean", "仅创建用户本人时为true")
    field("name")
    field("description")
    field("pinned", "boolean")
    putJsonObject("aliases") { put("type", "array"); field("items") }
    for (key in listOf("methods", "links")) putJsonObject(key) {
        put("type", "array")
        putJsonObject("items") {
            put("type", "object")
            putJsonObject("properties") {
                if (key == "methods") {
                    if (edit) field("id", hint = "已有联系方式ID；新增省略")
                    field("type", hint = "phone、email、wechat 或自定义类型")
                    field("value")
                    field("default", "boolean")
                } else field("place_id", hint = "已收藏的地点ID")
                field("label")
                field("description")
                if (edit) field("remove", "boolean")
            }
        }
    }
}

fun contactTools(db: PersonalDatabase, readOnly: Boolean): List<AgentTool> = buildList {
    val repo = db.contacts
    add(LocalTool("contact_search", "查询本地联系人。可按本人、ID、姓名、别名等筛选，每页10人。仅需具体联系方式时指定唯一联系人并传 include_methods=true。",
        buildJsonObject {
            field("query")
            field("id")
            field("is_self", "boolean")
            field("include_methods", "boolean")
            field("page", "integer")
        }, emptyList()) { args ->
        val found = repo.people.value.filter {
            ("id" !in args || it.id == args.text("id")) && ("is_self" !in args || it.isSelf == args.flag("is_self")) &&
                it.matches(args.text("query"))
        }
        val page = (args["page"] as? Number)?.toInt() ?: 1
        require(page in 1..maxOf(1, (found.size + 9) / 10)) { "页码超出范围" }
        val full = args.flag("include_methods") && found.size == 1 && (args.text("id").isNotEmpty() ||
            args.flag("is_self") || args.text("query").isNotBlank())
        val places = db.places.places.value.associateBy { it.id }
        "共 ${found.size} 人，第 $page 页。" + JsonArray(found.drop((page-1)*10).take(10).map { it.contactData(places, full) })
    })
    if (readOnly) return@buildList
    add(LocalTool("contact_save", "按用户要求新增联系人。联系方式需 type 和 value，关联收藏需 place_id 和 label。",
        fields(false), listOf("name")) { args ->
        val p = repo.add(editPerson(args))
        "已保存联系人 ${p.name}，ID ${p.id}"
    })
    add(LocalTool("contact_update", "按联系人ID增量修改。methods 新增传type和value，修改或移除传联系方式ID。links 按place_id和label关联。移除项标remove=true。别名及描述整体替换。",
        fields(true), listOf("id")) { args ->
        require(args.size > 1) { "请指定要更改的字段" }
        "已更新联系人 " + repo.update(args.text("id")) { editPerson(args, it) }.name
    })
    add(LocalTool("contact_delete", "仅按用户明确要求删除指定UTalk联系人，不删除收藏和手机通讯录记录。",
        buildJsonObject { field("id") }, listOf("id")) { args ->
        "已删除联系人 " + repo.delete(args.text("id")).name
    })
}
