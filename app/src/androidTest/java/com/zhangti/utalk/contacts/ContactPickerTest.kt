package com.zhangti.utalk.contacts

import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import com.zhangti.utalk.apps.contacts.readSelectedContact
import org.junit.Assert.*
import org.junit.Test

class ContactPickerTest {
    @Test fun onlyReadSelectedRows() {
        val selected = Uri.parse("content://com.android.contacts/contacts/11")
        val draft = readSelectedContact(selected) { uri, fields ->
            MatrixCursor(fields).apply {
                if (uri == selected) addRow(arrayOf("样例"))
                else {
                    assertEquals("$selected/data", uri.toString())
                    addRow(arrayOf<Any?>(Phone.CONTENT_ITEM_TYPE, "1234", Phone.TYPE_MOBILE, null, 1))
                    addRow(arrayOf<Any?>(Email.CONTENT_ITEM_TYPE, "a@example.org", Email.TYPE_WORK, null, 0))
                    addRow(arrayOf<Any?>(Email.CONTENT_ITEM_TYPE, "a@example.org", Email.TYPE_WORK, null, 0))
                    addRow(arrayOf<Any?>("other", "不读取", null, null, 0))
                }
            }
        }
        assertEquals("样例", draft.name)
        assertEquals(listOf("手机", "工作"), draft.methods.map { it.label })
        assertTrue(draft.methods.first().isDefault)
        val restricted = readSelectedContact(selected) { uri, fields ->
            if (uri != selected) throw SecurityException()
            MatrixCursor(fields).apply { addRow(arrayOf("仅姓名")) }
        }
        assertEquals("仅姓名", restricted.name)
        assertTrue(restricted.methods.isEmpty())
    }
}
