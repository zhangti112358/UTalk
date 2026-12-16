package com.zhangti.utalk.apps.maps.places

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.zhangti.utalk.apps.maps.MapApp
import com.zhangti.utalk.location.Point
import com.zhangti.utalk.map.MapPin
import com.zhangti.utalk.map.TripMap
import com.zhangti.utalk.personal.places.Place
import com.zhangti.utalk.personal.places.PlaceRepository
import java.util.Locale
import kotlinx.coroutines.launch

internal fun Point.label() = String.format(Locale.US, "%.6f, %.6f", lng, lat)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaceEditor(map: MapApp, repo: PlaceRepository, initial: Place, original: Place?,
                         initialAccuracy: Float?, foreground: Boolean, close: () -> Unit) {
    var draft by remember { mutableStateOf(initial) }
    var aliases by remember { mutableStateOf(initial.aliases.joinToString("、")) }
    var picking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var accuracy by remember { mutableStateOf(initialAccuracy) }
    val scope = rememberCoroutineScope()
    fun perform(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try { block() }
            catch (e: Exception) { error = e.message ?: "操作失败，请重试" }
            finally { busy = false }
        }
    }
    fun save() {
        val edited = draft.copy(aliases = aliases.split('、', '，', ',', '\n'))
        perform {
            if (original == null) repo.add(edited)
            else repo.update(original.id) {
                check(it.updatedAt == original.updatedAt) { "地点已经更新，请重新打开" }
                edited
            }
            close()
        }
    }
    if (picking) {
        BackHandler { picking = false }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopAppBar(title = { Text("拖动地图调整位置") },
                navigationIcon = { TextButton(onClick = { picking = false }) { Text("取消") } })
            TripMap(listOf(MapPin("原", draft.point, 0xFF2264C8.toInt())), true, foreground,
                Modifier.fillMaxWidth().weight(1f), pickCenter = {
                    draft = draft.copy(point = it)
                    accuracy = null
                    picking = false
                })
        }
        return
    }
    if (deleting && original != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("删除收藏？") },
        text = { Text("将从我的地点移除「${original.name}」。") },
        confirmButton = { TextButton(onClick = {
            deleting = false
            perform { repo.delete(original.id, original.updatedAt); close() }
        }) { Text("删除", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } }
    )
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        TopAppBar(title = { Text(if (original == null) "收藏地点" else "编辑地点") },
            navigationIcon = { TextButton(onClick = close) { Text("取消") } },
            actions = { TextButton(enabled = !busy && draft.name.isNotBlank(), onClick = ::save) { Text("保存") } })
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotBlank()) Text(error, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(draft.name, { draft = draft.copy(name = it) }, Modifier.fillMaxWidth(),
                label = { Text("名称") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("高德坐标 · 经度，纬度", style = MaterialTheme.typography.labelMedium)
                    Text(draft.point.label(), style = MaterialTheme.typography.titleMedium)
                    accuracy?.let { Text("手机定位精度约 ${it.toInt()} 米") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(enabled = !busy, onClick = { picking = true }) { Text("地图选点") }
                        TextButton(enabled = !busy, onClick = {
                            perform {
                                val here = map.locate()
                                draft = draft.copy(point = here.point)
                                accuracy = here.accuracy
                            }
                        }) { Text("使用当前位置") }
                    }
                }
            }
            OutlinedTextField(aliases, { aliases = it }, Modifier.fillMaxWidth(),
                label = { Text("别名") }, placeholder = { Text("多个别名用顿号分隔") }, singleLine = true)
            OutlinedTextField(draft.address, { draft = draft.copy(address = it) }, Modifier.fillMaxWidth(),
                label = { Text("地址") })
            OutlinedTextField(draft.description, { draft = draft.copy(description = it) }, Modifier.fillMaxWidth(),
                label = { Text("描述") }, placeholder = { Text("入口、偏好或想记住的事") }, minLines = 3)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("置顶")
                    Text("置顶后每次请求都会将该地点发给模型", style = MaterialTheme.typography.bodySmall)
                }
                Switch(draft.pinned, { draft = draft.copy(pinned = it) })
            }
            if (original != null) TextButton(enabled = !busy, onClick = { deleting = true }) {
                Text("删除收藏", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
