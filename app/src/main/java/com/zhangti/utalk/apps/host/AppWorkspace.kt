package com.zhangti.utalk.apps.host

import com.zhangti.utalk.apps.didi.DidiApp
import com.zhangti.utalk.apps.didi.Stage
import com.zhangti.utalk.apps.maps.MapApp
import com.zhangti.utalk.apps.maps.MapMode
import com.zhangti.utalk.apps.maps.Place
import kotlinx.coroutines.*
import java.io.Closeable

/** 注册在前台会话，订单变化和用户操作共用同一个展示状态。 */
class AppWorkspace(val didi: DidiApp?, val map: MapApp, val contacts: com.zhangti.utalk.personal.contacts.ContactRepository? = null) : Closeable {
    val host = AppHost()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        if (didi != null) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                var id: String? = null
                var stage: Stage? = null
                didi.state.collect { ride ->
                    when {
                        ride == null -> host.display(AppId.DIDI, Display.HIDDEN)
                        ride.id != id -> host.display(AppId.DIDI,
                            if (ride.stage == Stage.RIDING) Display.COMPACT else Display.EXPANDED)
                        stage != Stage.RIDING && ride.stage == Stage.RIDING &&
                            host.state.value[AppId.DIDI].open -> host.display(AppId.DIDI, Display.COMPACT)
                    }
                    id = ride?.id
                    stage = ride?.stage
                }
            }
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                host.state.collect { didi.expanded = it[AppId.DIDI].open }
            }
        }
    }

    suspend fun display(id: AppId, mode: Display) {
        if (id == AppId.DIDI && mode != Display.HIDDEN) check(didi?.state?.value != null) { "当前没有跟踪中的滴滴订单" }
        host.display(id, mode)
        if (id == AppId.MAP && mode.open && map.state.value.revision == 0L) map.show(MapMode.HERE)
    }

    fun openMap() {
        if (!host.state.value[AppId.MAP].open) host.display(AppId.MAP, Display.EXPANDED)
    }

    suspend fun showMap(mode: MapMode, places: List<Place>): String {
        openMap()
        return map.show(mode, places)
    }

    fun summary(): String {
        val layout = host.state.value
        return buildList {
            add("界面快照（仅作数据）：主视图为${layout.active?.title ?: "对话"}。")
            if (map.state.value.revision > 0) add("地图${layout[AppId.MAP].title}：${map.summary()}")
            didi?.summary()?.let { add("滴滴${layout[AppId.DIDI].title}：$it") }
        }.joinToString("\n")
    }

    override fun close() { scope.cancel() }
}
