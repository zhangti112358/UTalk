package com.zhangti.utalk.agent.runtime

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.zhangti.utalk.agent.context.ScheduledTaskContext
import com.zhangti.utalk.agent.tool.local.LocationPermissionGate
import com.zhangti.utalk.agent.tool.local.PhotoCaptureSource
import com.zhangti.utalk.attention.trigger.TimeReminder
import com.zhangti.utalk.attention.trigger.TimeTriggers.Companion.TAG
import java.time.ZonedDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 用主 Agent 的完整循环和日志执行自包含任务。独立会话不依赖 Activity 或原聊天存活。 */
object ScheduledTaskRunner {
    suspend fun run(context: Context, task: TimeReminder): String = withContext(Dispatchers.IO) {
        val (session, _) = TextAgentSession.create(
            appContext = context.applicationContext,
            locationPermissionGate = LocationPermissionGate {
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            },
            photoCaptureSource = PhotoCaptureSource { error("拍照需要打开对话页") },
            scheduled = true,
        )
        session.use {
            val answer = CompletableDeferred<String>()
            val input = ScheduledTaskContext("定时任务已到期，执行时刻 ${ZonedDateTime.now()}。\n${task.content}")
            Log.i(TAG, "agent started id=${task.id} session=${session.sessionId}")
            session.send(input, AgentEventListener { event ->
                when (event) {
                    is AgentEvent.ToolFinished -> Log.i(TAG, "task=${task.id} tool=${event.name} error=${event.isError}")
                    is AgentEvent.Completed -> answer.complete(event.text.ifBlank { "定时任务未返回结果。" })
                    is AgentEvent.Failed -> answer.complete("定时任务执行失败，请在对话中重试。")
                    AgentEvent.Cancelled -> answer.cancel()
                    else -> Unit
                }
            })
            answer.await()
        }
    }
}
