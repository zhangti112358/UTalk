package com.zhangti.utalk.agent.tool.email

import com.zhangti.utalk.communication.email.Email
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 卡片持有自己的状态。旧卡保留预览，仅最新未提交的版本可操作。 */
class MailDraft internal constructor(email: Email, turn: Int, now: Long) {
    data class Version(val mail: Email, val turn: Int, val created: Long,
        val id: String = UUID.randomUUID().toString(), val status: String = "待发送") {
        val pending get() = status == "待发送"
        fun description() = "草稿$status。draft_id=$id。\n${mail.preview()}"
    }
    private val current = MutableStateFlow(Version(email, turn, now))
    val state = current.asStateFlow()
    internal fun update(value: Version) { current.value = value }
}
