package com.zhangti.utalk.personal.contacts

import java.util.UUID

data class ContactMethod(
    val type: String, val value: String, val label: String = "", val description: String = "",
    val isDefault: Boolean = false, val id: String = UUID.randomUUID().toString(),
)

data class PersonPlace(val placeId: String, val label: String, val description: String = "")

data class Person(
    val name: String,
    val aliases: List<String> = emptyList(),
    val description: String = "",
    val isSelf: Boolean = false,
    val pinned: Boolean = isSelf,
    val methods: List<ContactMethod> = emptyList(),
    val links: List<PersonPlace> = emptyList(),
    val id: String = UUID.randomUUID().toString(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
) {
    fun normalized(): Person {
        require(name.isNotBlank() && name.length <= 100) { "姓名需要 1 到 100 个字符" }
        require(description.length <= 2000) { "描述最多 2000 字" }
        val names = aliases.map { it.trim() }.filter { it.isNotBlank() && it != name.trim() }.distinct()
        require(names.size <= 20 && names.all { it.length <= 100 }) { "最多 20 个别名，每个最多 100 字" }
        val contacts = methods.map {
            require(it.type.isNotBlank() && it.value.isNotBlank()) { "请填写联系方式类型和内容" }
            it.copy(type = it.type.trim().lowercase(), value = it.value.trim(), label = it.label.trim(),
                description = it.description.trim())
        }
        require(contacts.distinctBy { it.type to it.value }.size == contacts.size) { "联系方式重复" }
        require(contacts.filter { it.isDefault }.groupBy { it.type }.values.all { it.size == 1 }) {
            "每种联系方式只能设一个默认项"
        }
        val places = links.map {
            require(it.label.isNotBlank() && it.placeId.isNotBlank()) { "请填写地点和关系" }
            it.copy(label = it.label.trim(), description = it.description.trim())
        }
        require(places.distinctBy { it.placeId to it.label }.size == places.size) { "地点关系重复" }
        return copy(name = name.trim(), aliases = names, description = description.trim(), methods = contacts, links = places)
    }

    fun matches(query: String): Boolean {
        val q = query.trim()
        if (isSelf && q in listOf("我", "本人", "我的资料")) return true
        return (listOf(name, description) + aliases + methods.flatMap { listOf(it.label, it.value) } +
            links.map { it.label }).any { it.contains(q, true) }
    }
}
