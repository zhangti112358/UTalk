package com.zhangti.utalk.contacts

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.zhangti.utalk.agent.tool.contacts.contactTools
import com.zhangti.utalk.personal.database.PersonalDatabase
import com.zhangti.utalk.personal.contacts.Person
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class PersonalDatabaseTest {
    @Test fun migrateOnceAndEditRelations() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-${UUID.randomUUID()}.db"
        val old = "old-$name"
        try {
            ctx.openOrCreateDatabase(old, Context.MODE_PRIVATE, null).use {
                it.execSQL("""CREATE TABLE places(id TEXT PRIMARY KEY, name TEXT, lat REAL, lng REAL,
                    aliases TEXT, address TEXT, description TEXT, pinned INTEGER, created INTEGER, updated INTEGER)""")
                it.execSQL("""INSERT INTO places VALUES('a','小院',39.123456789,116.8,'["院子"]','地址','描述',1,22,44)""")
            }
            PersonalDatabase(ctx, name, old).use { db ->
                val place = db.places.places.value.single()
                assertEquals("a", place.id)
                assertEquals(39.123456789, place.point.lat, 0.0)
                assertEquals(listOf("院子"), place.aliases)
                assertTrue(place.pinned && place.updatedAt == 44L)
                val tools = contactTools(db, false).associateBy { it.definition.name }
                assertEquals("contact_search", contactTools(db, true).single().definition.name)
                tools.getValue("contact_save").call(mapOf("name" to "样例", "is_self" to true,
                    "methods" to listOf(mapOf("type" to "email", "value" to "a@example.org", "default" to true)),
                    "links" to listOf(mapOf("place_id" to "a", "label" to "家"))))
                val p = db.contacts.people.value.single()
                assertTrue(p.isSelf && p.pinned)
                assertTrue(runCatching { db.contacts.add(Person("本人", isSelf = true)) }.isFailure)
                val lookup = tools.getValue("contact_search")
                val summary = lookup.call(emptyMap())
                assertFalse((summary.content.single() as TextContent).text.contains("@"))
                val full = lookup.call(mapOf("is_self" to true, "include_methods" to true))
                assertTrue((full.content.single() as TextContent).text.contains("a@example.org"))
                tools.getValue("contact_update").call(mapOf("id" to p.id, "aliases" to listOf("别名"),
                    "methods" to listOf(mapOf("type" to "email", "value" to "b@example.org", "default" to true))))
                val changed = db.contacts.people.value.single()
                assertTrue(changed.matches("别名") && changed.links.single().placeId == place.id)
                assertEquals("b@example.org", changed.methods.single { it.isDefault }.value)
                assertTrue(runCatching {
                    db.contacts.update(p.id) { it.copy(methods = it.methods + it.methods.first().copy(value = "new")) }
                }.isFailure)
                assertEquals(changed, db.contacts.people.value.single())
            }
            PersonalDatabase(ctx, name, old).use { db ->
                val p = db.contacts.people.value.single()
                assertEquals(2, p.methods.size)
                assertEquals(1, p.links.size)
                db.places.delete("a")
                assertTrue(db.contacts.people.value.single().links.isEmpty())
                contactTools(db, false).single { it.definition.name == "contact_delete" }.call(mapOf("id" to p.id))
                assertTrue(db.contacts.people.value.isEmpty())
                db.readableDatabase.rawQuery("SELECT count(*) FROM methods", null).use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            }
            PersonalDatabase(ctx, name, old).use { assertTrue(it.places.places.value.isEmpty()) }
            assertTrue(ctx.getDatabasePath(old).exists())
        } finally {
            ctx.deleteDatabase(name)
            ctx.deleteDatabase(old)
        }
    }
}
