package com.zhangti.utalk.apps

import com.zhangti.utalk.agent.tool.AgentTool
import kotlinx.coroutines.flow.StateFlow

/** 状态由应用维护，页面订阅同一份快照，模型按请求读取摘要。 */
interface AgentApp<S> {
    val state: StateFlow<S>
    fun observe(tool: AgentTool): AgentTool
    fun summary(): String?
}
