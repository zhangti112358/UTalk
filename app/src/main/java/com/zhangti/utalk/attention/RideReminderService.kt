package com.zhangti.utalk.attention

import android.app.*
import android.content.Intent
import android.os.IBinder
import com.zhangti.utalk.AppConfig
import com.zhangti.utalk.attention.delivery.ReminderDelivery
import com.zhangti.utalk.agent.ui.TextAgentActivity
import com.zhangti.utalk.apps.didi.DidiApp
import kotlinx.coroutines.*

/** 仅显式设置提醒后保活。前台由会话处理，离开页面后用最新事实直接发通知。 */
class RideReminderService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var worker: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("ride_tracking", "接驾提醒运行中", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, TextAgentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun notification(channel: String, text: String) = Notification.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("UTalk · 滴滴")
            .setContentText(text).setContentIntent(open).setAutoCancel(channel == "ride_alert").build()
        startForeground(301, notification("ride_tracking", "正在等待你设置的接驾提醒"))
        worker?.cancel()
        worker = scope.launch {
            val app = DidiApp.active() ?: DidiApp.get(applicationContext, AppConfig.instance.remoteMcpServers.first { it.name == "DiDi-Ride" })
            while (app === DidiApp.active() && app.attention.rules.value.isNotEmpty()) {
                val reminder = app.attention.pending.value
                if (!app.visible && reminder != null && app.consume(reminder)) {
                    ReminderDelivery.deliver(this@RideReminderService, reminder.rule.source, reminder.fact)
                }
                delay(500)
            }
            stopSelf(startId)
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
