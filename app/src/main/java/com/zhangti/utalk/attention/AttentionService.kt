package com.zhangti.utalk.attention

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** 一项任务可同时订阅接单、提前到达和实际到达。相同条件更新阈值，触发后消费。 */
class AttentionService(private val prefs: SharedPreferences) {
    private val saved = JSONObject(prefs.getString("rules", "{}") ?: "{}")
    private val current = MutableStateFlow(saved.keys().asSequence().map { key ->
        Rule(prefs.getString("order", "").orEmpty(), key, saved.getInt(key).takeIf { it > 0 })
    }.toList())
    val rules = current.asStateFlow()
    private var due = emptyList<Rule>()
    private val queue = MutableStateFlow<Reminder?>(null)
    val pending = queue.asStateFlow()

    fun put(rule: Rule) {
        replace(current.value.filterNot { it.event == rule.event } + rule)
    }

    fun expire(event: String) {
        if (current.value.any { it.event == event }) replace(current.value.filterNot { it.event == event })
    }

    fun clear() = replace(emptyList())

    fun evaluate(observations: List<Observation>, fact: String) {
        due = current.value.filter { rule -> observations.any(rule::matches) }
        // 到达覆盖排队中的提前提醒，多个同时命中的条件只播一次。
        queue.value = due.lastOrNull()?.let { Reminder(it, fact) }
    }

    fun consume(reminder: Reminder): Boolean {
        if (queue.value != reminder) return false
        replace(current.value - due)
        return true
    }

    private fun replace(next: List<Rule>) {
        queue.value = null
        current.value = next
        val data = JSONObject()
        next.forEach { data.put(it.event, it.minutes ?: 0) }
        prefs.edit().putString("rules", data.toString()).apply()
    }
}
