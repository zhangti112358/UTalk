package com.zhangti.utalk.places

import androidx.test.platform.app.InstrumentationRegistry
import com.zhangti.utalk.agent.tool.places.placeTools
import com.zhangti.utalk.personal.database.PersonalDatabase
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlaceRepositoryTest {
    @Test fun toolsAndDatabase() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = "test-places-${java.util.UUID.randomUUID()}.db"
        try {
            val saved = PersonalDatabase(ctx, db).use { database ->
                val repo = database.places
                val tools = placeTools(repo, false).associateBy { it.definition.name }
                assertEquals("place_search", placeTools(repo, true).single().definition.name)
                tools.getValue("place_save").call(mapOf("name" to "样例", "location" to "116.1,39.2",
                    "aliases" to listOf("别称"), "description" to "记录"))
                val p = repo.places.value.single()
                val found = tools.getValue("place_search").call(mapOf("query" to "别称"))
                assertTrue((found.content.single() as TextContent).text.contains(p.id))
                tools.getValue("place_update").call(mapOf("id" to p.id, "pinned" to true))
                val changed = repo.places.value.single()
                assertEquals(p.copy(pinned = true, updatedAt = changed.updatedAt), changed)
                assertTrue(runCatching { repo.delete(p.id, p.updatedAt) }.isFailure)
                changed
            }
            PersonalDatabase(ctx, db).use { database ->
                val repo = database.places
                assertEquals(saved, repo.places.value.single())
                placeTools(repo, false).single { it.definition.name == "place_delete" }.call(mapOf("id" to saved.id))
                assertTrue(repo.places.value.isEmpty())
            }
            PersonalDatabase(ctx, db).use { assertTrue(it.places.places.value.isEmpty()) }
        } finally { ctx.deleteDatabase(db) }
    }
}
