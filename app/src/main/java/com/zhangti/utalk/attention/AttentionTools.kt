package com.zhangti.utalk.attention

import com.zhangti.utalk.agent.tool.AgentTool
import com.zhangti.utalk.attention.trigger.TimeTriggers
import com.zhangti.utalk.apps.didi.DidiApp
import io.modelcontextprotocol.kotlin.sdk.types.*
import kotlinx.serialization.json.*

private fun reminderSchema(update: Boolean) = ToolSchema(
    properties = buildJsonObject {
        if (update) putJsonObject("id") { put("type", "string") }
        else putJsonObject("event") {
            put("type", "string")
            putJsonArray("enum") { add("delay"); add("datetime"); add("assigned"); add("arrived"); add("pickup_eta") }
        }
        putJsonObject("action") {
            put("type", "string")
            putJsonArray("enum") { add("notify"); add("agent") }
            put("description", "定时必选。直接朗读用 notify，到点需要查询、搜索、总结或调用工具用 agent。")
        }
        putJsonObject("content") {
            put("type", "string")
            put("description", "notify 填播报短句。agent 填到时立即执行的完整任务，补齐对象、地点和日期，去掉延时指令。")
        }
        putJsonObject("seconds") { put("type", "integer"); put("minimum", 1) }
        putJsonObject("time") { put("type", "string"); put("description", "ISO 8601 日期时间，默认手机时区") }
        putJsonObject("minutes") { put("type", "integer"); put("description", "仅 pickup_eta 使用") }
    },
    required = listOf(if (update) "id" else "event")
)

fun attentionTools(app: DidiApp?, timers: TimeTriggers, sessionId: String? = null): List<AgentTool> = listOf(
    AttentionTool("attention_create",
        "设置一次定时提醒或 Agent 任务。多久后用 delay + seconds + content；指定日期用 datetime + time + content。滴滴接单 assigned、到达 arrived、提前 pickup_eta + minutes。",
        reminderSchema(false)
    ) { args ->
        when (val event = args["event"]?.toString()) {
            "delay", "datetime" -> {
                require(args[if (event == "delay") "seconds" else "time"] != null) { "请指定提醒时间" }
                timers.save(args, update = false, sessionId)
            }
            "assigned", "arrived", "pickup_eta" -> {
                val minutes = args["minutes"]?.toString()?.toIntOrNull()
                require(event != "pickup_eta" || (minutes != null && minutes > 0)) { "请提供提前分钟数" }
                requireNotNull(app) { "滴滴不可用" }.register(event, minutes.takeIf { event == "pickup_eta" })
            }
            else -> throw IllegalArgumentException("未知提醒类型")
        }
    },
    AttentionTool("attention_list", "查看所有待执行的定时和滴滴提醒，返回 ID") {
        val entries = timers.pending.value.map { it.description } +
            app?.attention?.rules?.value.orEmpty().map { "ride · ${it.description}提醒" }
        entries.joinToString("\n").ifEmpty { "没有待执行的提醒" }
    },
    AttentionTool("attention_update", "按 ID 修改定时提醒，可传 seconds 或 time 重新定时，也可单独修改 content。",
        reminderSchema(true)) { timers.save(it, update = true, sessionId) },
    AttentionTool("attention_cancel", "按 ID 取消定时提醒。id 为 ride 时只取消当前订单的所有提醒，保留打车订单。",
        ToolSchema(properties = buildJsonObject { putJsonObject("id") { put("type", "string") } }, required = listOf("id"))
    ) { args ->
        val id = requireNotNull(args["id"] as? String) { "请指定提醒 ID" }
        if (id == "ride") {
            app?.cancelReminders()
            "已清除当前订单的提醒"
        } else timers.cancel(id)
    }
)

private class AttentionTool(
    name: String,
    description: String,
    schema: ToolSchema = ToolSchema(properties = JsonObject(emptyMap())),
    private val action: (Map<String, Any?>) -> String,
) : AgentTool {
    override val definition = Tool(name = name, description = description, inputSchema = schema)
    override suspend fun call(arguments: Map<String, Any?>): CallToolResult = try {
        CallToolResult(content = listOf(TextContent(action(arguments))))
    } catch (error: IllegalArgumentException) {
        CallToolResult(content = listOf(TextContent(error.message.orEmpty())), isError = true)
    }
}
