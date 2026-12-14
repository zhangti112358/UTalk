package com.zhangti.utalk.apps.didi.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.pm.PackageManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.zhangti.utalk.agent.tool.local.AndroidCurrentLocationSource
import com.zhangti.utalk.agent.tool.local.LocationPermissionGate
import com.zhangti.utalk.apps.didi.*
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max

@Composable
fun RideCard(app: DidiApp, foreground: Boolean) {
    val current by app.state.collectAsState()
    val ride = current ?: return
    val rules by app.attention.rules.collectAsState()
    var expanded by remember(ride.id) { mutableStateOf(app.expanded) }
    val context = LocalContext.current
    LaunchedEffect(ride.id, expanded, foreground, ride.stage, ride.stale) {
        if (!foreground || !expanded || ride.stale || ride.stage !in listOf(Stage.PICKUP, Stage.ARRIVED)) return@LaunchedEffect
        while (true) {
            app.refreshDriver(ride.id)
            delay(10_000)
        }
    }
    var precise by remember(foreground) {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        precise = it[Manifest.permission.ACCESS_FINE_LOCATION] == true
    }
    var phone by remember(ride.id) { mutableStateOf<Point?>(null) }
    LaunchedEffect(ride.id, expanded, foreground, ride.stage, precise) {
        phone = null
        if (!expanded || !foreground || !precise || ride.stage == Stage.RIDING) return@LaunchedEffect
        val source = AndroidCurrentLocationSource(context, LocationPermissionGate {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }, 6000)
        while (true) {
            phone = runCatching { source.read() }.getOrNull()?.let { phonePoint(it.latitude, it.longitude) }
            delay(10_000)
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            Row(Modifier.fillMaxWidth().clickable {
                expanded = !expanded
                app.expanded = expanded
            }.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("滴滴", color = Color(0xFFB44909), fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text(ride.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (expanded) "收起" else "展开", style = MaterialTheme.typography.labelLarge)
            }
            if (expanded) {
                Column(Modifier.heightIn(max = 265.dp).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (ride.stage != Stage.RIDING) {
                        Diagram(ride, phone)
                        if (!precise) TextButton(onClick = {
                            permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                        }) { Text("开启精确定位，显示我的位置") }
                    }
                    if (ride.plate.isNotBlank() || ride.car.isNotBlank()) {
                        Text(listOf(ride.plate, ride.car).filter(String::isNotBlank).joinToString("   "), fontWeight = FontWeight.Bold)
                    }
                    if (ride.pickup.isNotBlank()) Text(listOf(ride.pickup, ride.destination).filter(String::isNotBlank).joinToString(" → "),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (rules.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(rules.joinToString { it.description } + "提醒", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = app::cancelReminders) { Text("取消提醒") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Diagram(ride: Ride, phone: Point?) {
    val markers = listOfNotNull(
        ride.start?.let { Triple("上车点", it, Color(0xFF168469)) },
        phone?.let { Triple("我", it, Color(0xFF3267E3)) },
        ride.driver?.let { Triple("司机", it, Color(0xFFC65309)) },
    )
    if (markers.size < 2) {
        Text(if (ride.driver == null) "等待司机位置" else "等待手机精确定位", style = MaterialTheme.typography.bodySmall)
        return
    }
    val points = markers.map { it.second.relativeTo(markers.first().second) }
    Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFEAF1F2)) {
        Box {
            Canvas(Modifier.fillMaxWidth().height(116.dp)) {
                val centerX = (points.maxOf { it.east } + points.minOf { it.east }) / 2
                val centerY = (points.maxOf { it.north } + points.minOf { it.north }) / 2
                val scale = minOf((size.width / 2 - 24.dp.toPx()) / max(30.0, points.maxOf { abs(it.east - centerX) }),
                    (size.height / 2 - 17.dp.toPx()) / max(30.0, points.maxOf { abs(it.north - centerY) }))
                val offsets = points.map { center + Offset(((it.east - centerX)*scale).toFloat(), ((centerY - it.north)*scale).toFloat()) }
                val grid = 22.dp.toPx()
                for (i in 0..(size.width/grid).toInt()) drawLine(Color.White, Offset(i*grid, 0f), Offset(i*grid, size.height))
                for (i in 0..(size.height/grid).toInt()) drawLine(Color.White, Offset(0f, i*grid), Offset(size.width, i*grid))
                if (ride.driver != null) drawLine(Color(0xFF778D97), offsets.first(), offsets.last(), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 7f)))
                offsets.forEachIndexed { index, offset ->
                    val radius = (11 - index * 3).dp.toPx()
                    drawCircle(Color.White, radius + 1.dp.toPx(), offset)
                    drawCircle(markers[index].third, radius, offset, style = if (index == 0) Stroke(3.dp.toPx()) else androidx.compose.ui.graphics.drawscope.Fill)
                }
            }
            Text("↑ 北", Modifier.padding(8.dp), color = Color(0xFF486474), style = MaterialTheme.typography.labelSmall)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        markers.forEach { Text("● ${it.first}", color = it.third, style = MaterialTheme.typography.labelMedium) }
        Text(if (phone == null) "未获取手机位置" else "相对位置示意", style = MaterialTheme.typography.labelSmall)
    }
}
