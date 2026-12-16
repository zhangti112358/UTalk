package com.zhangti.utalk.communication.email

import java.util.Date
import java.util.Properties
import javax.mail.AuthenticationFailedException
import javax.mail.Message
import javax.mail.SendFailedException
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 隐式 TLS，校验证书主机名。只允许预设服务商，避免把授权码发到任意主机。 */
class SmtpEmailSender : EmailSender {
    override suspend fun test(account: EmailAccount, credential: String) =
        connected(account, credential) { _, _ -> }

    override suspend fun send(message: Email, credential: String) =
        connected(message.from, credential) { session, transport ->
            val mime = compose(session, message)
            try {
                transport.sendMessage(mime, mime.allRecipients)
            } catch (_: SendFailedException) {
                error("收件人未全部被接受，请核实地址和已发送记录，勿自动重发")
            } catch (_: Exception) {
                error("提交结果未知，请核对已发送记录，勿自动重发")
            }
        }

    private suspend fun connected(account: EmailAccount, code: String, action: (Session, Transport) -> Unit) =
        withContext(Dispatchers.IO) {
            val provider = account.provider
            require(provider.accepts(mailbox(account.address))) { "发件地址与服务商不匹配" }
            val session = Session.getInstance(Properties().apply {
                setProperty("mail.smtp.ssl.enable", "true")
                setProperty("mail.smtp.ssl.checkserveridentity", "true")
                setProperty("mail.smtp.ssl.protocols", "TLSv1.2")
                setProperty("mail.smtp.auth", "true")
                setProperty("mail.smtp.auth.mechanisms", "LOGIN PLAIN")
                setProperty("mail.smtp.connectiontimeout", "12000")
                setProperty("mail.smtp.timeout", "20000")
                setProperty("mail.smtp.writetimeout", "20000")
                setProperty("mail.smtp.quitwait", "false")
                setProperty("mail.smtp.localhost", "localhost")
            })
            val transport = session.getTransport("smtp")
            try {
                try {
                    transport.connect(provider.host, provider.port, account.address, code)
                } catch (_: AuthenticationFailedException) {
                    error("邮箱认证失败，请检查完整地址、SMTP 服务和授权码")
                } catch (_: Exception) {
                    error("无法安全连接发件服务器，请检查网络和 SMTP 设置")
                }
                action(session, transport)
            } finally {
                // QUIT 异常不能把已接受的邮件变成发送失败。
                runCatching { transport.close() }
            }
        }

    internal fun compose(session: Session, email: Email) = MimeMessage(session).apply {
        setFrom(InternetAddress(email.from.address, true))
        setRecipients(Message.RecipientType.TO, email.to.map { InternetAddress(it, true) }.toTypedArray())
        setSubject(email.subject, "UTF-8")
        setText(email.body, "UTF-8")
        sentDate = Date()
        saveChanges()
    }
}
