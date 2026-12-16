package com.zhangti.utalk.apps.contacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zhangti.utalk.personal.contacts.*
import com.zhangti.utalk.personal.places.Place
import kotlinx.coroutines.launch

@Composable
internal fun ContactEditor(original: Person, editing: Boolean, places: List<Place>, repo: ContactRepository,
                           cancel: () -> Unit, saved: (String?) -> Unit) {
    var draft by remember { mutableStateOf(original) }
    var aliases by remember { mutableStateOf(original.aliases.joinToString("、")) }
    var method by remember { mutableStateOf<ContactMethod?>(null) }
    var linkIndex by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun submit(delete: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (delete) {
                    repo.delete(original.id, original)
                    saved(null)
                } else {
                    val updated = draft.copy(aliases = aliases.split('、', ',', '，'))
                    if (!editing) repo.add(updated) else repo.update(original.id) {
                        check(it == original) { "资料已变化，请取消并重新打开" }
                        updated
                    }
                    saved(updated.id)
                }
            } catch (e: Exception) {
                error = e.message ?: "保存失败，请重试"
            } finally { busy = false }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = cancel) { Text("取消") }
        Text(if (draft.isSelf) "我的资料" else if (editing) "编辑联系人" else "新联系人",
            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(enabled = !busy && draft.name.isNotBlank(), onClick = { submit() }) { Text("保存") }
    }
    if (error.isNotBlank()) Text(error, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field("姓名", draft.name) { draft = draft.copy(name = it) }
        Field("别名，用顿号分隔", aliases) { aliases = it }
        Section("联系方式") { method = ContactMethod("phone", "") }
        if (!editing && draft.methods.isEmpty() && original.name.isNotEmpty())
            Text("没有读到电话或邮箱，可手动补充。")
        draft.methods.forEach { m ->
            Entry(listOf(m.type.typeName(), m.label, if (m.isDefault) "默认" else "")
                .filter { it.isNotBlank() }.joinToString(" · "), m.value, { method = m }) {
                draft = draft.copy(methods = draft.methods - m)
            }
        }
        Section("关联地点") { linkIndex = draft.links.size }
        draft.links.forEachIndexed { index, link ->
            Entry(link.label, places.find { it.id == link.placeId }?.name ?: "地点已删除", { linkIndex = index }) {
                draft = draft.copy(links = draft.links.toMutableList().apply { removeAt(index) })
            }
        }
        OutlinedTextField(draft.description, { draft = draft.copy(description = it) }, Modifier.fillMaxWidth(),
            label = { Text("描述") }, minLines = 2)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("置顶")
                Text("姓名、别名、描述和地点关系随请求发给模型。电话和邮箱按需查询。",
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(draft.pinned, { draft = draft.copy(pinned = it) })
        }
        if (editing) TextButton(onClick = { deleting = true }) {
            Text(if (draft.isSelf) "删除我的资料" else "删除联系人", color = MaterialTheme.colorScheme.error)
        }
    }
    method?.let { m ->
        MethodDialog(m, { method = null }) { next ->
            val list = draft.methods.toMutableList()
            if (next.isDefault) list.indices.filter { list[it].type == next.type }.forEach {
                list[it] = list[it].copy(isDefault = false)
            }
            val i = list.indexOfFirst { it.id == next.id }
            if (i < 0) list.add(next) else list[i] = next
            draft = draft.copy(methods = list)
            method = null
        }
    }
    linkIndex?.let { index ->
        LinkDialog(places, draft.links.getOrNull(index), { linkIndex = null }) { next ->
            draft = draft.copy(links = draft.links.toMutableList().apply {
                if (index == size) add(next) else set(index, next)
            })
            linkIndex = null
        }
    }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false },
        title = { Text("删除「${original.name}」？") },
        text = { Text("仅删除 UTalk 内的资料，保留收藏地点和手机通讯录。") },
        confirmButton = { TextButton(onClick = { deleting = false; submit(true) }) { Text("删除") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } })
}

@Composable
private fun Entry(title: String, value: String, edit: () -> Unit, remove: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClick = edit).padding(12.dp)) {
                Text(title, style = MaterialTheme.typography.labelMedium)
                Text(value)
            }
            TextButton(onClick = remove) { Text("移除") }
        }
    }
}

@Composable
private fun Section(title: String, add: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = add) { Text("＋ 添加") }
    }
}

@Composable
private fun Field(title: String, value: String, update: (String) -> Unit) {
    OutlinedTextField(value, update, Modifier.fillMaxWidth(), label = { Text(title) }, singleLine = true)
}

@Composable
private fun MethodDialog(initial: ContactMethod, dismiss: () -> Unit, save: (ContactMethod) -> Unit) {
    var m by remember { mutableStateOf(initial) }
    val types = listOf("phone", "email", "wechat")
    var other by remember { mutableStateOf(m.type !in types) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("联系方式") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (type in types + "") {
                    val selected = if (type.isEmpty()) other else !other && m.type == type
                    Text(if (type.isEmpty()) "其他" else type.typeName(),
                        modifier = Modifier.clickable { other = type.isEmpty(); m = m.copy(type = type) }.padding(vertical = 12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = if (selected) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                }
            }
            if (other) Field("自定义类型", m.type) { m = m.copy(type = it) }
            Field("号码或账号", m.value) { m = m.copy(value = it) }
            Field("标签，例如工作", m.label) { m = m.copy(label = it) }
            Field("描述", m.description) { m = m.copy(description = it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("设为同类默认项", Modifier.weight(1f))
                Switch(m.isDefault, { m = m.copy(isDefault = it) })
            }
        }
    }, confirmButton = {
        TextButton(enabled = m.type.isNotBlank() && m.value.isNotBlank(),
            onClick = { save(m.copy(type = m.type.trim().lowercase())) }) { Text("确定") }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}

@Composable
private fun LinkDialog(places: List<Place>, initial: PersonPlace?, dismiss: () -> Unit, save: (PersonPlace) -> Unit) {
    var link by remember { mutableStateOf(initial ?: PersonPlace("", "")) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("关联收藏地点") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (places.isEmpty()) Text("请先在地图中收藏地点。")
            else {
                Field("关系，例如家、公司", link.label) { link = link.copy(label = it) }
                Field("描述", link.description) { link = link.copy(description = it) }
                places.forEach { place ->
                    Row(Modifier.fillMaxWidth().clickable { link = link.copy(placeId = place.id) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(link.placeId == place.id, onClick = null)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(place.name)
                            if (place.address.isNotBlank()) Text(place.address, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(enabled = places.any { it.id == link.placeId } && link.label.isNotBlank(),
        onClick = { save(link) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}
