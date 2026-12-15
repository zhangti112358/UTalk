package com.zhangti.utalk.apps.maps

import com.zhangti.utalk.agent.tool.execution.ToolArguments
import com.zhangti.utalk.apps.host.*
import com.zhangti.utalk.location.*
import com.zhangti.utalk.map.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class MapAppTest {
    private val source = CurrentLocationSource { DeviceLocation(39.9,116.3,9f,"gps",1000) }
    private val planner = RoutePlanner { a, b, walk -> Route(listOf(a,b), 1000, if (walk) 600 else 120) }
    private val points = listOf(Place("甲",Point(39.8,116.3)),Place("乙",Point(39.9,116.4)))

    @Test fun hideRetainsRouteAndFocus() = runBlocking {
        val map = MapApp(source, planner)
        AppWorkspace(null, map).use { apps ->
            val tools = appTools(apps).associateBy { it.definition.name }
            val args = ToolArguments.parse("""{"action":"walk","places":[{"name":"甲","location":"116.3,39.8"},{"name":"乙","location":"116.4,39.9"}]}""")
            tools.getValue("map_show").call(args)
            assertEquals(points,map.state.value.places)
            assertEquals(600,map.state.value.route?.seconds)
            map.camera("focus",2)
            map.camera("zoom_out")
            assertEquals(points[1].point,map.state.value.camera.center)
            assertEquals(16f,map.state.value.camera.zoom)
            tools.getValue("app_display").call(mapOf("action" to "hide"))
            assertTrue(apps.summary().contains("地图隐藏"))
            apps.display(AppId.MAP,Display.FULL)
            assertEquals(600,map.state.value.route?.seconds)
            assertEquals(AppId.MAP,apps.host.state.value.full)
            apps.showMap(MapMode.DRIVE,points)
            assertEquals(120,map.state.value.route?.seconds)
            assertEquals(AppId.MAP,apps.host.state.value.full)
        }
    }

    @Test fun slowLocationCannotOverwriteNewPlaces() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val map = MapApp(CurrentLocationSource { gate.await(); source.read() }, planner)
        val old = async(start = CoroutineStart.UNDISPATCHED) { runCatching { map.show(MapMode.HERE) } }
        map.show(MapMode.PLACES, points)
        gate.complete(Unit)
        assertTrue(old.await().isFailure)
        assertEquals(points, map.state.value.places)
        map.camera("focus",1)
        val scene = map.state.value
        map.rememberCamera(scene.revision, MapCamera(version = scene.camera.version))
        assertNull(map.state.value.selected)
        map.camera("east")
        assertEquals(1,map.state.value.camera.east)
        map.camera("fit")
        assertEquals(0,map.state.value.camera.east)
    }

    @Test fun failedRouteHasNoInventedLine() = runBlocking {
        val map = MapApp(source, RoutePlanner { _,_,_ -> error("未授权") })
        assertTrue(runCatching { map.show(MapMode.WALK,points) }.isFailure)
        assertNull(map.state.value.route)
        assertEquals("未授权",map.state.value.error)
    }
}
