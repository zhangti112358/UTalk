package com.zhangti.utalk.communication.email

import android.text.Html
import com.sun.mail.imap.IMAPFolder
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Properties
import javax.mail.*
import javax.mail.internet.InternetAddress

data class IncomingId(val validity: Long, val uid: Long, val folder: String = "INBOX")
data class Header(val id: IncomingId, val sender: String, val subject: String, val received: String)
data class InboxPage(val matches: List<Header>, val more: Boolean, val folders: List<String> = emptyList())
data class InboxQuery(val keyword: String, val day: LocalDate?, val page: Int = 1, val folder: String? = null)

interface Inbox {
    fun folders(account: EmailAccount, code: String): List<String>
    fun search(account: EmailAccount, code: String, query: InboxQuery): InboxPage
    fun body(account: EmailAccount, code: String, id: IncomingId): String
}

/** 只读 IMAP。批量取信封，避免 QQ 对 IMAP SEARCH 字符集及搜索条件的兼容差异。 */
class ImapInbox : Inbox {
    private fun <T> connected(account: EmailAccount, code: String, action: (Store) -> T): T {
        require(account.provider.accepts(mailbox(account.address)))
        val store = Session.getInstance(Properties().apply {
            setProperty("mail.imaps.ssl.checkserveridentity", "true")
            setProperty("mail.imaps.ssl.protocols", "TLSv1.2")
            setProperty("mail.imaps.connectiontimeout", "10000")
            setProperty("mail.imaps.timeout", "15000")
            setProperty("mail.imaps.writetimeout", "15000")
            setProperty("mail.imaps.peek", "true")
            setProperty("mail.imaps.fetchsize", "65536")
        }).getStore("imaps")
        try {
            store.connect(account.provider.imapHost, 993, account.address, code)
            return action(store)
        } catch (_: AuthenticationFailedException) {
            error("收信认证失败，请检查 IMAP 服务与授权码")
        } catch (_: MessagingException) {
            error("无法读取收件箱，请检查网络及 IMAP 设置")
        } catch (_: java.io.IOException) {
            error("无法解析正文或连接中断")
        } finally { runCatching { store.close() } }
    }

    private fun names(store: Store) = store.defaultFolder.list("*")
        .filter { it.type and Folder.HOLDS_MESSAGES != 0 }.map { it.fullName }

    override fun folders(account: EmailAccount, code: String) = connected(account, code, ::names)

    private fun <T> open(store: Store, name: String, action: (IMAPFolder) -> T): T {
        require(name.isNotBlank() && name.length <= 512 && name.none { it.isISOControl() })
        val folder = store.getFolder(name) as IMAPFolder
        folder.open(Folder.READ_ONLY)
        return try { action(folder) } finally { runCatching { folder.close(false) } }
    }

    override fun search(account: EmailAccount, code: String, query: InboxQuery) = connected(account, code) { store ->
        val folders = if (query.folder != null) listOf(query.folder) else listOf("INBOX") + names(store).filter {
            it.substringAfterLast('/') in setOf("邮件归档", "归档", "Archive")
        }
        val pages = folders.map { name -> open(store, name) { scan(it, query) } }
        InboxPage(pages.flatMap { it.matches }.sortedByDescending { it.received }, pages.any { it.more }, folders)
    }

    private fun scan(folder: IMAPFolder, query: InboxQuery): InboxPage {
        require(query.page in 1..10000)
        val end = folder.messageCount - (query.page - 1) * 100
        if (end < 1) return InboxPage(emptyList(), false)
        val messages = folder.getMessages(maxOf(1, end - 99), end)
        folder.fetch(messages, FetchProfile().apply {
            add(FetchProfile.Item.ENVELOPE)
            add(UIDFolder.FetchProfileItem.UID)
        })
        val zone = ZoneId.systemDefault()
        val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        val matches = messages.reversed().mapNotNull { msg ->
            if (msg.isExpunged) return@mapNotNull null
            val date = (msg.receivedDate ?: msg.sentDate)?.toInstant()?.atZone(zone)
            if (query.day != null && date?.toLocalDate() != query.day) return@mapNotNull null
            val sender = msg.from.orEmpty().joinToString { (it as? InternetAddress)?.toUnicodeString() ?: it.toString() }
            val subject = msg.subject.orEmpty()
            if (!sender.contains(query.keyword, true) && !subject.contains(query.keyword, true)) return@mapNotNull null
            Header(IncomingId(folder.uidValidity, folder.getUID(msg), folder.fullName), sender.take(200), subject.take(300),
                date?.format(format).orEmpty())
        }
        return InboxPage(matches, end > 100)
    }

    override fun body(account: EmailAccount, code: String, id: IncomingId) = connected(account, code) { store ->
        open(store, id.folder) { folder ->
            check(folder.uidValidity == id.validity) { "收件箱已重建，请重新搜索" }
            val message = folder.getMessageByUID(id.uid) ?: error("邮件已移走，请重新搜索")
            extractText(message).ifBlank { "无可读取的文本正文" }
        }
    }
}

internal fun extractText(part: Part, depth: Int = 0): String {
    if (depth > 6 || Part.ATTACHMENT.equals(part.disposition, true) || part.fileName != null) return ""
    if (part.isMimeType("multipart/*")) {
        val multi = part.content as Multipart
        val parts = (0 until minOf(30, multi.count)).map { multi.getBodyPart(it) }
        val ordered = if (part.isMimeType("multipart/alternative")) parts.sortedBy { !it.isMimeType("text/plain") } else parts
        for (child in ordered) extractText(child, depth + 1).takeIf { it.isNotBlank() }?.let { return it }
        return ""
    }
    val html = part.isMimeType("text/html")
    if (!html && !part.isMimeType("text/plain")) return ""
    val encoding = javax.mail.internet.ContentType(part.contentType).getParameter("charset")
    val charset = runCatching { charset(encoding ?: "UTF-8") }.getOrDefault(Charsets.UTF_8)
    val raw = part.inputStream.bufferedReader(charset).use { reader ->
        val buffer = CharArray(128_000)
        var used = 0
        while (used < buffer.size) {
            val n = reader.read(buffer, used, buffer.size - used)
            if (n <= 0) break
            used += n
        }
        String(buffer, 0, used)
    }
    val text = if (html) Html.fromHtml(raw.replace(Regex("(?is)<(style|script)\\b[^>]*>.*?</\\1>"), ""),
        Html.FROM_HTML_MODE_COMPACT).toString() else raw
    val suffix = if (raw.length == 128_000) "\n[正文过长，仅解析前 128000 字符]" else ""
    return text.trim().replace(Regex("\\n{3,}"), "\n\n") + suffix
}
