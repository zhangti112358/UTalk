package com.zhangti.utalk.agent.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zhangti.utalk.agent.tool.email.EmailTools
import com.zhangti.utalk.agent.tool.email.MailDraft
import com.zhangti.utalk.communication.email.Email
import com.zhangti.utalk.communication.email.mailbox
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun EmailCard(card: MailDraft, tools: EmailTools, scope: CoroutineScope, enabled: Boolean) {
    val version by card.state.collectAsState()
    val mail = version.mail
    var editing by remember(version.id) { mutableStateOf(false) }
    var expanded by remember(version.id) { mutableStateOf(false) }
    var error by remember(version.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(version) {
        if (version.pending) {
            delay((version.created + 600_000 - System.currentTimeMillis()).coerceAtLeast(0))
            tools.expire(card)
        }
    }
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("邮件", Modifier.weight(1f), style = style.titleMedium)
                Text(version.status, color = colors.primary, style = style.labelLarge)
            }
            Text("发件人  ${mail.from.address}\n收件人  ${mail.to.joinToString("、")}",
                style = style.bodySmall, color = colors.onSurfaceVariant)
            HorizontalDivider()
            Text(mail.subject, style = style.titleMedium)
            val long = mail.body.length > 240 || mail.body.count { it == '\n' } > 6
            Text(if (long && !expanded) mail.body.lines().take(6).joinToString("\n").take(240) + "…" else mail.body,
                style = style.bodyMedium)
            if (long) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起" else "查看全文") }
            error?.let { Text(it, color = colors.error, style = style.bodySmall) }
            if (version.pending) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        runCatching { tools.cancel(version.id) }.onFailure { error = it.message }
                    }, enabled = enabled) { Text("取消") }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { editing = true }, enabled = enabled) { Text("编辑") }
                    Button(onClick = {
                        val id = version.id
                        scope.launch {
                            runCatching { tools.send(id, fromCard = true) }.onFailure { error = it.message }
                        }
                    }, enabled = enabled) { Text("发送") }
                }
            }
        }
    }
    if (editing && version.pending) {
        val id = version.id
        MailEditor(mail, enabled, { editing = false }) { updated ->
            tools.edit(id, updated)
            editing = false
        }
    }
}

@Composable
private fun MailEditor(mail: Email, enabled: Boolean, dismiss: () -> Unit, save: (Email) -> Unit) {
    var to by remember { mutableStateOf(mail.to.joinToString(", ")) }
    var subject by remember { mutableStateOf(mail.subject) }
    var body by remember { mutableStateOf(mail.body) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("编辑邮件") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("从 ${mail.from.address} 发出", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(to, { to = it }, label = { Text("收件人，多个用逗号分隔") })
            OutlinedTextField(subject, { subject = it }, label = { Text("主题") }, singleLine = true)
            OutlinedTextField(body, { body = it }, label = { Text("正文") }, minLines = 4, maxLines = 9)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton(enabled = enabled, onClick = {
            runCatching {
                val addresses = to.split(',', '，', ';', '；', '、', '\n').map(::mailbox)
                save(mail.copy(to = addresses, subject = subject.trim(), body = body))
            }.onFailure { error = it.message }
        }) { Text("保存草稿") }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("返回") } })
}
