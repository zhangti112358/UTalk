package com.zhangti.utalk.apps.maps.places

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import com.zhangti.utalk.location.Point
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zhangti.utalk.apps.maps.MapApp
import com.zhangti.utalk.apps.maps.MapMode
import com.zhangti.utalk.apps.maps.Place as Marker
import com.zhangti.utalk.map.PlaceResult
import com.zhangti.utalk.map.searchMap
import com.zhangti.utalk.personal.places.Place
import com.zhangti.utalk.personal.places.PlaceRepository
import kotlinx.coroutines.launch

@Composable
fun FavoritesDialog(map: MapApp, repo: PlaceRepository, foreground: Boolean, dismiss: () -> Unit) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var draft by remember { mutableStateOf<Place?>(null) }
        var accuracy by remember { mutableStateOf<Float?>(null) }
        var original by remember { mutableStateOf<Place?>(null) }
        Surface(Modifier.fillMaxSize()) {
            val editing = draft
            if (editing != null) {
                BackHandler { draft = null }
                PlaceEditor(map, repo, editing, original, accuracy, foreground) { draft = null }
            } else {
                Favorites(map, repo, close = dismiss,
                    edit = { original = it; accuracy = null; draft = it },
                    add = { place, meters -> original = null; accuracy = meters; draft = place },
                    view = { place ->
                        map.show(MapMode.PLACES, listOf(Marker(place.name, place.point)))
                        dismiss()
                    })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Favorites(map: MapApp, repo: PlaceRepository, close: () -> Unit,
                      edit: (Place) -> Unit, add: (Place, Float?) -> Unit, view: suspend (Place) -> Unit) {
    val scene by map.state.collectAsState()
    val all by repo.places.collectAsState()
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<PlaceResult>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val pair = query.split(',', '，').map { it.trim().toDoubleOrNull() }
    val lng = pair.getOrNull(0)
    val lat = pair.getOrNull(1)
    val candidates = scene.places.filterNot { marker ->
        all.any { it.name == marker.name && it.point == marker.point }
    }
    val filtered = all.filter { it.matches(query) }
    fun request(action: suspend () -> Unit) {
        busy = true
        message = ""
        focus.clearFocus()
        scope.launch {
            try { action() }
            catch (e: Exception) { message = e.message ?: "暂时无法获取地点" }
            finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        TopAppBar(title = { Text("我的地点") }, navigationIcon = {
            TextButton(onClick = close) { Text("返回") }
        }, actions = {
            TextButton(enabled = !busy, onClick = {
                request {
                    val here = map.locate()
                    add(Place("", here.point), here.accuracy)
                }
            }) { Text("收藏当前位置") }
        })
        OutlinedTextField(query, {
            query = it
            results = emptyList()
            message = ""
        }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, readOnly = busy,
            placeholder = { Text("筛选收藏或搜索新地点") },
            trailingIcon = {
                TextButton(enabled = !busy && query.isNotBlank(), onClick = {
                    request {
                        results = searchMap(context, query)
                        if (results.isEmpty()) message = "未找到地点，试试加上城市名"
                    }
                }) { Text("搜高德") }
            })
        Spacer(Modifier.height(8.dp))
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (pair.size == 2 && lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                item {
                    val point = Point(lat, lng)
                    Candidate("收藏高德坐标", point.label()) { add(Place("", point), null) }
                }
            }
            if (results.isNotEmpty()) item { Section("高德搜索结果") }
            items(results) { result ->
                Candidate(result.name, result.address) { add(Place(result.name, result.point, address = result.address), null) }
            }
            if (query.isBlank() && scene.mode != MapMode.HERE && candidates.isNotEmpty()) {
                item { Section("当前地图") }
                items(candidates) { marker ->
                    Candidate(marker.name, marker.point.label()) { add(Place(marker.name, marker.point), marker.accuracy) }
                }
            }
            for (pinned in listOf(true, false)) {
                val group = filtered.filter { it.pinned == pinned }
                if (group.isEmpty()) continue
                item { Section(if (pinned) "置顶" else "收藏") }
                items(group, key = { it.id }) { place ->
                    ListItem(headlineContent = { Text(place.name, fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Text(listOf(place.aliases.joinToString("、"), place.address, place.description)
                                .filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { place.point.label() },
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = { TextButton(onClick = { edit(place) }) { Text("编辑") } },
                        modifier = Modifier.clickable(enabled = !busy) { request { view(place) } })
                }
            }
            if (filtered.isEmpty() && results.isEmpty()) item {
                Text(if (query.isBlank()) "还没有收藏。搜索地点、输入高德经度和纬度（逗号分隔），或保存当前位置。可在地图上微调。"
                    else "没有匹配的收藏", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun Candidate(name: String, detail: String, add: () -> Unit) {
    ListItem(headlineContent = { Text(name) }, supportingContent = { Text(detail) },
        trailingContent = { Text("收藏", color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable(onClick = add))
}
