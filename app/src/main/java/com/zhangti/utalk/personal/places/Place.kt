package com.zhangti.utalk.personal.places

import com.zhangti.utalk.location.Point
import java.util.UUID

/** 一个收藏对应一个高德坐标。用途、经验和与其他地点的关系留在描述中。 */
data class Place(
    val name: String,
    val point: Point,
    val aliases: List<String> = emptyList(),
    val address: String = "",
    val description: String = "",
    val pinned: Boolean = false,
    val id: String = UUID.randomUUID().toString(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
) {
    fun normalized(): Place {
        require(name.isNotBlank() && name.length <= 100) { "名称需要 1 到 100 个字符" }
        require(point.lat in -90.0..90.0 && point.lng in -180.0..180.0) { "请检查经度和纬度" }
        require(address.length <= 500 && description.length <= 2000) { "地址最多 500 字，描述最多 2000 字" }
        val names = aliases.map { it.trim() }.filter { it.isNotEmpty() && it != name.trim() }.distinct()
        require(names.size <= 20 && names.all { it.length <= 100 }) { "最多 20 个别名，每个最多 100 字" }
        return copy(name = name.trim(), aliases = names, address = address.trim(), description = description.trim())
    }

    fun matches(query: String) = (listOf(name, address, description) + aliases).any {
        it.contains(query.trim(), ignoreCase = true)
    }
}
