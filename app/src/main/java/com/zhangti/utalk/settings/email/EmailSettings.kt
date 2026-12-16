package com.zhangti.utalk.settings.email

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zhangti.utalk.communication.email.*
import com.zhangti.utalk.personal.database.PersonalDatabase
import kotlinx.coroutines.launch

@Composable
fun EmailSettings() {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val service = EmailAccounts.device
    val provider = MailProvider.QQ
    var accounts by remember { mutableStateOf(emptyList<EmailAccount>()) }
    var suggested by remember { mutableStateOf(emptyList<String>()) }
    var editing by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<EmailAccount?>(null) }
    var testing by remember { mutableStateOf<EmailAccount?>(null) }

    LaunchedEffect(Unit) {
        runCatching {
            accounts = service.list()
            suggested = PersonalDatabase.get(context).contacts.people.value.firstOrNull { it.isSelf }
                ?.methods.orEmpty().filter { it.type == "email" && provider.accepts(it.value) }.map { it.value }
        }.onFailure { status = "邮箱配置读取失败，请检查本机存储" }
    }
    fun perform(block: suspend () -> String) {
        if (busy) return
        busy = true
        status = ""
        focus.clearFocus()
        scope.launch {
            try {
                status = block()
                accounts = service.list()
            } catch (e: Exception) {
                status = when (e) {
                    is IllegalStateException, is IllegalArgumentException -> e.message ?: "操作失败"
                    else -> "操作失败，请检查网络及邮箱配置"
                }
            } finally { busy = false }
        }
    }
    fun open(value: String) {
        code = ""
        address = value
        editing = true
        status = ""
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("邮箱账号", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (!editing) TextButton(enabled = !busy, onClick = {
            open(suggested.firstOrNull { email -> accounts.none { it.address.equals(email, true) } }.orEmpty())
        }) { Text("添加 QQ 邮箱") }
    }
    Text("查信时，匹配的邮件信息和按需读取的正文会发送给对话模型，并保存在本机历史中。", style = MaterialTheme.typography.bodySmall)
    if (!editing) {
        accounts.forEachIndexed { index, account ->
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    Text(account.address, style = MaterialTheme.typography.titleSmall)
                    Text(account.provider.title + if (index == 0) " · 默认发件" else "")
                    Row {
                        TextButton(enabled = !busy, onClick = { open(account.address) }) { Text("配置") }
                        TextButton(enabled = !busy, onClick = { testing = account }) { Text("发给自己测试") }
                        if (index != 0) TextButton(enabled = !busy, onClick = {
                            perform { service.makeDefault(account); "已设为默认发件邮箱" }
                        }) { Text("设为默认") }
                        TextButton(enabled = !busy, onClick = { removing = account }) { Text("移除") }
                    }
                }
            }
        }
    } else {
        Text("QQ 邮箱网页端 → 设置 → 账号与安全 → 安全设置 → 生成授权码。授权码仅在本机加密保存，请勿填入聊天或常用信息。",
            style = MaterialTheme.typography.bodySmall)
        suggested.filterNot { it == address }.forEach { email ->
            TextButton(enabled = !busy, onClick = { open(email) }) { Text("使用 $email") }
        }
        OutlinedTextField(address, { address = it.trim(); code = ""; status = "" },
            Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            label = { Text("QQ 邮箱地址") })
        val saved = accounts.firstOrNull { it.address.equals(address, true) }
        OutlinedTextField(code, { code = it.trim(); status = "" }, Modifier.fillMaxWidth(),
            enabled = !busy, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            label = { Text(if (saved != null) "新授权码（留空沿用）" else "邮箱授权码") })
        val enabled = !busy && address.isNotBlank() && (saved != null || code.isNotBlank())
        fun verify(save: Boolean) = perform {
            val account = saved ?: EmailAccount(mailbox(address).lowercase(), provider)
            service.verify(account, code, persist = save)
            if (save) {
                code = ""
                editing = false
                "验证通过，已保存邮箱账号"
            } else "SMTP 登录成功，未发信。请保存后使用。"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(enabled = enabled, onClick = { verify(false) }) { Text("测试连接") }
            Spacer(Modifier.width(6.dp))
            Button(enabled = enabled, onClick = { verify(true) }) { Text("验证并保存") }
            TextButton(enabled = !busy, onClick = { code = ""; editing = false; status = "" }) { Text("取消") }
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary)
    removing?.let { account ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("移除邮箱账号？") },
            text = { Text("删除本机保存的 ${account.address} 授权码，不修改联系人。可在 QQ 邮箱撤销该授权码。") },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } },
            confirmButton = { TextButton(onClick = {
                removing = null
                perform { service.remove(account); "已移除" }
            }) { Text("移除") } })
    }
    testing?.let { account ->
        val message = Email(account, listOf(account.address), "UTalk 邮箱测试", "这是一封由 UTalk 发送给自己的纯文本测试邮件。")
        AlertDialog(onDismissRequest = { testing = null }, title = { Text("发送测试邮件？") },
            text = { Text(message.preview()) },
            dismissButton = { TextButton(onClick = { testing = null }) { Text("取消") } },
            confirmButton = { TextButton(onClick = {
                testing = null
                perform { service.send(message); "发件服务器已接受，请查看收件箱" }
            }) { Text("发送") } })
    }
}
