package com.zhangti.utalk.agent.tool.email

import com.zhangti.utalk.agent.context.AgentContextStore
import com.zhangti.utalk.agent.context.TurnInput
import com.zhangti.utalk.agent.context.UserInputContext
import com.zhangti.utalk.agent.tool.AgentTool
import com.zhangti.utalk.agent.tool.local.LocalTool
import com.zhangti.utalk.communication.email.Email
import com.zhangti.utalk.communication.email.EmailAccounts
import com.zhangti.utalk.communication.email.mailbox
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/** 一次会话只保留最后一份待确认草稿。发送无法重新指定地址和内容。 */
class EmailTools(
    private val context: AgentContextStore,
    private val accounts: EmailAccounts = EmailAccounts.device,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Volatile var draft: MailDraft? = null
        private set
    private var inboxTurn = -1
    private fun inputs() = context.snapshot().items.filterIsInstance<TurnInput>()
    private fun userTurn(): Int {
        val turns = inputs()
        check(turns.lastOrNull() is UserInputContext) { "仅接受用户操作" }
        return turns.size
    }

    fun summary(): String? {
        val card = draft ?: return null
        expire(card)
        val v = card.state.value
        return "邮件卡片当前状态为${v.status}。" + if (v.pending)
            "当前 draft_id=${v.id}。如与历史不一致，先用 email_draft 核对最新内容。" else "不可再次提交。"
    }

    private val inbox = InboxTools(accounts) { inboxTurn = userTurn() }
    val tools: List<AgentTool> = listOf(
        LocalTool("email_accounts", "查询已配置的收发邮箱，首项为默认。不会返回授权码。",
            buildJsonObject {}, emptyList()) {
            accounts.list().joinToString("\n") { "${it.provider.title} ${it.address}" }.ifBlank { NOT_SETUP }
        },
        LocalTool("email_prepare", "起草或改写纯文本邮件，覆盖上一份待确认草稿，不会发送。to 为完整邮箱地址数组，多人互相可见。from 省略使用默认发件邮箱。",
            buildJsonObject {
                putJsonObject("from") { put("type", "string") }
                putJsonObject("to") {
                    put("type", "array")
                    putJsonObject("items") { put("type", "string") }
                }
                putJsonObject("subject") { put("type", "string") }
                putJsonObject("body") { put("type", "string") }
            }, listOf("to", "subject", "body")) { args ->
            val turn = userTurn()
            val senders = accounts.list()
            check(senders.isNotEmpty()) { NOT_SETUP }
            val from = if ("from" in args) senders.singleOrNull { it.address.equals(args["from"] as? String, true) }
                ?: error("该邮箱未配置，请用 email_accounts 查询") else senders.first()
            val recipients = (args["to"] as? List<*>)?.map { mailbox(it as? String ?: error("请核实收件地址")) }
                ?.distinctBy { it.lowercase() } ?: error("请提供收件邮箱列表")
            val mail = Email(from, recipients, args["subject"] as? String ?: "", args["body"] as? String ?: "")
            prepare(mail, turn).description() + "\n请核对后询问现在发送吗。"
        },
        LocalTool("email_draft", "查看当前待发送草稿，供复述或修改。", buildJsonObject {}, emptyList()) {
            val card = draft ?: error("没有草稿")
            expire(card)
            card.state.value.description()
        },
        LocalTool("email_cancel", "用户明确放弃草稿时取消。暂缓、询问、修改时不取消。", idSchema(), listOf("draft_id")) {
            cancel(it["draft_id"] as String)
            "邮件草稿已取消"
        },
        LocalTool("email_send", "用户已经核对并同意现在发送时，按最新 draft_id 原样发送一次。按语义判断，允许追问后确认。", idSchema(), listOf("draft_id")) {
            send(it["draft_id"] as String)
            "发件服务器已接受邮件，不代表已送达收件箱。"
        },
    ) + inbox.tools

    private fun idSchema() = buildJsonObject { putJsonObject("draft_id") { put("type", "string") } }

    @Synchronized private fun prepare(mail: Email, turn: Int): MailDraft.Version {
        draft?.let { old ->
            val v = old.state.value
            if (v.pending) old.update(v.copy(status = "已替换"))
        }
        val card = MailDraft(mail, turn, clock())
        draft = card
        return card.state.value
    }

    @Synchronized fun expire(card: MailDraft) {
        val v = card.state.value
        if (v.pending && clock() - v.created !in 0L until 600_000L) card.update(v.copy(status = "已过期"))
    }

    private fun pending(id: String): MailDraft {
        val card = draft ?: error("没有待发送草稿")
        expire(card)
        val v = card.state.value
        require(v.id == id && v.pending) { "草稿已变更或失效，请重新核对" }
        return card
    }

    @Synchronized fun edit(id: String, mail: Email) {
        val card = pending(id)
        require(mail.from == card.state.value.mail.from)
        card.update(MailDraft.Version(mail, inputs().size, clock()))
    }

    @Synchronized fun cancel(id: String) {
        val card = pending(id)
        card.update(card.state.value.copy(status = "已取消"))
    }

    @Synchronized private fun claim(id: String, fromCard: Boolean): MailDraft {
        val card = pending(id)
        val v = card.state.value
        if (!fromCard) {
            val turn = userTurn()
            require(turn > v.turn && turn != inboxTurn) { "请单独询问用户是否现在发送" }
        }
        card.update(v.copy(status = "发送中"))
        return card
    }

    suspend fun send(id: String, fromCard: Boolean = false) {
        val card = claim(id, fromCard)
        val v = card.state.value
        withContext(NonCancellable) {
            try {
                accounts.send(v.mail)
                card.update(v.copy(status = "已发送"))
            } catch (e: Exception) {
                card.update(v.copy(status = "未确认发送成功，请核对已发送记录"))
                throw e
            }
        }
    }

    private companion object {
        const val NOT_SETUP = "请先在设置的邮箱账号中添加 QQ 邮箱。不要在聊天中索取授权码。"
    }
}
