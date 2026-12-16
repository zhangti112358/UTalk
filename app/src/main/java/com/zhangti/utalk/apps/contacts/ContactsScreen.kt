package com.zhangti.utalk.apps.contacts

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhangti.utalk.personal.contacts.*
import com.zhangti.utalk.personal.places.Place
import com.zhangti.utalk.personal.places.PlaceRepository
import kotlinx.coroutines.launch

@Composable
fun ContactsScreen(repo: ContactRepository, favorites: PlaceRepository, view: (Place) -> Unit) {
    val people by repo.people.collectAsState()
    val places by favorites.places.collectAsState()
    var selected by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<Person?>(null) }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) scope.launch {
            runCatching { readSelection(ctx.contentResolver, uri) }
                .onSuccess { selected = null; draft = it }
                .onFailure { message = "无法读取选中联系人，请手动填写" }
        }
    }
    val person = people.find { it.id == selected }
    val editing = draft
    BackHandler(enabled = editing != null || selected != null) {
        if (editing != null) draft = null else selected = null
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        when {
            editing != null -> ContactEditor(editing, selected != null, places, repo,
                cancel = { draft = null }, saved = { selected = it; draft = null })
            person != null -> Details(person, places, view, { selected = null }, { draft = person })
            else -> {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("通讯录", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = {
                        message = ""
                        runCatching { picker.launch(null) }.onFailure { message = "未找到通讯录应用" }
                    }) { Text("从手机导入") }
                    FilledTonalButton(onClick = { selected = null; draft = Person("") }) { Text("新建") }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(12.dp),
                    placeholder = { Text("搜索姓名、别名、电话或邮箱") }, singleLine = true)
                if (message.isNotBlank()) Text(message, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
                val filtered = people.filter { it.matches(query) }
                LazyColumn(Modifier.weight(1f)) {
                    if (people.none { it.isSelf } && query.isBlank()) item {
                        ListItem(headlineContent = { Text("设置我的资料") },
                            supportingContent = { Text("添加姓名、联系方式和常用地点") },
                            modifier = Modifier.clickable { selected = null; draft = Person("", isSelf = true) })
                    }
                    val groups = filtered.groupBy { if (it.isSelf) "我的资料" else if (it.pinned) "置顶" else "其他联系人" }
                    groups.forEach { (title, entries) ->
                        item { Heading(title) }
                        items(entries, key = { it.id }) { p ->
                            ListItem(leadingContent = { Avatar(p) },
                                headlineContent = { Text(p.name, fontWeight = FontWeight.Medium) },
                                supportingContent = { Text("${p.methods.size} 个联系方式 · ${p.links.size} 个地点") },
                                trailingContent = { Text("›", style = MaterialTheme.typography.titleLarge) },
                                modifier = Modifier.clickable { selected = p.id })
                        }
                    }
                    if (query.isNotBlank() && filtered.isEmpty()) item { Heading("没有找到联系人") }
                }
            }
        }
    }
}

@Composable
private fun Avatar(p: Person) {
    Surface(Modifier.size(44.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            Text(if (p.isSelf) "我" else p.name.take(1), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun Heading(title: String) {
    Text(title, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

internal fun String.typeName() = when (this) {
    "phone" -> "电话"
    "email" -> "邮箱"
    "wechat" -> "微信"
    else -> this
}

@Composable
private fun Details(person: Person, places: List<Place>, view: (Place) -> Unit, back: () -> Unit, edit: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = back) { Text("返回列表") }
        TextButton(onClick = edit) { Text("编辑") }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ListItem(leadingContent = { Avatar(person) },
                headlineContent = { Text(person.name, style = MaterialTheme.typography.headlineSmall) },
                supportingContent = { Text((listOfNotNull("我的资料".takeIf { person.isSelf },
                    "置顶".takeIf { person.pinned }) + person.aliases).joinToString(" · ")) })
        }
        if (person.methods.isNotEmpty()) item { Heading("联系方式") }
        items(person.methods, key = { it.id }) { method ->
            ListItem(overlineContent = {
                Text(listOf(method.type.typeName(), method.label, if (method.isDefault) "默认" else "")
                    .filter { it.isNotBlank() }.joinToString(" · "))
            }, headlineContent = { Text(method.value) },
                supportingContent = method.description.takeIf { it.isNotBlank() }?.let { { Text(it) } })
        }
        if (person.links.isNotEmpty()) item { Heading("关联地点") }
        items(person.links) { link ->
            val place = places.firstOrNull { it.id == link.placeId } ?: return@items
            ListItem(headlineContent = { Text("${link.label} · ${place.name}") },
                supportingContent = { Text(link.description.ifBlank { place.address }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                trailingContent = { Text("地图 ›", color = MaterialTheme.colorScheme.primary) },
                modifier = Modifier.clickable { view(place) })
        }
        if (person.description.isNotBlank()) item {
            Heading("描述")
            Text(person.description, Modifier.padding(16.dp))
        }
    }
}
