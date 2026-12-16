package com.zhangti.utalk.communication.email

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.zhangti.utalk.settings.EncryptedSettingsStore
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.mail.Session
import javax.mail.internet.MimeMessage

class MailDeviceTest {
    @Test fun onlyReadVisibleText() {
        val message = MimeMessage(Session.getInstance(Properties()))
        message.setContent("<style>hidden</style><p>你好</p><script>hidden</script>", "text/html; charset=UTF-8")
        message.saveChanges()
        assertEquals("你好", extractText(message))
        message.fileName = "attachment.html"
        assertEquals("", extractText(message))
    }

    @Test fun encryptedAccountAndMime() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "mail-test-${java.util.UUID.randomUUID()}"
        try {
            val store = EncryptedSettingsStore(ctx, name)
            store.saveEmailAccounts("test-only-secret")
            assertEquals("test-only-secret", EncryptedSettingsStore(ctx, name).emailAccounts())
            assertFalse(ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.toString().contains("test-only-secret"))
            val session = Session.getInstance(Properties())
            assertNotNull(session.getTransport("smtp"))
            assertNotNull(session.getStore("imaps"))
            val account = EmailAccount("tester@qq.com", MailProvider.QQ)
            val mail = Email(account, listOf("a@example.org", "b@example.org"), "中文标题", "纯文本正文")
            val bytes = ByteArrayOutputStream().apply { SmtpEmailSender().compose(session, mail).writeTo(this) }
            val decoded = MimeMessage(session, bytes.toByteArray().inputStream())
            assertEquals(mail.subject, decoded.subject)
            assertEquals(2, decoded.allRecipients.size)
            assertEquals(mail.body, decoded.content.toString().trim())
        } finally { ctx.deleteSharedPreferences(name) }
    }
}
