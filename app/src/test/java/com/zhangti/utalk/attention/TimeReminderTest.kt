package com.zhangti.utalk.attention

import com.zhangti.utalk.attention.trigger.TimeReminder
import com.zhangti.utalk.attention.trigger.TimeAction
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class TimeReminderTest {
    private val now = Instant.parse("2026-12-15T00:00:00Z")

    @Test fun legacyTimersStayDirectAndTaskSurvivesEdits() {
        val legacy = TimeReminder.decode("""{"id":"a","revision":"r","at":1,"content":"喝水"}""")
        assertEquals(TimeAction.NOTIFY, legacy.action)
        val task = TimeReminder.from(mapOf("seconds" to 10, "action" to "agent", "content" to "查询新闻"),
            now = now, sourceSessionId = "origin")
        val edited = TimeReminder.from(mapOf("seconds" to 20), task, now)
        assertEquals(TimeAction.AGENT, edited.action)
        assertEquals("origin", edited.sourceSessionId)
        val done = edited.copy(result = "已查到新闻")
        assertEquals(done, TimeReminder.decode(done.encode()))
    }

    @Test fun delayAndReschedule() {
        val first = TimeReminder.from(mapOf("seconds" to 60L, "content" to "喝水"), now = now)
        assertEquals(now.plusSeconds(60).toEpochMilli(), first.at)
        val second = TimeReminder.from(mapOf("time" to "2026-12-16T09:00:00+08:00"), first, now)
        assertEquals(Instant.parse("2026-12-16T01:00:00Z").toEpochMilli(), second.at)
        assertEquals(first.id, second.id)
        assertNotEquals(first.revision, second.revision)
        assertEquals("喝水", second.content)
        assertEquals(second, TimeReminder.decode(second.encode()))
        assertEquals(second.at, TimeReminder.from(mapOf("content" to "开会"), second, now).at)
    }

    @Test fun rejectInvalidOrAmbiguousTime() {
        for (invalid in listOf(mapOf("seconds" to 0), mapOf("seconds" to -1),
            mapOf("time" to "2025-01-01T00:00:00Z"), mapOf("time" to "bad"),
            mapOf("seconds" to 10, "time" to "2026-12-16T09:00:00+08:00"))) {
            assertThrows(IllegalArgumentException::class.java) {
                TimeReminder.from(invalid + ("content" to "喝水"), now = now)
            }
        }
    }
}
