package com.zhangti.utalk.apps.maps

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhangti.utalk.apps.host.MapPanel
import com.zhangti.utalk.map.MapPin
import com.zhangti.utalk.map.TripMap
import kotlinx.coroutines.launch

@Composable
fun MapCard(app: MapApp, foreground: Boolean, full: Boolean, enlarge: () -> Unit) {
    val scene by app.state.collectAsState()
    val scope = rememberCoroutineScope()
    val pins = scene.places.mapIndexed { i, place ->
        val label = when {
            scene.mode == MapMode.HERE -> "我"
            !scene.mode.routing -> (i+1).toString()
            i == 0 -> "起"
            else -> "终"
        }
        val color = when {
            scene.mode.routing && i == 0 -> 0xFF047964
            scene.mode.routing || scene.selected == i -> 0xFFC44C29
            else -> 0xFF2264C8
        }
        MapPin(label, place.point, color.toInt(), place.accuracy)
    }
    fun show(mode: MapMode) {
        scope.launch { runCatching { app.show(mode, if (mode == MapMode.HERE) emptyList() else scene.places) } }
    }
    MapPanel(full, map = { modifier ->
        key(scene.revision) {
            val revision = scene.revision
            TripMap(pins, full, foreground, modifier, line = scene.route?.line.orEmpty(),
                camera = scene.camera, onCamera = { app.rememberCamera(revision, it) },
                enlarge = if (full) null else enlarge)
        }
    }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)) {
            if (scene.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (scene.mode.routing) Text(scene.places.joinToString(" → ") { it.name },
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (scene.error != null) Text(scene.error.orEmpty(), color = MaterialTheme.colorScheme.error)
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (scene.error != null) TextButton(onClick = { show(scene.mode) }) { Text("重试") }
                if (!scene.loading && scene.mode == MapMode.PLACES) scene.places.forEachIndexed { index, place ->
                    FilterChip(selected = scene.selected == index, onClick = { app.camera("focus", index+1) },
                        label = { Text("${index+1}  ${place.name}") })
                }
                if (!scene.loading && scene.mode.routing) for (mode in listOf(MapMode.DRIVE, MapMode.WALK)) {
                    FilterChip(selected = scene.mode == mode, onClick = { show(mode) }, label = { Text(mode.label) })
                }
                if (!scene.loading && scene.places.isNotEmpty()) {
                    if (scene.mode == MapMode.HERE) Text("精度约 ${scene.places.first().accuracy?.toInt()} 米",
                        style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { app.camera("fit") }) { Text("全览") }
                }
                TextButton(enabled = !scene.loading, onClick = { show(MapMode.HERE) }) { Text("我的位置") }
            }
        }
    }
}
