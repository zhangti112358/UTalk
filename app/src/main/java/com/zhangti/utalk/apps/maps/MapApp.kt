package com.zhangti.utalk.apps.maps

import com.zhangti.utalk.location.CurrentLocationSource
import com.zhangti.utalk.location.Point
import com.zhangti.utalk.location.phonePoint
import com.zhangti.utalk.map.MapCamera
import com.zhangti.utalk.map.Route
import com.zhangti.utalk.map.RoutePlanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class Place(val name: String, val point: Point, val accuracy: Float? = null)
enum class MapMode(val label: String) {
    HERE("我的位置"), PLACES("地点"), WALK("步行"), DRIVE("驾车");
    val routing get() = this == WALK || this == DRIVE
}

data class MapScene(
    val mode: MapMode = MapMode.HERE,
    val places: List<Place> = emptyList(),
    val route: Route? = null,
    val camera: MapCamera = MapCamera(),
    val selected: Int? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val revision: Long = 0,
) {
    val cardTitle get() = if (route == null) title else "${mode.label} ${route.compact}"

    val title get() = when {
        loading -> if (mode == MapMode.HERE) "正在定位…" else "正在规划${mode.label}路线…"
        error != null -> "${mode.label} · 待重试"
        mode.routing -> "${mode.label} · ${route?.description.orEmpty()}"
        selected != null -> places[selected].name
        places.size > 1 -> "${places.size} 个地点"
        else -> places.firstOrNull()?.name ?: mode.label
    }
}

/** 会话内保存最近一张地图。只发布最新请求，慢定位或旧路线不能覆盖后续操作。 */
class MapApp(
    private val source: CurrentLocationSource,
    private val planner: RoutePlanner,
    val favorites: com.zhangti.utalk.personal.places.PlaceRepository? = null,
) {
    suspend fun locate(): Place {
        val fix = source.read()
        return Place("我的位置", phonePoint(fix.latitude, fix.longitude), fix.accuracyMeters)
    }

    private val current = MutableStateFlow(MapScene())
    val state = current.asStateFlow()

    suspend fun show(mode: MapMode, places: List<Place> = emptyList()): String {
        require(mode != MapMode.PLACES || places.size in 1..10) { "请提供 1 到 10 个地点" }
        require(!mode.routing || places.size == 2) { "路线需要起点和终点" }
        val scene = synchronized(this) {
            MapScene(mode, places, loading = true, revision = current.value.revision + 1).also { current.value = it }
        }
        val result = try {
            when {
                mode == MapMode.HERE -> scene.copy(places = listOf(locate()))
                mode.routing -> scene.copy(route = planner.plan(places.first().point, places.last().point, mode == MapMode.WALK))
                else -> scene
            }.copy(loading = false)
        } catch (e: CancellationException) {
            current.compareAndSet(scene, scene.copy(loading = false, error = "已中断，可重试"))
            throw e
        } catch (e: Exception) {
            val reason = when (e) {
                is IllegalStateException -> e.message ?: "暂时不可用"
                else -> "请检查网络或定位权限"
            }
            current.compareAndSet(scene, scene.copy(loading = false, error = reason))
            error(reason)
        }
        check(current.compareAndSet(scene, result)) { "已切换地图内容" }
        return result.title
    }

    fun camera(action: String, number: Int? = null) {
        current.update { scene ->
            check(!scene.loading && scene.places.isNotEmpty()) { "地图还没有可用地点" }
            val index = if (action == "focus") requireNotNull(number) { "请指定序号" } - 1 else null
            val camera = when (action) {
                "focus" -> MapCamera(requireNotNull(scene.places.getOrNull(index!!)) { "地点序号不存在" }.point, 17f)
                "fit" -> MapCamera()
                "east" -> scene.camera.copy(east = scene.camera.east + 1)
                "west" -> scene.camera.copy(east = scene.camera.east - 1)
                "north" -> scene.camera.copy(south = scene.camera.south - 1)
                "south" -> scene.camera.copy(south = scene.camera.south + 1)
                "zoom_in", "zoom_out" -> {
                    val delta = if (action == "zoom_in") 1f else -1f
                    scene.camera.copy(zoom = (scene.camera.zoom + delta).coerceIn(
                        if (scene.camera.center == null) -12f else 3f, 20f))
                }
                else -> error("未知地图操作")
            }
            scene.copy(camera = camera.copy(version = scene.camera.version + 1),
                selected = if (action.startsWith("zoom")) scene.selected else index)
        }
    }

    fun rememberCamera(revision: Long, position: MapCamera) {
        current.update { scene ->
            if (scene.loading || scene.revision != revision || scene.camera.version != position.version) scene
            else scene.copy(camera = position, selected = scene.selected.takeIf { position.center != null })
        }
    }

    fun summary(): String {
        val scene = state.value
        val names = scene.places.mapIndexed { i, place ->
            "${i+1}.${place.name}(${place.point.lng},${place.point.lat})"
        }.joinToString(" ")
        val camera = scene.camera
        val view = if (camera == MapCamera(version = camera.version)) null else
            "视野${camera.center?.let { "中心${it.lng},${it.lat}，级别" } ?: "相对全图缩放"}${camera.zoom}，向东${camera.east}格，向南${camera.south}格"
        return listOfNotNull(scene.title, names, scene.selected?.let { "已聚焦第${it+1}项" }, view, scene.error)
            .filter { it.isNotBlank() }.joinToString(" ")
    }
}
