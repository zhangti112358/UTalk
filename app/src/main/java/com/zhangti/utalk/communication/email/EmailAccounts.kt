package com.zhangti.utalk.communication.email

import com.zhangti.utalk.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 加密列表首项为默认账号。向 UI 和工具返回的账号对象始终不含凭据。 */
class EmailAccounts internal constructor(
    private val sender: EmailSender,
    private val load: () -> String?,
    private val save: (String) -> Unit,
    private val inbox: Inbox = ImapInbox(),
) {
    private class Entry(val account: EmailAccount, val code: String)

    private fun read(): List<Entry> {
        val array = JSONArray(load() ?: "[]")
        return List(array.length()) { i ->
            val item = array.getJSONObject(i)
            Entry(EmailAccount(item.getString("address"), MailProvider.valueOf(item.getString("provider"))),
                item.getString("code"))
        }
    }

    @Synchronized private fun modify(change: (MutableList<Entry>) -> Unit) {
        val next = read().toMutableList()
        change(next)
        val data = JSONArray()
        next.forEach {
            data.put(JSONObject().put("address", it.account.address)
                .put("provider", it.account.provider.name).put("code", it.code))
        }
        save(data.toString())
    }

    suspend fun list() = withContext(Dispatchers.IO) { read().map { it.account } }

    private fun existing(account: EmailAccount) = read().firstOrNull { it.account == account }
        ?: error("发件账号未配置，请先进入设置添加邮箱")

    suspend fun verify(account: EmailAccount, code: String = "", persist: Boolean = false, default: Boolean = false) =
        withContext(Dispatchers.IO) {
            val secret = code.trim().ifBlank { existing(account).code }
            sender.test(account, secret)
            if (persist) modify { entries ->
                val index = entries.indexOfFirst { it.account == account }
                if (index >= 0) entries.removeAt(index)
                entries.add(if (default || index == 0) 0 else entries.size, Entry(account, secret))
            }
        }

    suspend fun remove(account: EmailAccount) = withContext(Dispatchers.IO) {
        modify { entries -> entries.removeAll { it.account == account } }
    }

    suspend fun makeDefault(account: EmailAccount) = withContext(Dispatchers.IO) {
        modify { entries ->
            val chosen = entries.first { it.account == account }
            entries.remove(chosen)
            entries.add(0, chosen)
        }
    }

    suspend fun send(message: Email) = withContext(Dispatchers.IO) {
        val credentials = existing(message.from)
        sender.send(message, credentials.code)
    }

    suspend fun folders(account: EmailAccount) = withContext(Dispatchers.IO) {
        inbox.folders(account, existing(account).code)
    }

    suspend fun search(account: EmailAccount, query: InboxQuery) = withContext(Dispatchers.IO) {
        inbox.search(account, existing(account).code, query)
    }

    suspend fun body(account: EmailAccount, id: IncomingId) = withContext(Dispatchers.IO) {
        inbox.body(account, existing(account).code, id)
    }

    companion object {
        val device = EmailAccounts(SmtpEmailSender(), SettingsRepository::emailAccounts, SettingsRepository::saveEmailAccounts)
    }
}
