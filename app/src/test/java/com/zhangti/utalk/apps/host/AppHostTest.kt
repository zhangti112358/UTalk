package com.zhangti.utalk.apps.host

import org.junit.Assert.*
import org.junit.Test

class AppHostTest {
    @Test fun contactsUseFullScreenAndKeepRide() {
        val host = AppHost()
        host.display(AppId.DIDI, Display.EXPANDED)
        host.display(AppId.CONTACTS, Display.EXPANDED)
        assertEquals(AppId.CONTACTS, host.state.value.full)
        assertEquals(Display.COMPACT, host.state.value[AppId.DIDI])
        host.back()
        assertEquals(Display.COMPACT, host.state.value[AppId.CONTACTS])
    }

    @Test fun matchingOrderSurvivesMapAndBack() {
        val host = AppHost()
        host.display(AppId.DIDI, Display.EXPANDED)
        host.display(AppId.MAP, Display.FULL)
        assertEquals(Display.COMPACT, host.state.value[AppId.DIDI])
        assertEquals(AppId.MAP, host.state.value.full)
        host.back()
        assertEquals(Display.EXPANDED, host.state.value[AppId.MAP])
        host.back()
        assertNull(host.state.value.active)
        assertEquals(2, host.state.value.visible.size)
        host.display(AppId.DIDI, Display.EXPANDED)
        assertEquals(Display.HIDDEN, host.state.value[AppId.MAP])
        host.display(AppId.DIDI, Display.HIDDEN)
        host.display(AppId.MAP, Display.EXPANDED)
        assertEquals(listOf(AppId.MAP), host.state.value.visible)
    }

    @Test fun transitionsNeverShowTwoOpenApps() {
        val host = AppHost()
        for (a in Display.entries) for (b in Display.entries) {
            host.display(AppId.MAP, a)
            host.display(AppId.DIDI, b)
            assertTrue(host.state.value.modes.values.count { it.open } <= 1)
        }
    }
}
