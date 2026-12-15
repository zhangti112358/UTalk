package com.zhangti.utalk.apps.didi.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.location.Location
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhangti.utalk.apps.host.MapPanel
import androidx.core.content.ContextCompat
import com.zhangti.utalk.apps.didi.*
import com.zhangti.utalk.location.AndroidCurrentLocationSource
import com.zhangti.utalk.location.LocationPermissionGate
import com.zhangti.utalk.location.DeviceLocation
import com.zhangti.utalk.location.phonePoint
import com.zhangti.utalk.map.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch

@Composable
fun RideCard(app: DidiApp, foreground: Boolean, full: Boolean, enlarge: () -> Unit) {
    val current by app.state.collectAsState()
    val ride = current ?: return
    val rules by app.attention.rules.collectAsState()
    val context = LocalContext.current
    fun permitted() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    var precise by remember(foreground) { mutableStateOf(permitted()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        precise = permitted()
    }
    var fix by remember(ride.id) { mutableStateOf<DeviceLocation?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(foreground) {
        if (foreground) while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    var refreshAt by remember { mutableLongStateOf(0) }
    LaunchedEffect(ride.id, foreground, ride.stage, ride.stale, ride.plate, refreshAt) {
        if (foreground && !ride.stale && ride.stage in listOf(Stage.PICKUP, Stage.ARRIVED)) {
            while (true) {
                app.refreshDriver(ride.id)
                delay(10_000)
            }
        }
    }
    LaunchedEffect(ride.id, foreground, precise) {
        fix = null
        if (foreground && precise) {
            AndroidCurrentLocationSource(context, LocationPermissionGate { permitted() })
                .updates().catch { fix = null }.collect { fix = it }
        }
    }
    val valid = fix?.takeIf { now - it.timestampMillis < 25_000 }
    val phone = valid?.let { phonePoint(it.latitude, it.longitude) }
    val riding = ride.stage == Stage.RIDING
    val pins = ridePins(ride, valid, now)
    val details = @Composable {
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (ride.plate.isNotBlank() || ride.car.isNotBlank() || ride.name.isNotBlank() || ride.phone.isNotBlank()) Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (ride.plate.isNotBlank()) Text(ride.plate, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold)
                    val car = listOf(ride.car, ride.name).filter { it.isNotBlank() }.joinToString(" · ")
                    if (car.isNotEmpty()) Text(car, style = MaterialTheme.typography.bodyMedium)
                }
                if (!ride.stale && ride.phone.matches(Regex("""[+0-9 -]{5,24}"""))) {
                    TextButton(onClick = {
                        val dial = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", ride.phone, null))
                        runCatching { context.startActivity(dial) }.onFailure {
                            android.widget.Toast.makeText(context, "未找到拨号应用", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("联系司机") }
                }
            }
            val stop = if (riding) ride.destination else ride.pickup
            if (stop.isNotBlank()) Text((if (riding) "目的地 · " else "上车点 · ") + stop,
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!precise) TextButton(onClick = {
                permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }) { Text("开启精确定位，显示我的位置") }
            else {
                val hint = when {
                    valid == null -> "暂未获取我的位置"
                    riding -> "车辆位置来自手机 · 精度约 ${valid.accuracyMeters.toInt()} 米"
                    valid.accuracyMeters > 50 -> "定位精度约 ${valid.accuracyMeters.toInt()} 米，请核实位置"
                    !riding && ride.start != null && phone != null -> {
                        val distance = FloatArray(1)
                        Location.distanceBetween(phone.lat, phone.lng, ride.start.lat, ride.start.lng, distance)
                        val value = if (distance[0] < 1000) "${distance[0].toInt()} 米"
                        else java.lang.String.format(java.util.Locale.CHINA, "%.1f 公里", distance[0] / 1000)
                        "我距上车点直线约 $value"
                    }
                    else -> "定位精度约 ${valid.accuracyMeters.toInt()} 米"
                }
                Text(hint, style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val stamp = if (ride.stage in listOf(Stage.PICKUP, Stage.ARRIVED) && !ride.stale) {
                    if (pins.none { it.label == "车" }) "暂无司机位置"
                    else "司机位置 ${age(now, ride.driverAt)}"
                } else ""
                Text(listOf("订单 ${age(now, ride.updatedAt)}", stamp).filter { it.isNotBlank() }.joinToString(" · "),
                    Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(enabled = now - refreshAt > 3000, onClick = {
                    refreshAt = System.currentTimeMillis()
                    app.refreshOrder()
                }) { Text("刷新") }
            }
            if (rules.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rules.joinToString { it.description } + "提醒", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = app::cancelReminders) { Text("取消提醒") }
            }
        }
    }
    MapPanel(full, map = { modifier ->
        RideMap(ride, pins, full, foreground, modifier, enlarge)
    }, details = details)
}

private fun age(now: Long, time: Long): String = when {
    time == 0L -> "等待更新"
    now - time < 3000 -> "刚刚更新"
    else -> "${(now - time) / 1000} 秒前"
}
