package com.zhangti.utalk.communication.email

import javax.mail.internet.InternetAddress

enum class MailProvider(val title: String, val host: String, val port: Int, val domains: Set<String>, val imapHost: String) {
    QQ("QQ 邮箱", "smtp.qq.com", 465, setOf("qq.com", "foxmail.com", "vip.qq.com"), "imap.qq.com");

    fun accepts(address: String) = address.substringAfterLast('@').lowercase() in domains
}

data class EmailAccount(val address: String, val provider: MailProvider)

fun mailbox(raw: String): String {
    val value = raw.trim()
    require(value.length in 3..254 && value.all { it.code in 33..126 } &&
        value.none { it in "<>,;:()[]\\\"" } && value.count { it == '@' } == 1 &&
        value.substringAfter('@').contains('.') && runCatching { InternetAddress(value, true).validate() }.isSuccess
    ) { "请使用完整的单个邮箱地址" }
    return value
}

data class Email(val from: EmailAccount, val to: List<String>, val subject: String, val body: String) {
    init {
        require(to.isNotEmpty() && to.size <= 50) { "请填写 1 到 50 个收件人" }
        require(subject.isNotBlank() && subject.length <= 200 && subject.none { it.isISOControl() }) {
            "主题需为单行，最多 200 字"
        }
        require(body.isNotBlank() && body.length <= 100_000 && '\u0000' !in body) { "请填写有效的纯文本正文" }
        require(to.all { mailbox(it) == it } && to.distinctBy { it.lowercase() }.size == to.size) { "请检查收件人列表" }
    }

    fun preview() = "发件人　${from.address}\n收件人　${to.joinToString("、")}\n主题　$subject\n\n$body"
}

interface EmailSender {
    suspend fun test(account: EmailAccount, credential: String)
    suspend fun send(message: Email, credential: String)
}
