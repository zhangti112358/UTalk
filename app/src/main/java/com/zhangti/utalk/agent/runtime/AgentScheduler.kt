package com.zhangti.utalk.agent.runtime

import com.zhangti.utalk.agent.context.AttentionContext
import com.zhangti.utalk.attention.Reminder
import com.zhangti.utalk.speech.conversation.VoiceConversationController

/** 主线程派发。语音控制器在自身锁内检查 ASR、模型和播放状态，忙时保留队列。 */
class AgentScheduler(private val session: TextAgentSession) {
    fun dispatch(reminder: Reminder, voice: VoiceConversationController?, listener: AgentEventListener): Boolean {
        if (session.isRunning) return false
        fun start(output: AgentEventListener): Boolean {
            if (session.didi?.consume(reminder) != true) return false
            session.send(AttentionContext(reminder.prompt), output)
            return true
        }
        return if (voice == null) start(listener) else voice.tryReminder(::start)
    }
}
