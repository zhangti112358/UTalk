package com.zhangti.utalk.apps.contacts

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Data
import com.zhangti.utalk.personal.contacts.ContactMethod
import com.zhangti.utalk.personal.contacts.Person
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 只读取用户选中的 URI，不枚举通讯录。部分厂商只授权读取姓名。 */
internal suspend fun readSelection(resolver: ContentResolver, uri: Uri) = withContext(Dispatchers.IO) {
    readSelectedContact(uri) { target, columns -> resolver.query(target, columns, null, null, null) }
}

internal fun readSelectedContact(uri: Uri, query: (Uri, Array<String>) -> Cursor?): Person {
    val name = query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME))?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: error("无法读取所选联系人")
    val values = mutableListOf<ContactMethod>()
    try {
        val data = if (uri.pathSegments.firstOrNull() == "data") uri else
            Uri.withAppendedPath(uri, ContactsContract.Contacts.Data.CONTENT_DIRECTORY)
        query(data, arrayOf(Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.IS_SUPER_PRIMARY))?.use { c ->
            while (c.moveToNext()) {
                val type = when (c.getString(0)) {
                    Phone.CONTENT_ITEM_TYPE -> "phone"
                    Email.CONTENT_ITEM_TYPE -> "email"
                    else -> continue
                }
                val value = c.getString(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                if (values.any { it.type == type && it.value == value }) continue
                val label = when {
                    !c.getString(3).isNullOrBlank() -> c.getString(3)
                    type == "email" -> when (c.getInt(2)) { Email.TYPE_WORK -> "工作"; Email.TYPE_HOME -> "私人"; else -> "" }
                    else -> when (c.getInt(2)) { Phone.TYPE_WORK -> "工作"; Phone.TYPE_HOME -> "住宅"; Phone.TYPE_MOBILE -> "手机"; else -> "" }
                }
                values.add(ContactMethod(type, value, label, isDefault = c.getInt(4) == 1 && values.none { it.type == type && it.isDefault }))
            }
        }
    } catch (_: SecurityException) {
        // 仍可预览姓名并由用户手动补充。
    }
    return Person(name, methods = values)
}
