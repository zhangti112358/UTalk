package com.zhangti.utalk.attention

/** 由应用把自己的状态转换为可观察的事实。只在同一个任务上评估一次性提醒。 */
data class Observation(val source: String, val event: String, val minutes: Int? = null)
data class Rule(val source: String, val event: String, val minutes: Int? = null) {
    fun matches(value: Observation): Boolean {
        if (source != value.source) return false
        if (event == "pickup_eta" && value.event == "arrived") return true
        if (event != value.event) return false
        return minutes == null || (value.minutes != null && value.minutes <= minutes)
    }

    val description get() = when (event) {
        "assigned" -> "司机接单时"
        "arrived" -> "司机到达时"
        else -> "司机到达前 $minutes 分钟"
    }
}

data class Reminder(val rule: Rule, val fact: String) {
    val prompt get() = "本轮为用户设置的主动提醒（${rule.description}），当前事实：$fact。仅用一句简短口语提醒，不调用工具。此事件仅在本轮有效。"
}
