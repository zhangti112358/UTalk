package com.zhangti.utalk.apps.host

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppId(val title: String, val persistent: Boolean = false) {
    MAP("地图"), DIDI("滴滴", true), CONTACTS("联系人")
}

enum class Display(val title: String) {
    HIDDEN("隐藏"), COMPACT("收起"), EXPANDED("展开"), FULL("全屏");
    val open get() = this == EXPANDED || this == FULL
}

data class Layout(val modes: Map<AppId, Display> = emptyMap()) {
    operator fun get(id: AppId) = modes[id] ?: Display.HIDDEN
    val active get() = modes.keys.firstOrNull { this[it].open }
    val full get() = active?.takeIf { this[it] == Display.FULL }
    val visible get() = modes.keys.sortedBy { this[it].open }
}

/** 界面转换不调用业务操作。隐藏不会取消订单，也不会清除地图。 */
class AppHost {
    private val current = MutableStateFlow(Layout())
    val state = current.asStateFlow()

    @Synchronized
    fun display(id: AppId, mode: Display) {
        val next = current.value.modes.toMutableMap()
        if (mode.open) {
            for (other in next.keys.toList()) {
                if (other == id) continue
                if (other.persistent) next[other] = Display.COMPACT else next.remove(other)
            }
        }
        if (mode == Display.HIDDEN) next.remove(id) else next[id] = if (id == AppId.CONTACTS && mode.open) Display.FULL else mode
        current.value = Layout(next)
    }

    @Synchronized
    fun back() {
        val id = current.value.active ?: return
        display(id, if (id != AppId.CONTACTS && current.value.full != null) Display.EXPANDED else Display.COMPACT)
    }
}
