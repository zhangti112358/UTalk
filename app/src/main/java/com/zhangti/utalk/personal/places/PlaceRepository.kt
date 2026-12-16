package com.zhangti.utalk.personal.places

import android.content.ContentValues
import com.zhangti.utalk.personal.database.PersonalDatabase
import com.zhangti.utalk.location.Point
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** UI 和 Agent 共用同一实例。写入成功后再发布快照，模型组装无需读盘。 */
class PlaceRepository internal constructor(private val db: PersonalDatabase) {
    private val writableDatabase get() = db.writableDatabase
    private val current = MutableStateFlow(db.readableDatabase.rawQuery(
        "SELECT id,name,lat,lng,aliases,address,description,pinned,created,updated FROM places ORDER BY pinned DESC, updated DESC", null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                val aliases = JSONArray(cursor.getString(4))
                add(Place(cursor.getString(1), Point(cursor.getDouble(2), cursor.getDouble(3)),
                    List(aliases.length()) { aliases.getString(it) }, cursor.getString(5), cursor.getString(6),
                    cursor.getInt(7) != 0, cursor.getString(0), cursor.getLong(8), cursor.getLong(9)))
            }
        }
    })
    val places = current.asStateFlow()

    suspend fun add(place: Place) = db.write { persist(place.normalized(), false) }

    suspend fun update(id: String, change: (Place) -> Place) = db.write {
        val old = find(id)
        val next = change(old).normalized().copy(id = old.id, createdAt = old.createdAt,
            updatedAt = maxOf(old.updatedAt + 1, System.currentTimeMillis()))
        persist(next, true)
    }

    suspend fun delete(id: String, expected: Long? = null) = db.write {
        val old = find(id)
        check(expected == null || expected == old.updatedAt) { "地点已变化，请重新打开" }
        check(writableDatabase.delete("places", "id=?", arrayOf(id)) == 1)
        db.contacts.reload()
        current.value = current.value - old
        old
    }

    private fun find(id: String) = current.value.firstOrNull { it.id == id } ?: error("找不到收藏，请重新查询")
    private fun persist(p: Place, editing: Boolean): Place {
        require(current.value.none { it.id != p.id && it.name == p.name && it.point == p.point }) {
            "该位置已有同名收藏，请编辑已有地点"
        }
        val row = ContentValues().apply {
            put("id", p.id)
            put("name", p.name)
            put("lat", p.point.lat)
            put("lng", p.point.lng)
            put("aliases", JSONArray(p.aliases).toString())
            put("address", p.address)
            put("description", p.description)
            put("pinned", p.pinned)
            put("created", p.createdAt)
            put("updated", p.updatedAt)
        }
        if (editing) check(writableDatabase.update("places", row, "id=?", arrayOf(p.id)) == 1)
        else writableDatabase.insertOrThrow("places", null, row)
        current.value = (listOf(p) + current.value.filterNot { it.id == p.id }).sortedByDescending { it.pinned }
        return p
    }

}
