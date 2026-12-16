package com.zhangti.utalk.agent.context

import com.zhangti.utalk.agent.tool.catalog.ToolCatalog
import com.zhangti.utalk.agent.tool.places.placeFrom
import com.zhangti.utalk.location.Point
import com.zhangti.utalk.personal.places.Place
import org.junit.Assert.*
import org.junit.Test

class PlaceContextTest {
    private val saved = Place("餐厅", Point(39.1, 116.2), listOf("午饭"), "东路", "靠窗", true)

    @Test fun livePinsDoNotAccumulate() {
        var places = listOf(saved, saved.copy(name = "普通收藏", pinned = false))
        val assembler = ContextAssembler(ToolCatalog(), placeSummary = { pinnedPlaceContext(places) })
        val snapshot = AgentContextSnapshot(listOf(UserInputContext("去吃饭")))
        val first = assembler.assemble(snapshot).messages.first().content.orEmpty()
        assertTrue(listOf("餐厅", "午饭", "东路", "靠窗", "116.2,39.1").all { it in first })
        assertFalse("普通收藏" in first)
        places = listOf(saved.copy(description = "二层"))
        val next = assembler.assemble(snapshot).messages
        assertEquals(2, next.size)
        assertFalse(next.first().content.orEmpty().contains("靠窗"))
        places = listOf(saved.copy(pinned = false))
        assertEquals(1, assembler.assemble(snapshot).messages.size)
    }

    @Test fun patchOnlyRequestedFields() {
        assertEquals(saved.copy(description = "西门"), placeFrom(mapOf("description" to "西门"), saved))
        assertEquals(saved.copy(pinned = false, aliases = emptyList()),
            placeFrom(mapOf("pinned" to false, "aliases" to emptyList<String>()), saved))
        assertTrue(saved.matches("午饭") && saved.matches("东路") && saved.matches("靠窗"))
    }

    @Test fun coordinatesUseMapOrder() {
        assertEquals(saved.point, placeFrom(mapOf("location" to "116.2,39.1", "name" to "餐厅")).point)
        for (invalid in listOf("39,116", "NaN,2", "2,3,4", "5,")) {
            assertTrue(runCatching { placeFrom(mapOf("location" to invalid), saved).normalized() }.isFailure)
        }
    }
}
