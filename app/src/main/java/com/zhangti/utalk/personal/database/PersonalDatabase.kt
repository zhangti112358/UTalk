package com.zhangti.utalk.personal.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.zhangti.utalk.personal.contacts.ContactRepository
import com.zhangti.utalk.personal.places.PlaceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 构造和写入在 IO 线程。两个仓库共用写锁，外键级联后同步刷新联系人。 */
class PersonalDatabase internal constructor(
    private val context: Context, name: String, private val legacy: String? = null,
) : SQLiteOpenHelper(context.applicationContext, name, null, 1) {
    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE places (
            id TEXT PRIMARY KEY, name TEXT NOT NULL, lat REAL NOT NULL, lng REAL NOT NULL,
            aliases TEXT NOT NULL, address TEXT NOT NULL, description TEXT NOT NULL,
            pinned INTEGER NOT NULL, created INTEGER NOT NULL, updated INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE persons (
            id TEXT PRIMARY KEY, name TEXT NOT NULL, aliases TEXT NOT NULL, description TEXT NOT NULL,
            is_self INTEGER NOT NULL, pinned INTEGER NOT NULL, created INTEGER NOT NULL, updated INTEGER NOT NULL)""")
        db.execSQL("CREATE UNIQUE INDEX one_self ON persons(is_self) WHERE is_self=1")
        db.execSQL("""CREATE TABLE methods (
            id TEXT PRIMARY KEY, person_id TEXT NOT NULL REFERENCES persons(id) ON DELETE CASCADE,
            type TEXT NOT NULL, value TEXT NOT NULL, label TEXT NOT NULL, description TEXT NOT NULL,
            is_default INTEGER NOT NULL, UNIQUE(person_id,type,value))""")
        db.execSQL("CREATE UNIQUE INDEX preferred ON methods(person_id,type) WHERE is_default=1")
        db.execSQL("""CREATE TABLE person_places (
            person_id TEXT NOT NULL REFERENCES persons(id) ON DELETE CASCADE,
            place_id TEXT NOT NULL REFERENCES places(id) ON DELETE CASCADE,
            label TEXT NOT NULL, description TEXT NOT NULL, PRIMARY KEY(person_id,place_id,label))""")
        legacy?.let { context.getDatabasePath(it) }?.takeIf { it.exists() }?.let { file ->
            // SQLiteOpenHelper 在事务中执行 onCreate。校验不通过则回滚，旧库始终只读。
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) {
                error("原收藏库无法读取，已停止迁移")
            }.use { old ->
                check(old.isDatabaseIntegrityOk) { "原收藏库完整性检查失败" }
                val rows = placeRows(old)
                rows.forEach { row ->
                    db.execSQL("INSERT INTO places VALUES(?,?,?,?,?,?,?,?,?,?)", row.toTypedArray())
                }
                check(placeRows(db) == rows) { "收藏迁移校验失败" }
            }
        }
    }

    private fun placeRows(db: SQLiteDatabase) = db.rawQuery(
        "SELECT id,name,lat,lng,aliases,address,description,pinned,created,updated FROM places ORDER BY id", null
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(listOf<Any>(c.getString(0), c.getString(1), c.getDouble(2),
                c.getDouble(3), c.getString(4), c.getString(5), c.getString(6), c.getLong(7), c.getLong(8), c.getLong(9)))
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = error("未知个人数据库版本")

    val places = PlaceRepository(this)
    val contacts = ContactRepository(this)

    internal suspend fun <T> write(block: () -> T) = withContext(Dispatchers.IO) {
        synchronized(this@PersonalDatabase) { block() }
    }

    companion object {
        private var instance: PersonalDatabase? = null
        suspend fun get(context: Context) = withContext(Dispatchers.IO) {
            synchronized(this@Companion) {
                instance ?: PersonalDatabase(context.applicationContext, "personal.db", "places.db").also { instance = it }
            }
        }
    }
}
