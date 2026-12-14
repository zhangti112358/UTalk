package com.zhangti.utalk.attention.trigger

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.*
import android.net.Uri
import android.os.Build
import android.util.Log
import com.zhangti.utalk.attention.delivery.ReminderDelivery
import com.zhangti.utalk.attention.delivery.ReminderSpeechService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 保存待触发和待写入会话的两种状态。取消、改期与广播接收串行，过期版本不交付。 */
class TimeTriggers private constructor(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.getSharedPreferences("time_reminders", Context.MODE_PRIVATE)
    private val waiting = MutableStateFlow(read("pending"))
    private val fired = MutableStateFlow(read("inbox"))
    val pending = waiting.asStateFlow()
    val inbox = fired.asStateFlow()
    val exact get() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    private fun read(prefix: String) = prefs.all.filterKeys { it.startsWith("$prefix:") }
        .values.map { TimeReminder.decode(it as String) }.sortedBy { it.at }

    private fun alarm(item: TimeReminder): PendingIntent {
        val intent = Intent(context, TimeReceiver::class.java)
            .setData(Uri.parse("utalk://reminder/${item.id}/${item.revision}"))
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun schedule(item: TimeReminder) {
        val intent = alarm(item)
        if (exact) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.at, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.at, intent)
        }
        Log.i(TAG, "scheduled id=${item.id} at=${item.at} exact=$exact")
    }

    @Synchronized
    fun save(args: Map<String, Any?>, update: Boolean, sessionId: String? = null): String {
        val old = if (update) find(args["id"]) else null
        val item = TimeReminder.from(args, old, sourceSessionId = sessionId)
        schedule(item)
        if (!prefs.edit().putString("pending:${item.id}", item.encode()).commit()) {
            alarms.cancel(alarm(item))
            error("无法保存提醒")
        }
        old?.let { alarms.cancel(alarm(it)) }
        waiting.value = read("pending")
        return "已设置 ${item.description}" + if (exact) "" else "。尚未授权精确闹钟，可能延迟，请告知用户。"
    }

    private fun find(id: Any?) = requireNotNull(waiting.value.find { it.id == id }) {
        "找不到这条待执行提醒，请用 attention_list 确认 ID"
    }

    @Synchronized
    fun cancel(id: String): String {
        val item = find(id)
        check(prefs.edit().remove("pending:$id").commit())
        waiting.value = read("pending")
        alarms.cancel(alarm(item))
        return "已取消 ${item.content}"
    }

    @Synchronized
    fun restore() {
        waiting.value.forEach { item ->
            runCatching { schedule(item) }.onFailure { Log.w(TAG, "restore failed ${it.javaClass.simpleName}") }
        }
    }

    @Synchronized
    fun receive(uri: Uri): TimeReminder? {
        val item = waiting.value.firstOrNull { listOf(it.id, it.revision) == uri.pathSegments } ?: return null
        if (item.at > System.currentTimeMillis()) {
            schedule(item)
            return null
        }
        val destination = if (item.action == TimeAction.AGENT) "running" else "inbox"
        check(prefs.edit().remove("pending:${item.id}").putString("$destination:${item.id}", item.encode()).commit())
        waiting.value = read("pending")
        fired.value = read("inbox")
        Log.i(TAG, "fired id=${item.id} lateMs=${System.currentTimeMillis() - item.at}")
        return item
    }

    fun running(id: String) = prefs.getString("running:$id", null)?.let(TimeReminder::decode)

    @Synchronized
    fun complete(id: String, result: String): Boolean {
        val task = running(id) ?: return false
        check(prefs.edit().remove("running:$id").putString("inbox:$id", task.copy(result = result).encode()).commit())
        fired.value = read("inbox")
        return true
    }

    @Synchronized
    fun acknowledge(item: TimeReminder) {
        prefs.edit().remove("inbox:${item.id}").apply()
        fired.value = fired.value - item
    }

    companion object {
        const val TAG = "UTalkAttention"
        private var instance: TimeTriggers? = null
        @Synchronized fun get(context: Context): TimeTriggers =
            instance ?: TimeTriggers(context.applicationContext).also { instance = it }
    }
}

class TimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val triggers = TimeTriggers.get(context)
        val uri = intent.data
        if (uri == null) triggers.restore()
        else triggers.receive(uri)?.let { item ->
            if (item.action == TimeAction.NOTIFY) ReminderDelivery.deliver(context, item.id, item.content)
            else ReminderSpeechService.enqueue(context, item.id)
        }
    }
}
