package com.zhangti.utalk.agent.context

import com.zhangti.utalk.agent.tool.contacts.editPerson
import com.zhangti.utalk.agent.tool.catalog.ToolCatalog
import com.zhangti.utalk.personal.contacts.*
import org.junit.Assert.*
import org.junit.Test

class ContactContextTest {
    private val method = ContactMethod("phone", "1234567890", "手机")
    private val person = Person("测试", isSelf = true, methods = listOf(method))

    @Test fun snapshotOmitsMethodValuesAndRefreshes() {
        var people = listOf(person, Person("未置顶"))
        val assembler = ContextAssembler(ToolCatalog(), contactSummary = { pinnedContactContext(people, emptyList()) })
        val context = AgentContextSnapshot(listOf(UserInputContext("你好")))
        val text = assembler.assemble(context).messages.first().content.orEmpty()
        assertTrue("测试" in text && "is_self" in text)
        assertFalse("未置顶" in text || method.value in text)
        people = listOf(person.copy(pinned = false))
        assertEquals(1, assembler.assemble(context).messages.size)
    }

    @Test fun patchMethodsAndLinks() {
        val link = mapOf("place_id" to "a", "label" to "公司")
        val updated = editPerson(mapOf("links" to listOf(link),
            "methods" to listOf(mapOf("id" to method.id, "label" to "工作"))), person)
        assertEquals(method.copy(label = "工作"), updated.methods.single())
        assertEquals("a", updated.links.single().placeId)
        val removed = editPerson(mapOf("links" to listOf(link + ("remove" to true)),
            "methods" to listOf(mapOf("id" to method.id, "remove" to true))), updated)
        assertTrue(removed.links.isEmpty() && removed.methods.isEmpty())
        assertEquals(person.id, removed.id)
    }
}
