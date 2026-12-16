package com.zhangti.utalk.personal.contacts

import android.database.Cursor
import com.zhangti.utalk.personal.database.PersonalDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

class ContactRepository internal constructor(private val db: PersonalDatabase) {
    private val sql get() = db.writableDatabase
    private val current = MutableStateFlow(readAll())
    val people = current.asStateFlow()

    private fun <T> rows(query: String, read: (Cursor) -> T) =
        sql.rawQuery(query, null).use { c -> buildList { while (c.moveToNext()) add(read(c)) } }

    private fun readAll(): List<Person> {
        val methods = rows("SELECT person_id,type,value,label,description,is_default,id FROM methods ORDER BY rowid") {
            it.getString(0) to ContactMethod(it.getString(1), it.getString(2), it.getString(3),
                it.getString(4), it.getInt(5) != 0, it.getString(6))
        }.groupBy({ it.first }, { it.second })
        val links = rows("SELECT person_id,place_id,label,description FROM person_places ORDER BY rowid") {
            it.getString(0) to PersonPlace(it.getString(1), it.getString(2), it.getString(3))
        }.groupBy({ it.first }, { it.second })
        return rows("""SELECT id,name,aliases,description,is_self,pinned,created,updated FROM persons
            ORDER BY is_self DESC,pinned DESC,name COLLATE NOCASE""") { c ->
            val id = c.getString(0)
            val aliases = JSONArray(c.getString(2))
            Person(c.getString(1), List(aliases.length()) { aliases.getString(it) }, c.getString(3),
                c.getInt(4) != 0, c.getInt(5) != 0, methods[id].orEmpty(), links[id].orEmpty(),
                id, c.getLong(6), c.getLong(7))
        }
    }

    internal fun reload() { current.value = readAll() }

    private fun find(id: String) = current.value.firstOrNull { it.id == id } ?: error("联系人不存在，请重新查询")
    suspend fun add(person: Person) = db.write {
        require(!person.isSelf || current.value.none { it.isSelf }) { "我的资料已存在，请编辑" }
        persist(person.normalized(), false)
    }

    suspend fun update(id: String, change: (Person) -> Person) = db.write {
        val old = find(id)
        val next = change(old).copy(id = old.id, createdAt = old.createdAt, isSelf = old.isSelf,
            updatedAt = maxOf(old.updatedAt + 1, System.currentTimeMillis()))
        persist(next.normalized(), true)
    }

    suspend fun delete(id: String, expected: Person? = null) = db.write {
        val person = find(id)
        check(expected == null || person == expected) { "资料有变化，请重新打开" }
        check(sql.delete("persons", "id=?", arrayOf(id)) == 1)
        reload()
        person
    }

    private fun persist(p: Person, editing: Boolean): Person {
        require(p.links.all { link -> db.places.places.value.any { it.id == link.placeId } }) { "关联的收藏不存在" }
        val database = sql
        database.beginTransaction()
        try {
            val values = arrayOf<Any>(p.name, JSONArray(p.aliases).toString(), p.description, p.isSelf, p.pinned,
                p.createdAt, p.updatedAt, p.id)
            if (editing) {
                database.execSQL("""UPDATE persons SET name=?, aliases=?, description=?, is_self=?, pinned=?,
                    created=?, updated=? WHERE id=?""", values)
                database.delete("methods", "person_id=?", arrayOf(p.id))
                database.delete("person_places", "person_id=?", arrayOf(p.id))
            } else database.execSQL("""INSERT INTO persons(name,aliases,description,is_self,pinned,created,updated,id)
                VALUES(?,?,?,?,?,?,?,?)""", values)
            p.methods.forEach {
                database.execSQL("INSERT INTO methods VALUES(?,?,?,?,?,?,?)",
                    arrayOf<Any>(it.id, p.id, it.type, it.value, it.label, it.description, it.isDefault))
            }
            p.links.forEach {
                database.execSQL("INSERT INTO person_places VALUES(?,?,?,?)",
                    arrayOf(p.id, it.placeId, it.label, it.description))
            }
            database.setTransactionSuccessful()
        } finally { database.endTransaction() }
        reload()
        return p
    }
}
