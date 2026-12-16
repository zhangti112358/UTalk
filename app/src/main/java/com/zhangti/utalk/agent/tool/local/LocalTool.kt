package com.zhangti.utalk.agent.tool.local

import com.zhangti.utalk.agent.tool.AgentTool
import io.modelcontextprotocol.kotlin.sdk.types.*
import kotlinx.serialization.json.JsonObject

internal class LocalTool(
    name: String, description: String, properties: JsonObject, required: List<String>,
    private val execute: suspend (Map<String, Any?>) -> String
) : AgentTool {
    override val definition = Tool(name = name, description = description,
        inputSchema = ToolSchema(properties = properties, required = required))
    override suspend fun call(arguments: Map<String, Any?>): CallToolResult {
        require(arguments.keys.all { it in allowedKeys }) { "包含未知工具字段" }
        return CallToolResult(content = listOf(TextContent(execute(arguments))))
    }
    private val allowedKeys = properties.keys
}
