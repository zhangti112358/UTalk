package com.zhangti.utalk.apps.host

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangti.utalk.apps.didi.Stage
import com.zhangti.utalk.apps.contacts.ContactsScreen
import com.zhangti.utalk.apps.maps.MapMode
import com.zhangti.utalk.apps.maps.Place
import com.zhangti.utalk.apps.didi.ui.RideCard
import com.zhangti.utalk.apps.maps.MapCard
import com.zhangti.utalk.apps.maps.places.FavoritesDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppMenu(apps: AppWorkspace) {
    var menu by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    TextButton(onClick = { keyboard?.hide(); menu = true }) { Text("应用") }
    if (!menu) return
    val layout by apps.host.state.collectAsState()
    val order = apps.didi?.state?.collectAsState()?.value
    val scene by apps.map.state.collectAsState()
    ModalBottomSheet(onDismissRequest = { menu = false }) {
        Text("应用", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
        for (id in AppId.entries.sortedByDescending { it == AppId.DIDI && order != null }) {
            val available = id != AppId.DIDI || order != null
            val note = when (id) {
                AppId.DIDI -> order?.title ?: "暂无订单，可在对话中叫车"
                AppId.CONTACTS -> "我的资料、联系方式与关联地点"
                AppId.MAP -> if (scene.revision == 0L) "查看当前位置" else scene.title
            }
            ListItem(
                headlineContent = { Text(id.title, fontWeight = FontWeight.Bold) },
                supportingContent = { Text(note) },
                trailingContent = { if (available) Text(if (layout[id] == Display.HIDDEN) "打开" else layout[id].title) },
                modifier = Modifier.clickable(enabled = available) {
                    menu = false
                    scope.launch { runCatching { apps.display(id, Display.EXPANDED) } }
                }
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun AppDeck(apps: AppWorkspace, layout: Layout, foreground: Boolean, voice: @Composable () -> Unit) {
    val deckScope = rememberCoroutineScope()
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var favoritesOpen by remember(apps) { mutableStateOf(false) }
    if (favoritesOpen) apps.map.favorites?.let {
        FavoritesDialog(apps.map, it, foreground) { favoritesOpen = false }
    }
    LaunchedEffect(keyboard) {
        if (keyboard && !favoritesOpen && layout.active != AppId.CONTACTS) layout.active?.let { apps.host.display(it, Display.COMPACT) }
    }
    BackHandler(enabled = layout.active != null && !keyboard) { apps.host.back() }
    val ids = layout.full?.let { listOf(it) } ?: layout.visible
    ids.forEach { id ->
        val ride = if (id == AppId.DIDI) apps.didi?.state?.collectAsState()?.value else null
        if (id != AppId.DIDI || ride != null) key(id) {
            val mode = layout[id]
            val full = mode == Display.FULL
            val title = when {
                id == AppId.CONTACTS -> "联系人"
                ride == null -> apps.map.state.collectAsState().value.cardTitle
                ride.stale -> "订单更新中"
                mode.open -> ride.title
                ride.stage == Stage.RIDING && ride.tripMinutes != null -> "余 ${ride.tripMinutes} 分"
                ride.stage == Stage.PICKUP && ride.eta != null -> "${ride.eta} 分钟到"
                else -> ride.title
            }
            val extra = when {
                ride == null -> ""
                !mode.open -> ride.plate
                !ride.stale && ride.distanceKm != null -> "${ride.distanceKm} km"
                else -> ""
            }
            Surface(
                modifier = if (full) Modifier.fillMaxSize() else Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
                shape = RoundedCornerShape(if (full) 0.dp else 18.dp),
                color = if (full) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clickable {
                            apps.host.display(id, if (mode == Display.EXPANDED || id == AppId.CONTACTS && full) Display.COMPACT else Display.EXPANDED)
                        }.heightIn(min = 48.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (full) "‹ 返回" else id.title,
                                color = if (id == AppId.DIDI) Color(0xFFBD5C11) else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold)
                            Text(title, Modifier.weight(1f), maxLines = if (full || ride != null) 2 else 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            if (extra.isNotEmpty()) Text(extra, maxLines = 1, fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium)
                            if (!full) Text(if (mode.open) "收起" else "展开", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (id == AppId.MAP && mode.open && apps.map.favorites != null) {
                            TextButton(onClick = { favoritesOpen = true }) { Text("收藏") }
                        }
                        if (full) voice()
                        IconButton(onClick = { apps.host.display(id, Display.HIDDEN) },
                            modifier = Modifier.semantics { contentDescription = "关闭${id.title}" }) {
                            Text("×", fontSize = 22.sp)
                        }
                    }
                    if (mode.open) {
                        val enlarge = { apps.host.display(id, Display.FULL) }
                        when (id) {
                            AppId.DIDI -> RideCard(requireNotNull(apps.didi), foreground, full, enlarge)
                            AppId.CONTACTS -> ContactsScreen(requireNotNull(apps.contacts), requireNotNull(apps.map.favorites)) { place ->
                                deckScope.launch { apps.showMap(MapMode.PLACES, listOf(Place(place.name, place.point))) }
                            }
                            AppId.MAP -> MapCard(apps.map, foreground, full, enlarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MapPanel(full: Boolean, map: @Composable (Modifier) -> Unit, details: @Composable () -> Unit) {
    val height = LocalConfiguration.current.screenHeightDp
    if (full) {
        Column(Modifier.fillMaxSize()) {
            map(Modifier.fillMaxWidth().weight(1f))
            Column(Modifier.heightIn(max = (height * .38f).dp).verticalScroll(rememberScrollState())) { details() }
        }
    } else {
        Column(Modifier.heightIn(max = (height * .42f).dp).verticalScroll(rememberScrollState())) {
            map(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(155.dp).clip(RoundedCornerShape(13.dp)))
            details()
        }
    }
}
