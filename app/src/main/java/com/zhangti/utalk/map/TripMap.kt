package com.zhangti.utalk.map

import android.animation.ValueAnimator
import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.animation.LinearInterpolator
import kotlinx.coroutines.delay
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.viewinterop.AndroidView
import com.amap.api.maps.*
import com.amap.api.maps.model.*
import com.zhangti.utalk.KeyNames
import com.zhangti.utalk.location.Point
import com.zhangti.utalk.settings.SettingsRepository

/** 无中心点时 zoom 代表相对全图的缩放级数。version 只在主动调整视野时变化。 */
data class MapCamera(
    val center: Point? = null,
    val zoom: Float = 0f,
    val version: Long = 0,
    val east: Int = 0,
    val south: Int = 0,
)

data class MapPin(val label: String, val point: Point, val color: Int, val accuracy: Float? = null,
                  val vehicle: Boolean = false, val bearing: Float? = null)

@Composable
fun TripMap(pins: List<MapPin>, interactive: Boolean, foreground: Boolean, modifier: Modifier,
    viewport: ViewportMode = ViewportMode.FIT, followLabel: String? = null,
    line: List<Point> = emptyList(), camera: MapCamera = MapCamera(),
    pickCenter: ((Point) -> Unit)? = null,
    onCamera: (MapCamera) -> Unit = {}, enlarge: (() -> Unit)? = null) {
    val context = LocalContext.current
    val changed by rememberUpdatedState(onCamera)
    val apiKey = remember(foreground) { SettingsRepository.resolvedKey(KeyNames.AMAP_ANDROID) }
    val prefs = remember { context.getSharedPreferences("map_privacy", Context.MODE_PRIVATE) }
    var consent by remember { mutableStateOf(prefs.getBoolean("accepted_v1", false)) }
    var show by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    if (show) AlertDialog(
        onDismissRequest = { show = false },
        title = { Text("地图隐私说明") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("为了展示地点与规划路线，UTalk 使用北京高德图强科技有限公司的高德开放平台地图 SDK 合包。经你同意后才初始化。定位由 Android 系统提供。\n\n合包可能在本机采集经纬度、搜索词、IP、GNSS、网络类型、Wi-Fi 状态与参数（列表、信号、网关、SSID、BSSID）、基站、传感器（矢量、加速度、压力、方向、地磁）、设备信号、OAID、应用名与版本、设备品牌型号、系统、运营商及屏幕分辨率。不同功能采集范围不同。")
                TextButton(onClick = { uri.openUri("https://lbs.amap.com/pages/privacy/") }) {
                    Text("高德地图开放平台隐私权政策")
                }
            }
        },
        confirmButton = { TextButton(onClick = {
            prefs.edit().putBoolean("accepted_v1", true).apply()
            consent = true
            show = false
        }) { Text("同意并启用") } },
        dismissButton = { TextButton(onClick = { show = false }) { Text("暂不启用") } }
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            apiKey.isBlank() -> Text("请在设置中填写高德 Android 地图 Key")
            !consent -> OutlinedButton(onClick = { show = true }) { Text("启用高德地图") }
            pins.isEmpty() -> Text("等待位置更新…")
            else -> key(apiKey, viewport, interactive, followLabel) {
                val layer = remember {
                    runCatching { MapLayer(context, apiKey, interactive, viewport, followLabel) { changed(it) } }.getOrNull()
                }
                if (layer == null) Text("地图加载失败，请检查配置")
                else {
                    DisposableEffect(layer) { onDispose { layer.destroy() } }
                    LaunchedEffect(layer, foreground, layer.mode) {
                        if (foreground && layer.mode == ViewportMode.SMART_FIT) while (true) {
                            delay(1000)
                            layer.checkBounds()
                        }
                    }
                    DisposableEffect(foreground, layer) {
                        if (foreground) layer.view.onResume()
                        onDispose { if (foreground) layer.view.onPause() }
                    }
                    AndroidView(factory = { layer.view }, modifier = Modifier.fillMaxSize(),
                        update = { layer.render(pins, line, camera) })
                    if (enlarge != null) {
                        Box(Modifier.fillMaxSize().clickable(onClick = enlarge))
                        FilledTonalButton(onClick = enlarge, modifier = Modifier.align(Alignment.BottomEnd)) {
                            Text("放大")
                        }
                    }
                    if (pickCenter != null) {
                        androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                            drawCircle(androidx.compose.ui.graphics.Color.White)
                            drawCircle(androidx.compose.ui.graphics.Color(0xFFBD3929), radius = 9.dp.toPx())
                            drawCircle(androidx.compose.ui.graphics.Color.White, radius = 3.dp.toPx())
                        }
                        Button(onClick = { pickCenter(layer.center()) }, enabled = layer.loaded,
                            modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 8.dp)) {
                            Text("选定中心点")
                        }
                    }
                    if (interactive && followLabel != null) {
                        Row(Modifier.align(Alignment.TopEnd).padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(selected = layer.mode == ViewportMode.SMART_FIT,
                                onClick = layer::fit, label = { Text("全程") },
                                colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface))
                            FilterChip(selected = layer.mode == ViewportMode.FOLLOW,
                                enabled = pins.any { it.label == followLabel }, onClick = layer::follow,
                                label = { Text("跟随") },
                                colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface))
                        }
                    } else if (interactive) FilledTonalButton(onClick = layer::fit,
                        modifier = Modifier.align(Alignment.TopEnd)) { Text("看全图") }
                }
            }
        }
    }
}

private fun Point.latLng() = LatLng(lat, lng)

private class MapLayer(context: Context, key: String, private val interactive: Boolean,
                       private val initialMode: ViewportMode, private val followLabel: String?,
                       private val changed: (MapCamera) -> Unit) {
    private val dp = context.resources.displayMetrics.density
    val view: TextureMapView
    private val map: AMap
    private var last = emptyList<MapPin>()
    private val markers = mutableMapOf<String, Marker>()
    private var circle: Circle? = null
    var mode by mutableStateOf(initialMode)
        private set
    private val viewport = ViewportController()
    private val animators = mutableMapOf<String, ValueAnimator>()
    private var framedPins = emptyList<Point>()
    var loaded by mutableStateOf(false)
        private set
    fun center() = map.cameraPosition.target.let { Point(it.latitude, it.longitude) }
    private var route: Polyline? = null
    private var points = emptyList<Point>()
    private var target = MapCamera()

    init {
        MapsInitializer.updatePrivacyShow(context, true, true)
        MapsInitializer.updatePrivacyAgree(context, true)
        MapsInitializer.setApiKey(key)
        view = TextureMapView(context).apply { onCreate(null) }
        map = view.map
        map.uiSettings.apply {
            setAllGesturesEnabled(interactive)
            isTiltGesturesEnabled = false
            isRotateGesturesEnabled = false
            isZoomControlsEnabled = false
            isCompassEnabled = false
        }
        map.setOnMapLoadedListener {
            loaded = true
            frame()
        }
        if (interactive) {
            map.setOnMapTouchListener { event ->
                if (event.actionMasked == MotionEvent.ACTION_MOVE || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    if (mode != ViewportMode.MANUAL) map.stopAnimation()
                    mode = ViewportMode.MANUAL
                }
            }
            map.setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
                override fun onCameraChange(position: CameraPosition) = Unit
                override fun onCameraChangeFinish(position: CameraPosition) {
                    if (mode == ViewportMode.MANUAL) changed(MapCamera(Point(position.target.latitude, position.target.longitude),
                        position.zoom, target.version))
                }
            })
        }
        view.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r-l != oldR-oldL || b-t != oldB-oldT) frame()
        }
    }

    fun destroy() {
        loaded = false
        animators.values.forEach { it.cancel() }
        view.onDestroy()
    }

    fun fit() {
        mode = initialMode
        target = MapCamera(version = target.version)
        changed(target)
        frame()
    }

    fun follow() {
        mode = ViewportMode.FOLLOW
        frame(animate = true)
    }

    fun checkBounds() {
        if (!loaded || mode != ViewportMode.SMART_FIT || view.width == 0 || view.height == 0) return
        val positions = last.map { it.point }
        if (positions == framedPins) {
            viewport.resetApproach()
            return
        }
        val screen = positions.map {
            val p = map.projection.toScreenLocation(it.latLng()) ?: return
            ScreenPoint(p.x.toDouble() / view.width, p.y.toDouble() / view.height)
        }
        if (viewport.shouldFit(SystemClock.elapsedRealtime(), positions, screen)) frame(animate = true)
    }

    private fun frame(animate: Boolean = false) {
        if (mode == ViewportMode.MANUAL || last.isEmpty() || view.width == 0 || view.height == 0) return
        if (mode == ViewportMode.FOLLOW) {
            val vehicle = last.firstOrNull { it.label == followLabel } ?: return
            move(CameraUpdateFactory.newLatLngZoom(vehicle.point.latLng(), 17f), animate)
            return
        }
        framedPins = last.map { it.point }
        viewport.framed(SystemClock.elapsedRealtime(), framedPins)
        val center = target.center
        if (center != null) map.moveCamera(CameraUpdateFactory.newLatLngZoom(center.latLng(), target.zoom))
        else fitPoints(animate)
        if (target.east != 0 || target.south != 0) {
            map.moveCamera(CameraUpdateFactory.scrollBy(view.width * .25f * target.east, view.height * .25f * target.south))
        }
    }

    private fun move(update: CameraUpdate, animate: Boolean) {
        if (animate && loaded) map.animateCamera(update, 500L, null) else map.moveCamera(update)
    }

    private fun fitPoints(animate: Boolean) {
        val bounds = LatLngBounds.builder().apply {
            last.forEach { include(it.point.latLng()) }
            points.forEach { include(it.latLng()) }
        }.build()
        val update = if (AMapUtils.calculateLineDistance(bounds.southwest, bounds.northeast) < 70)
            CameraUpdateFactory.newLatLngZoom(LatLng((bounds.southwest.latitude + bounds.northeast.latitude) / 2,
                (bounds.southwest.longitude + bounds.northeast.longitude) / 2), 17f)
        else if (mode == ViewportMode.SMART_FIT) {
            val x = (view.width * .21).toInt()
            val y = (view.height * .21).toInt()
            CameraUpdateFactory.newLatLngBoundsRect(bounds, x, x, y, y)
        } else CameraUpdateFactory.newLatLngBounds(bounds, view.width, view.height, (40 * dp).toInt())
        move(update, animate)
        if (target.zoom != 0f) map.moveCamera(CameraUpdateFactory.zoomBy(target.zoom))
    }

    fun render(pins: List<MapPin>, line: List<Point>, camera: MapCamera) {
        val reset = last.isEmpty() || target.version != camera.version
        if (reset) {
            target = camera
            mode = initialMode
        }
        val displayPins = if (initialMode != ViewportMode.SMART_FIT) pins else pins.map { pin ->
            if (pin.accuracy == null) pin else pin.copy(point = stablePoint(
                last.firstOrNull { it.label == pin.label }?.point, pin.point))
        }
        if (!reset && last == displayPins && points == line) return
        if (points != line) {
            points = line
            route?.remove()
            route = if (line.isEmpty()) null else map.addPolyline(PolylineOptions()
                .addAll(line.map { it.latLng() }).color(0xFF176ACB.toInt()).width(5f * dp))
        }
        val previous = last
        last = displayPins
        for (missing in markers.keys - last.map { it.label }.toSet()) {
            animators.remove(missing)?.cancel()
            markers.remove(missing)?.remove()
        }
        val fix = last.firstOrNull { it.accuracy != null }
        if (fix == null) {
            circle?.remove()
            circle = null
        } else {
            val radius = requireNotNull(fix.accuracy).toDouble()
            val area = circle ?: map.addCircle(CircleOptions().center(fix.point.latLng()).radius(radius)
                .fillColor(0x22326BFA).strokeColor(0x55326BFA).strokeWidth(dp)).also { circle = it }
            area.radius = radius
        }
        last.forEach { pin ->
            val position = pin.point.latLng()
            val marker = markers.getOrPut(pin.label) {
                map.addMarker(MarkerOptions().position(position).anchor(.5f, if (pin.vehicle) .5f else 1f).icon(icon(pin)))
            }
            val old = previous.find { it.label == pin.label }
            if (old != null && (old.color != pin.color || (old.bearing == null) != (pin.bearing == null))) {
                marker.setIcon(icon(pin))
            }
            if (pin.vehicle) marker.rotateAngle = -(pin.bearing ?: 0f)
            if (old != null && old.point != pin.point) {
                animatePin(marker, pin, position)
            }
        }
        when {
            mode == ViewportMode.MANUAL -> Unit
            reset || mode == ViewportMode.FIT -> frame()
            mode == ViewportMode.FOLLOW -> {
                val vehicle = last.firstOrNull { it.label == followLabel }
                if (vehicle == null) fit()
                else if (vehicle.point != previous.firstOrNull { it.label == followLabel }?.point) frame(true)
            }
            else -> checkBounds()
        }
    }

    private fun animatePin(marker: Marker, pin: MapPin, end: LatLng) {
        animators.remove(pin.label)?.cancel()
        val start = marker.position
        fun place(point: LatLng) {
            marker.position = point
            if (pin.accuracy != null) circle?.center = point
        }
        if (!loaded || AMapUtils.calculateLineDistance(start, end) > 1000) {
            place(end)
            return
        }
        animators[pin.label] = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 800
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedFraction
                place(LatLng(start.latitude + (end.latitude - start.latitude) * t,
                    start.longitude + (end.longitude - start.longitude) * t))
            }
            start()
        }
    }

    private fun icon(pin: MapPin): BitmapDescriptor {
        if (pin.vehicle) return vehicleIcon(dp, pin.color, pin.bearing != null)
        val w = 34 * dp
        val image = Bitmap.createBitmap(w.toInt(), w.toInt(), Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(image).apply {
            paint.color = android.graphics.Color.WHITE
            drawCircle(w/2, 15*dp, 15*dp, paint)
            paint.color = pin.color
            drawCircle(w/2, 15*dp, 13*dp, paint)
            drawCircle(w/2, 30*dp, 3*dp, paint)
            paint.color = android.graphics.Color.WHITE
            paint.textSize = 12*dp
            paint.textAlign = Paint.Align.CENTER
            paint.isFakeBoldText = true
            drawText(pin.label, w/2, 19*dp, paint)
        }
        return BitmapDescriptorFactory.fromBitmap(image)
    }
}
