package com.zhangti.utalk.attention

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.zhangti.utalk.attention.trigger.TimeTriggers
import org.junit.Assert.*
import org.junit.Test

class TimeTriggersTest {
    @Test fun changingAndCancellingOneTimerLeavesTheOtherIntact() {
        val timers = TimeTriggers.get(InstrumentationRegistry.getInstrumentation().targetContext)
        val tools = attentionTools(null, timers).associateBy { it.definition.name }
        val created = mutableSetOf<String>()
        val prefix = java.util.UUID.randomUUID().toString()
        kotlinx.coroutines.runBlocking {
            try {
                for (delay in listOf(3600L, 7200L)) {
                    val result = tools.getValue("attention_create").call(
                        mapOf("event" to "delay", "seconds" to delay, "content" to "$prefix-$delay")
                    )
                    assertFalse(result.isError == true)
                    created += timers.pending.value.single { it.content == "$prefix-$delay" }.id
                }
                val old = timers.pending.value.first { it.id in created }
                val updated = tools.getValue("attention_update").call(mapOf("id" to old.id, "seconds" to 9000L))
                assertFalse(updated.isError == true)
                val stale = Uri.parse("utalk://reminder/${old.id}/${old.revision}")
                assertNull(timers.receive(stale))
                assertTrue(timers.pending.value.single { it.id == old.id }.at > old.at)
                tools.getValue("attention_cancel").call(mapOf("id" to old.id))
                assertEquals(1, timers.pending.value.count { it.id in created })
                assertNull(timers.receive(stale))
            } finally {
                timers.pending.value.filter { it.id in created }.forEach { timers.cancel(it.id) }
            }
        }
    }
}
