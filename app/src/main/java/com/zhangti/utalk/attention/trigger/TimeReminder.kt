package com.zhangti.utalk.attention.trigger

import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.UUID
import org.json.JSONObject

enum class TimeAction { NOTIFY, AGENT }

/** id 在修改时保持稳定，revision 使已投递到系统队列的旧闹钟失效。 */
data class TimeReminder(
    val content: String,
    val at: Long,
    val id: String = UUID.randomUUID().toString(),
    val revision: String = UUID.randomUUID().toString(),
    val action: TimeAction = TimeAction.NOTIFY,
    val sourceSessionId: String? = null,
    val createdAt: Long = 0,
    val result: String? = null,
) {
    val description get() = "$id · ${action.name.lowercase()} · ${Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(format)} · $content"

    fun encode(): String = JSONObject().put("id", id).put("revision", revision)
        .put("at", at).put("content", content).put("action", action.name)
        .put("sourceSessionId", sourceSessionId).put("createdAt", createdAt).put("result", result).toString()

    companion object {
        private val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        fun decode(raw: String): TimeReminder = JSONObject(raw).run {
            TimeReminder(getString("content"), getLong("at"), getString("id"), getString("revision"),
                TimeAction.valueOf(optString("action", "NOTIFY")), optString("sourceSessionId").ifEmpty { null },
                optLong("createdAt"), optString("result").ifEmpty { null })
        }

        fun from(args: Map<String, Any?>, old: TimeReminder? = null, now: Instant = Instant.now(),
                 sourceSessionId: String? = null): TimeReminder {
            val action = when (args["action"]) {
                null -> old?.action ?: TimeAction.NOTIFY
                "notify" -> TimeAction.NOTIFY
                "agent" -> TimeAction.AGENT
                else -> throw IllegalArgumentException("未知定时任务类型")
            }
            val text = (args["content"] as? String ?: old?.content).orEmpty().trim()
            require(text.length in 1..300) { "请提供简短提醒内容（最多300字）" }
            val seconds = args["seconds"]
            val time = args["time"]?.toString()
            require(seconds == null || time == null) { "只能指定相对秒数或绝对时间之一" }
            val due = when {
                seconds != null -> {
                    val delay = seconds.toString().toLongOrNull()
                    require(delay != null && delay in 1..Int.MAX_VALUE.toLong()) { "秒数必须为正整数" }
                    now.plusSeconds(delay)
                }
                time != null -> try {
                    OffsetDateTime.parse(time).toInstant()
                } catch (_: DateTimeParseException) {
                    try {
                        LocalDateTime.parse(time).atZone(ZoneId.systemDefault()).toInstant()
                    } catch (_: DateTimeParseException) {
                        throw IllegalArgumentException("时间需为 ISO 8601 日期时间")
                    }
                }
                old != null -> Instant.ofEpochMilli(old.at)
                else -> throw IllegalArgumentException("请指定提醒时间")
            }
            require(due.isAfter(now)) { "提醒时间已经过去，请重新指定" }
            return TimeReminder(text, due.toEpochMilli(), old?.id ?: UUID.randomUUID().toString(),
                action = action, sourceSessionId = old?.sourceSessionId ?: sourceSessionId,
                createdAt = old?.createdAt ?: now.toEpochMilli())
        }
    }
}
