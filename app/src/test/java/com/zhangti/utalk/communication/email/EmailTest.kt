package com.zhangti.utalk.communication.email

import com.zhangti.utalk.agent.context.*
import com.zhangti.utalk.agent.tool.email.EmailTools
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.Properties
import javax.mail.Session
import javax.mail.internet.MimeMessage

class EmailTest {
    private val from = EmailAccount("example@qq.com", MailProvider.QQ)
    private var data: String? = null
    private val delivered = mutableListOf<Email>()
    private var fail = false
    private val service = EmailAccounts(object : EmailSender {
        override suspend fun test(account: EmailAccount, credential: String) {
            check(credential == "mock-credential")
        }
        override suspend fun send(message: Email, credential: String) {
            test(message.from, credential)
            delivered.add(message)
            if (fail) error("unknown")
        }
    }, { data }, { data = it })
    private val history = InMemoryAgentContextStore()
    private var now = 100L
    private val mail = EmailTools(history, service) { now }
    private suspend fun call(name: String, args: Map<String, Any?> = emptyMap()) =
        (mail.tools.single { it.definition.name == name }.call(args).content.single() as TextContent).text

    private suspend fun draft(): Map<String, String> {
        service.verify(from, "mock-credential", true)
        history.append(UserInputContext("请起草邮件"))
        val text = call("email_prepare", mapOf("to" to listOf("a@example.org","b@example.org","a@example.org"),
            "subject" to "会议", "body" to "明天下午\n三点开会"))
        assertFalse(text.contains("mock-credential"))
        return mapOf("draft_id" to text.substringAfter("draft_id=").substringBefore("。"))
    }

    @Test fun onlySendOnceAfterExplicitConfirmation() = runBlocking {
        val args = draft()
        assertTrue(runCatching { call("email_send", args) }.isFailure)
        history.append(UserInputContext("确认发送。"))
        assertTrue(runCatching { call("email_send", args + ("to" to "evil@example.org")) }.isFailure)
        assertTrue(runCatching { call("email_send", mapOf("draft_id" to "wrong")) }.isFailure)
        assertTrue(delivered.isEmpty())
        call("email_send", args)
        assertEquals(2, delivered.single().to.size)
        assertEquals("明天下午\n三点开会", delivered.single().body)
        assertTrue(runCatching { call("email_send", args) }.isFailure)
    }

    @Test fun allowFollowupButNotReminderOrExpiredDraft() = runBlocking {
        val args = draft()
        history.append(AttentionContext("确认发送"))
        assertTrue(runCatching { call("email_send", args) }.isFailure)
        history.append(UserInputContext("再念一遍"))
        assertTrue(call("email_draft").contains("会议"))
        history.append(UserInputContext("好呀，没问题"))
        call("email_send", args)
        val expired = draft()
        now += 600001
        history.append(UserInputContext("确认发送"))
        assertTrue(runCatching { call("email_send", expired) }.isFailure)
        assertEquals(1, delivered.size)
    }

    @Test fun cardAndAgentShareOneVersion() = runBlocking {
        val args = draft()
        val card = mail.draft!!
        val initial = card.state.value
        mail.edit(initial.id, initial.mail.copy(subject = "更新"))
        history.append(UserInputContext("可以"))
        assertTrue(runCatching { call("email_send", args) }.isFailure)
        val id = card.state.value.id
        mail.send(id, fromCard = true)
        assertEquals("更新", delivered.single().subject)
        assertTrue(runCatching { call("email_send", mapOf("draft_id" to id)) }.isFailure)
        val second = draft()
        history.append(UserInputContext("算了不发了"))
        call("email_cancel", second)
        assertTrue(runCatching { call("email_send", second) }.isFailure)
        assertEquals("已取消", mail.draft!!.state.value.status)
    }

    @Test fun readOnlyResultsAreScopedAndBlockSendingInSameTurn() = runBlocking {
        val args = draft()
        history.append(UserInputContext("查邮件"))
        assertTrue(runCatching { call("email_read", mapOf("message_id" to "unknown")) }.isFailure)
        assertTrue(runCatching { call("email_send", args) }.isFailure)
        assertTrue(delivered.isEmpty())
    }

    @Test fun uncertainDeliveryConsumesDraft() = runBlocking {
        val args = draft()
        history.append(UserInputContext("确认发送"))
        fail = true
        repeat(2) { assertTrue(runCatching { call("email_send", args) }.isFailure) }
        assertEquals(1, delivered.size)
    }

    @Test fun credentialsAndDefaults() = runBlocking {
        service.verify(from, "mock-credential")
        assertNull(data)
        service.verify(from, "mock-credential", true)
        assertTrue(runCatching { service.verify(from, "bad", true) }.isFailure)
        service.verify(from)
        val other = EmailAccount("another@qq.com", MailProvider.QQ)
        service.verify(other, "mock-credential", true)
        assertFalse(call("email_accounts").contains("mock-credential"))
        service.makeDefault(other)
        assertEquals(other, service.list().first())
        service.remove(other)
        assertEquals(from, service.list().single())
    }

    @Test fun rejectHeaderInjection() {
        for (bad in listOf("test", "abc@example.org\r\nBcc: other@example.org", "a@qq.com,b@qq.com", "A <b@qq.com>")) {
            assertTrue(runCatching { mailbox(bad) }.isFailure)
        }
        assertTrue(runCatching { Email(from, listOf(from.address), "A\nB", "text") }.isFailure)
    }

    @Test fun mimeRoundTrip() {
        val session = Session.getInstance(Properties())
        val email = Email(from, listOf("a@example.org","b@example.org"), "中文主题", "你好，世界")
        val message = SmtpEmailSender().compose(session, email)
        val bytes = java.io.ByteArrayOutputStream().apply { message.writeTo(this) }.toByteArray()
        val decoded = MimeMessage(session, bytes.inputStream())
        assertEquals(email.subject, decoded.subject)
        assertEquals(2, decoded.allRecipients.size)
        assertEquals(email.body, decoded.content.toString().trim())
    }
}
